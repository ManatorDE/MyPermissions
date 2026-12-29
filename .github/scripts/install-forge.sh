#!/usr/bin/env bash
# Installs a Forge server. The installer also downloads Minecraft and its libraries.
# Usage: install-forge.sh <Minecraft version>-<Forge version> <target folder>
set -euo pipefail

version=$1
target=$2

url="https://maven.minecraftforge.net/net/minecraftforge/forge/$version/forge-$version-installer.jar"

download() {
  curl -sS --fail --location --retry 3 --max-time 300 "$@"
}

mkdir -p "$target"
cd "$target"
download --output installer.jar "$url"
echo "$(download "$url.sha1")  installer.jar" | sha1sum --check

# It downloads from several servers and gives up at the first problem
for attempt in 1 2 3; do
  if java -jar installer.jar --installServer . > installer.log 2>&1; then
    exit
  fi
  echo "Attempt $attempt failed:"
  tail -n 20 installer.log
  sleep 10
done
exit 1
