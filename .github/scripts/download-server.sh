#!/usr/bin/env bash
# Downloads the newest build of a Paper or Folia server or a Velocity proxy.
# Usage: download-server.sh <paper|folia|velocity> <version> <target file>
set -euo pipefail

project=$1
version=$2
target=$3

fill() {
  curl -sS --fail-with-body --retry 3 --max-time 60 -H "User-Agent: $GITHUB_REPOSITORY (https://github.com/$GITHUB_REPOSITORY)" \
    "https://fill.papermc.io/v3/projects/$1"
}

if ! builds=$(fill "$project/versions/$version/builds"); then
  echo "::error::$project $version can't be downloaded: $builds"
  echo "Available versions: $(fill "$project" | jq -c '.versions')"
  exit 1
fi

# The builds are sorted from new to old. New Minecraft versions only have unstable builds at first.
build=$(jq -c 'first(.[] | select(.channel == "STABLE")) // .[0]' <<< "$builds")
echo "$project $version, build $(jq -r '"\(.id) (\(.channel))"' <<< "$build")"

curl -sS --fail --location --retry 3 --max-time 300 --output "$target" "$(jq -r '.downloads."server:default".url' <<< "$build")"
echo "$(jq -r '.downloads."server:default".checksums.sha256' <<< "$build")  $target" | sha256sum --check
