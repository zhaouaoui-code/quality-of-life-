#!/bin/bash
# Downloads the newest Bedrock server from Mojang into the given folder.
set -euo pipefail
agent="Mozilla/5.0 (X11; Linux x86_64) bedrock-addon-tests"
links=$(curl -fsS --retry 5 --retry-all-errors -m 60 -A "$agent" https://net-secondary.web.minecraft-services.net/api/v1.0/download/links)
url=$(python3 -c 'import json,sys; print(next(l["downloadUrl"] for l in json.loads(sys.argv[1])["result"]["links"] if l["downloadType"] == "serverBedrockLinux"))' "$links")
echo "$url"
curl -fsS --http1.1 --retry 5 --retry-all-errors -m 300 -A "$agent" -o /tmp/server.zip "$url"
mkdir -p "$1"
unzip -q -o /tmp/server.zip -d "$1"
rm /tmp/server.zip
chmod +x "$1/bedrock_server"
