#!/usr/bin/env bash
# Builds a Spigot server. Spigot doesn't offer any downloads, everybody has to build it with BuildTools.
# Usage: build-spigot.sh <version> <target file>
set -euo pipefail

version=$1
target=$2

folder=$(mktemp -d)
cd "$folder"
curl -sS --fail --location --retry 3 --max-time 120 --output BuildTools.jar \
  https://hub.spigotmc.org/jenkins/job/BuildTools/lastSuccessfulBuild/artifact/target/BuildTools.jar
if ! java -jar BuildTools.jar --rev "$version" --nogui > build.log 2>&1; then
  tail -n 60 build.log
  echo "::error::Spigot $version can't be built"
  exit 1
fi
mv "spigot-$version.jar" "$target"
