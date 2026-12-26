#!/usr/bin/env bash
# Prepares a new Ubuntu server. Run it once, as root. Running it again does no harm and keeps your .env.
set -euo pipefail
DIR=/opt/neuronix

if [ ! -f /swapfile ]; then # building the backend needs more than 2 GB for a moment
  fallocate -l 2G /swapfile && chmod 600 /swapfile && mkswap /swapfile > /dev/null && swapon /swapfile
  echo '/swapfile none swap sw 0 0' >> /etc/fstab
fi
command -v git > /dev/null || { apt-get update -q && apt-get install -yq git; }
command -v docker > /dev/null || curl -fsSL https://get.docker.com | sh

mkdir -p "$DIR"
[ -d "$DIR/backend" ] || git clone -q https://github.com/akumi07/NeuronixAI.git "$DIR/backend"
[ -d "$DIR/ai-service" ] || git clone -q https://github.com/akumi07/NeuronixAi-pythonservice.git "$DIR/ai-service"

if [ ! -f "$DIR/backend/.env" ]; then
  umask 077 # only root can read it
  cat > "$DIR/backend/.env" <<SETTINGS
# Fill in the values after "=". No spaces around "=". Put a value that contains \$ or # in single quotes.

# Neon: the host WITHOUT "-pooler", for example ep-cool-name-123456.us-east-2.aws.neon.tech
DB_HOST=
DB_NAME=neondb
DB_USERNAME=
DB_PASSWORD=

OPENAI_API_KEY=
# Web search. Optional
TAVILY_API_KEY=

# S3, for the PDFs
AWS_ACCESS_KEY_ID=
AWS_SECRET_ACCESS_KEY=
S3_BUCKET=
AWS_REGION=eu-north-1

# Cloudflare tunnel: the long text after "--token"
TUNNEL_TOKEN=

# Address of the frontend, without "/" at the end
APP_CORS_ALLOWED_ORIGINS=https://neuronixai.site

# Created for you. Leave them as they are
JWT_SECRET=$(openssl rand -hex 32)
INTERNAL_TOKEN=$(openssl rand -hex 32)
SETTINGS
fi

echo
echo "Ready. Now enter your keys:   sudo nano $DIR/backend/.env"
echo "Then start NeuronixAI:        sudo $DIR/backend/scripts/deploy.sh"
