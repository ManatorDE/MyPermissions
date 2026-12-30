#!/usr/bin/env bash
# Downloads ViaProxy, which lets the simulated player join servers with a newer Minecraft version.
# Usage: download-viaproxy.sh <target file>
set -euo pipefail

# Has to be updated for new Minecraft versions: https://github.com/ViaVersion/ViaProxy/releases
version=3.5.1
sha256=d2e5a69bea90e3b5d9e1c8be182070f9af22b008d1ba2ddae998bd3961be660c

curl -sS --fail --location --retry 3 --max-time 300 --output "$1" \
  "https://github.com/ViaVersion/ViaProxy/releases/download/v$version/ViaProxy-$version.jar"
echo "$sha256  $1" | sha256sum --check
