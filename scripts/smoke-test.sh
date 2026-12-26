#!/usr/bin/env bash
# Checks a deployed NeuronixAI from outside, like a user. It creates an account, sends three chat messages and one small
# PDF (real OpenAI, less than one cent), and deletes the data again. The empty account stays.
#
#   scripts/smoke-test.sh https://api.neuronixai.site https://neuronixai.site
#
# With email verification on, sign in with an existing TEST account. All its data is deleted at the end:
#   SMOKE_EMAIL=... SMOKE_PASSWORD=... SMOKE_DELETE_DATA=yes scripts/smoke-test.sh ...
# AI_URL=https://... also checks that strangers cannot call the ai-service.
set -uo pipefail

API=${1:?Usage: smoke-test.sh API_URL [FRONTEND_URL]}; API=${API%/}
WEB=${2:-}; WEB=${WEB%/}
DIR=$(mktemp -d); trap 'rm -rf "$DIR"' EXIT
FAILED=0

ok()    { echo "  ok    $1"; }
bad()   { echo "  FAIL  $1"; FAILED=$((FAILED + 1)); }
check() { if [ "$2" = "$3" ]; then ok "$1"; else bad "$1: expected $3, got $2"; fi; }
has()   { if grep -qi -- "$2" "$3"; then ok "$1"; else bad "$1"; fi; }
code()  { curl -s -m 60 -o /dev/null -w '%{http_code}' "$@"; }
field() { sed -n "s/.*\"$1\":\"\{0,1\}\([^\",}]*\).*/\1/p" | head -1; }
stop()  { echo; echo "Stopped: $1"; exit 1; }

echo "Backend"
for _ in $(seq 24); do # it may have to wake up first
  STATUS=$(code "$API/actuator/health"); [ "$STATUS" = 200 ] && break; sleep 5
done
check "is up and reaches its database" "$STATUS" 200
[ "$STATUS" = 200 ] || stop "the backend does not work. Look at its logs."
check "a page of a user needs a sign-in" "$(code "$API/api/v1/users/me")" 401
check "metrics are closed" "$(code "$API/actuator/prometheus")" 401
check "the internal API is closed" "$(code -X POST "$API/internal/v1/rag/retrieve")" 401
check "the API description is off" "$(code "$API/v3/api-docs")" 404
curl -s -m 30 -D "$DIR/api-headers" -o /dev/null "$API/api/v1/users/me"
has "sends security headers" "^x-content-type-options: nosniff" "$DIR/api-headers"

if [ -n "$WEB" ]; then
  echo "Frontend"
  check "opens" "$(curl -s -m 30 -D "$DIR/web-headers" -o "$DIR/page" -w '%{http_code}' "$WEB/")" 200
  has "is NeuronixAI" "NeuronixAI" "$DIR/page"
  has "cannot be put into a frame" "frame-ancestors 'none'" "$DIR/web-headers"
  check "a direct link opens" "$(code "$WEB/login")" 200
  curl -s -m 30 -D "$DIR/cors" -o /dev/null -X OPTIONS -H "Origin: $WEB" -H 'Access-Control-Request-Method: POST' \
    -H 'Access-Control-Request-Headers: authorization,content-type' "$API/api/v1/chat/stream"
  has "may call the backend (CORS)" "^access-control-allow-origin: $WEB" "$DIR/cors"
  curl -s -m 30 -D "$DIR/cors2" -o /dev/null -X OPTIONS -H 'Origin: https://evil.example' \
    -H 'Access-Control-Request-Method: POST' "$API/api/v1/chat/stream"
  if grep -qi '^access-control-allow-origin' "$DIR/cors2"; then bad "other websites may call the backend"; else ok "other websites may not"; fi
fi

if [ -n "${AI_URL:-}" ]; then
  echo "AI service"
  STATUS=$(code -X POST "${AI_URL%/}/internal/v1/chat/stream")
  case $STATUS in 401 | 403 | 404) ok "is closed to strangers ($STATUS)" ;; *) bad "is closed to strangers: got $STATUS" ;; esac
