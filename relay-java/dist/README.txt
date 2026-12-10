Phone relay (Java, no Node.js needed) - needs Java 17 or newer

START:   java -jar phone-relay.jar        (or start.sh / start.bat)
PORTS:   45590 = relay (calls) + website, 80 = website (override: --port N, --web-port N, --web-port 0 to disable)
         The mod connects to ws://5.231.54.117:45590 by default.
         Port 80 on Linux needs root, or: sudo setcap cap_net_bind_service=+ep $(readlink -f $(which java))
         If port 80 cannot be opened, the website still works on port 45590.
ADMIN:   open http://YOUR-IP/admin ; the admin token is printed at startup and stored in admin_token.txt
         (or set the ADMIN_TOKEN environment variable). Uploaded apps are only visible after you approve them.
DATA:    numbers.json (phone numbers), known_users.json, apps/ - back these up. --data DIR changes the folder.
LOGINS:  Players are verified with Mojang. --insecure disables that (testing only).