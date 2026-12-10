Phone relay (server for the Phone mod)
======================================
Requires Node.js 18+ (check: node -v). If you get "node: not found", install it:
  Debian/Ubuntu:  curl -fsSL https://deb.nodesource.com/setup_20.x | sudo -E bash - && sudo apt-get install -y nodejs
  Windows:        https://nodejs.org (LTS)
The "ws" dependency is bundled (node_modules).

Start:  Windows: start.bat    Linux: sh start.sh    (or: node server.js)
Port:   45590 (change with PORT=...). Open TCP 45590 in your firewall / host panel.
The mod connects to ws://5.231.54.117:45590 by default.

Security: by default every login is verified with Mojang (hasJoined), nobody can fake another UUID.
INSECURE=1 (start-insecure.bat) disables that - only for tests / offline accounts.

Data: numbers.json = assigned phone numbers (permanent per player). Do not delete.
Always-on (Linux), e.g. with pm2:  npm i -g pm2 && pm2 start server.js --name phone-relay
Test:   node test.js

App Store & website
-------------------
Website:  http://<server>:45590/        (browse + submit apps)
Admin:    http://<server>:45590/admin   (approval). The admin token is printed at start and stored in
          admin_token.txt (or set ADMIN_TOKEN=...). Keep it secret!
Apps are pure JSON data (no code). Every submission is strictly validated and only appears after approval.
Note: for public use put a TLS proxy (nginx/caddy) in front of the port, otherwise the admin token travels in clear text.
