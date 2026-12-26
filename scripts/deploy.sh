#!/usr/bin/env bash
# On the server: gets the newest version from main, builds and starts it.
#   sudo scripts/deploy.sh             start or update
#   sudo scripts/deploy.sh --rollback  back to the version before
set -euo pipefail
cd "$(dirname "$0")/.."
compose() { docker compose -f docker-compose.prod.yml "$@"; }
IMAGES="neuronix-backend neuronix-ai"

compose config -q # stops here if a setting is missing

if [ "${1:-}" = --rollback ]; then
  for image in $IMAGES; do docker tag "$image:previous" "$image:latest"; done
  compose up -d --no-build
else
  git pull -q --ff-only
  git -C ../ai-service pull -q --ff-only
  keep() { for image in $IMAGES; do docker tag "$image:$1" "$image:$2" 2> /dev/null || true; done; }
  keep latest running
  echo "Building. The first time takes 10 to 20 minutes, later about 3."
  compose build -q
  keep running previous # only now, so a failed build changes nothing
  compose up -d
  docker image prune -f > /dev/null
  docker builder prune -f --filter until=336h > /dev/null
fi

echo "Waiting for the backend ..."
for _ in $(seq 60); do
  if curl -sf -m 5 -o /dev/null http://127.0.0.1:8080/actuator/health; then
    sleep 5
    compose ps --format '{{.Service}}: {{.Status}}'
    for service in ai-service tunnel; do
      if compose ps --format '{{.Status}}' "$service" | grep -q '^Up'; then continue; fi
      echo "The backend runs, but not $service. Its last messages:"
      compose logs --tail 15 "$service"
      [ "$service" = tunnel ] && echo "Check TUNNEL_TOKEN in .env. It is only the long text after --token."
      exit 1
    done
    echo "NeuronixAI is running."
    exit 0
  fi
  sleep 3
done
echo "The backend does not answer. Its last messages:"
compose logs --tail 25 backend
echo "To go back: sudo scripts/deploy.sh --rollback"
exit 1
