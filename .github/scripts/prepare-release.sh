#!/usr/bin/env bash
# Decides which version a build gets and writes it into gradle.properties and plugin.yml.
# Usage: prepare-release.sh <branch>, without a branch if nothing gets published
# Environment: MODRINTH_PROJECT
#
# main publishes the version from gradle.properties. alpha and beta publish the same version with a number at
# the end, for example 2.0.0-beta.1. The outputs are "version" and "channel" (stable, beta, alpha or
# empty if there is nothing to publish).
set -euo pipefail
source "$(dirname "$0")/release.sh"

branch=${1:-}
api=${MODRINTH_API:-https://api.modrinth.com/v2}
plugin_yml=spigot/src/main/resources/plugin.yml

finish() {
  echo "Version $1, channel ${2:-none}"
  { echo "version=$1"; echo "channel=$2"; } >> "${GITHUB_OUTPUT:-/dev/null}"
  exit 0
}

version=$(sed -n 's/^version=//p' gradle.properties | tr -d '\r')
in_plugin=$(sed -n 's/^version:[[:space:]]*//p' "$plugin_yml" | tr -d "\r\"'")
[[ $version =~ ^[0-9]+(\.[0-9]+)+$ ]] || fail "The version in gradle.properties has to consist of numbers, for example 2.0.0, but it is '$version'. The pipeline adds alpha and beta itself."
[ "$version" = "$in_plugin" ] || fail "gradle.properties has version '$version', but plugin.yml has '$in_plugin'"
[ -n "$(changelog "$version" | tr -d '[:space:]')" ] || fail "CHANGELOG.md has no section '## $version'"

case $branch in
  main) finish "$version" stable ;;
  alpha | beta) ;;
  *) finish "$version" "" ;;
esac

if git rev-parse --quiet --verify "refs/tags/v$version" > /dev/null; then
  echo "::notice::Version $version is already published as stable. Raise the version in gradle.properties and plugin.yml to publish a new $branch."
  finish "$version" ""
fi

[ -n "$(risks "$version" | tr -d '[:space:]')" ] || fail ".github/discord/known-risks.md has no section '## $version'. The Discord message for alpha and beta versions needs it."

# The numbers of this version that were already used. Modrinth can have one without a tag, if the
# upload to CurseForge failed.
prefix="$version-$branch."
tagged=$(git tag --list "v$prefix*" | sed "s/^v$prefix//" | grep -xE '[0-9]+' | sort -n || true)
last=$(tail -n 1 <<< "$tagged")

if [ -n "$last" ]; then
  if [ "$(git rev-parse "v$prefix$last^{commit}")" = "$(git rev-parse HEAD)" ]; then
    # The same commit again, so the jobs only publish what is still missing
    number=$last
  elif git diff --quiet "v$prefix$last" HEAD -- . ':(exclude).github' ':(exclude)doc' ':(exclude)e2e' \
    ':(exclude)website' ':(exclude)mod/test' ':(exclude,glob)**/src/*[tT]est*/**' ':(exclude,glob)**/*.md'; then
    echo "::notice::The plugin has not changed since $prefix$last, so nothing is published."
    finish "$version" ""
  fi
fi

if [ -z "${number:-}" ]; then
  uploaded=$(curl -sS --fail-with-body --retry 3 --max-time 60 -A "MyPermissions release workflow" \
    "$api/project/$MODRINTH_PROJECT/version?include_changelog=false") || fail "Modrinth did not return the versions: $uploaded"
  number=$(jq -r --arg prefix "$prefix" --argjson tagged "${last:-0}" '
    [.[].version_number | select(startswith($prefix)) | ltrimstr($prefix) | tonumber? // empty]
    + [$tagged] | max + 1' <<< "$uploaded")
fi

sed -i "s/^version=.*/version=$prefix$number/" gradle.properties
sed -i "s/^version:.*/version: $prefix$number/" "$plugin_yml"
finish "$prefix$number" "$branch"
