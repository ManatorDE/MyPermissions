#!/usr/bin/env bash
# Downloads the launcher of a Fabric server, the Fabric API and the older fabric-permissions-api. The launcher downloads Minecraft at the first start.
# Usage: download-fabric.sh <Minecraft version> <Fabric API version> <target folder>
set -euo pipefail

minecraft=$1
api=$2
target=$3

installer=2.0.1
loader=$(sed -n 's/^fabric-loader = "\(.*\)"$/\1/p' gradle/libs.versions.toml)
api_url="https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/$api/fabric-api-$api.jar"

download() {
  curl -sS --fail --location --retry 3 --max-time 300 "$@"
}

mkdir -p "$target"
download --output "$target/server.jar" "https://meta.fabricmc.net/v2/versions/loader/$minecraft/$loader/$installer/server/jar"
download --output "$target/fabric-api.jar" "$api_url"
echo "$(download "$api_url.sha256")  $target/fabric-api.jar" | sha256sum --check

legacy=$(sed -n 's/^fabric-permissions-legacy = ".*:\(.*\)"$/\1/p' gradle/libs.versions.toml)
legacy_url="https://repo.maven.apache.org/maven2/me/lucko/fabric-permissions-api/$legacy/fabric-permissions-api-$legacy.jar"
download --output "$target/legacy-api.jar" "$legacy_url"
echo "$(download "$legacy_url.sha1")  $target/legacy-api.jar" | sha1sum --check
