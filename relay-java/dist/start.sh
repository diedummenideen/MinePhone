#!/bin/sh
# Starts the Phone relay. Installs Java 17 (portable, into ./jre, no root needed) if no Java 17+ is found.
cd "$(dirname "$0")" || exit 1

ver() { "$1" -version 2>&1 | sed -n '1s/.*"\([0-9]*\)[."].*/\1/p'; }

JAVA=""
for c in "$PWD/jre/bin/java" "$(command -v java 2>/dev/null)"; do
  [ -n "$c" ] && [ -x "$c" ] && [ "$(ver "$c")" -ge 17 ] 2>/dev/null && JAVA="$c" && break
done

if [ -z "$JAVA" ]; then
  echo "Java 17+ not found, downloading it to ./jre ..."
  case "$(uname -m)" in
    x86_64|amd64) A=x64 ;;
    aarch64|arm64) A=aarch64 ;;
    *) echo "Unsupported CPU: $(uname -m)"; exit 1 ;;
  esac
  URL="https://api.adoptium.net/v3/binary/latest/17/ga/linux/$A/jre/hotspot/normal/eclipse"
  if command -v curl >/dev/null 2>&1; then curl -fL "$URL" -o jre.tar.gz
  elif command -v wget >/dev/null 2>&1; then wget -O jre.tar.gz "$URL"
  else echo "Need curl or wget to download Java."; exit 1; fi || { echo "Download failed."; rm -f jre.tar.gz; exit 1; }
  rm -rf jre && mkdir jre && tar -xzf jre.tar.gz -C jre --strip-components=1 || { echo "Extract failed."; exit 1; }
  rm -f jre.tar.gz
  JAVA="$PWD/jre/bin/java"
fi

echo "Using $JAVA (Java $(ver "$JAVA"))"
exec "$JAVA" -jar phone-relay.jar "$@"
