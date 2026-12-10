#!/bin/sh
# Port 45590, with Mojang verification. Offline/test accounts: INSECURE=1 ./start.sh
cd "$(dirname "$0")" || exit 1
if ! command -v node >/dev/null 2>&1; then
  echo "Node.js is missing. Install it (Debian/Ubuntu):"
  echo "  curl -fsSL https://deb.nodesource.com/setup_20.x | sudo -E bash - && sudo apt-get install -y nodejs"
  echo "Or just: sudo apt-get install -y nodejs   (needs version >= 18, check with: node -v)"
  exit 1
fi
PORT=${PORT:-45590} exec node server.js