fi

echo "Account"
if [ -n "${SMOKE_EMAIL:-}" ]; then
  [ "${SMOKE_DELETE_DATA:-}" = yes ] || stop "set SMOKE_DELETE_DATA=yes to confirm that all data of $SMOKE_EMAIL may be deleted."
  EMAIL=$SMOKE_EMAIL; PASSWORD=${SMOKE_PASSWORD:?}; ACTION=login
else
  EMAIL="smoke-$(date +%s)-$RANDOM@example.com"; PASSWORD="smoke-$RANDOM$RANDOM$RANDOM"; ACTION=register
fi
TOKEN=$(curl -s -m 60 -c "$DIR/cookies" -H 'Content-Type: application/json' \
  -d "{\"email\":\"$EMAIL\",\"password\":\"$PASSWORD\"}" "$API/api/v1/auth/$ACTION" | field accessToken)
[ -n "$TOKEN" ] || stop "no sign-in. If email verification is on, use SMOKE_EMAIL and SMOKE_PASSWORD."
ok "can $ACTION"
AUTH="Authorization: Bearer $TOKEN"
check "stays signed in with the cookie" "$(code -b "$DIR/cookies" -c "$DIR/cookies" -X POST "$API/api/v1/auth/refresh")" 200

chat() { # file, JSON
  curl -s -N -m 200 -o "$1" -H "$AUTH" -H 'Content-Type: application/json' -H 'Accept: text/event-stream' -d "$2" "$API/api/v1/chat/stream"
}
echo "Chat"
chat "$DIR/hello" '{"message":"Say hello in one short sentence."}'
has "gets a streamed answer" "^event:done" "$DIR/hello"
has "the agents are on" "^event:route" "$DIR/hello"
chat "$DIR/research" '{"message":"What is the newest Java version? Search the web.","agent":"research"}'
has "the research agent answers" "^event:done" "$DIR/research"
if grep -qE '"url":"https?:' "$DIR/research"; then ok "web search shows sources"; else echo "  note  no web sources. Expected without TAVILY_API_KEY."; fi

echo "Documents"
TEXT='BT /F1 12 Tf 40 700 Td (The office cat is called Biscuit and is nine years old.) Tj ET'
printf '%%PDF-1.4\n1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 5 0 R >> >> /Contents 4 0 R >>\nendobj\n4 0 obj\n<< /Length %s >>\nstream\n%s\nendstream\nendobj\n5 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\ntrailer\n<< /Size 6 /Root 1 0 R >>\n%%%%EOF\n' "${#TEXT}" "$TEXT" > "$DIR/smoke.pdf"
ID=$(cd "$DIR" && curl -s -m 60 -H "$AUTH" -F 'file=@smoke.pdf;type=application/pdf' "$API/api/v1/documents" | field id)
if [ -n "$ID" ]; then
  ok "accepts a PDF"
  for _ in $(seq 30); do
    STATE=$(curl -s -m 30 -H "$AUTH" "$API/api/v1/documents/$ID" | field status)
    [ "$STATE" = READY ] || [ "$STATE" = FAILED ] && break; sleep 2
  done
  check "the PDF can be searched" "$STATE" READY
  chat "$DIR/answer" "{\"message\":\"What is the office cat called?\",\"agent\":\"knowledge\",\"attachments\":{\"documentIds\":[$ID],\"knowledgeBaseIds\":[]}}"
  has "answers from the PDF" "Biscuit" "$DIR/answer"
else
  bad "accepts a PDF. Check the S3 keys and the bucket."
fi

echo "Cleaning up"
check "all data can be deleted" "$(code -X DELETE -H "$AUTH" -H 'Content-Type: application/json' -d "{\"password\":\"$PASSWORD\"}" "$API/api/v1/users/me/data")" 204

echo
[ "$FAILED" = 0 ] && echo "Everything works." || echo "$FAILED checks failed."
[ "$FAILED" = 0 ]
