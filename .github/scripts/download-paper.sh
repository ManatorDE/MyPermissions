#!/usr/bin/env bash
# Downloads the newest build of a Paper server.
# Usage: download-paper.sh <minecraft version> <target file>
set -euo pipefail

version=$1
target=$2

builds=$(curl -sS --fail-with-body --retry 3 --max-time 60 -H "User-Agent: $GITHUB_REPOSITORY (https://github.com/$GITHUB_REPOSITORY)" \
  "https://fill.papermc.io/v3/projects/paper/versions/$version/builds")

# The builds are sorted from new to old. New Minecraft versions only have unstable builds at first.
build=$(jq -c 'first(.[] | select(.channel == "STABLE")) // .[0]' <<< "$builds")
echo "Paper $version, build $(jq -r '"\(.id) (\(.channel))"' <<< "$build")"

curl -sS --fail --location --retry 3 --max-time 300 --output "$target" "$(jq -r '.downloads."server:default".url' <<< "$build")"
echo "$(jq -r '.downloads."server:default".checksums.sha256' <<< "$build")  $target" | sha256sum --check
