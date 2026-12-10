#!/bin/sh
# Builds phone-relay.jar (needs JDK 17+). Output: relay-java/phone-relay.jar
set -e
cd "$(dirname "$0")"
rm -rf out && mkdir out
javac --release 17 -encoding UTF-8 -d out src/com/phonerelay/*.java
cp -r res/public out/public
jar cfm phone-relay.jar manifest.txt -C out .
echo "built $(pwd)/phone-relay.jar"
