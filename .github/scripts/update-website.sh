#!/usr/bin/env bash
# Sends the published version with its platforms to dev.manator.org, a stable one also with its
# features and commands.
# The format is described in website/README.md.
# Usage: update-website.sh <version>
# Environment: WEBSITE_API_URL, MINECRAFT_RELEASE_TOKEN
set -euo pipefail
source "$(dirname "$0")/release.sh"

version=$1

if [ -z "${MINECRAFT_RELEASE_TOKEN:-}" ]; then
  echo "::warning::dev.manator.org was not updated, because the repository secret MINECRAFT_RELEASE_TOKEN is missing."
  exit 0
fi

channel=$(release_type "$version")
[ "$channel" != release ] || channel=stable

# Several JARs can be for the same platform, each for other Minecraft versions
plugin=$(jq -c --arg version "$version" --arg channel "$channel" --slurpfile builds "$builds" --arg changelog "$(changelog "$version")" \
  --arg released "$(date -u +%Y-%m-%dT%H:%M:%SZ)" '
  (if $channel == "stable" then . else {} end) + {
    channel: $channel,
    version: $version,
    releasedAt: $released,
    changelog: ($changelog | sub("^\\s+"; "")),
    platforms: (reduce $builds[0][] as $build ([];
      reduce $build.platforms[] as $platform (.;
        (map(.platform) | index([$platform])) as $index
        | if $index == null then . + [{ $platform, minecraftVersions: $build.minecraft }]
          else .[$index].minecraftVersions += ($build.minecraft - .[$index].minecraftVersions) end)))
  }' \
  website/mypermissions.json)

# Sending the same version twice changes nothing, so a retry is safe
response=$(curl -sS --fail-with-body --retry 3 --max-time 60 -X PATCH -H "Authorization: Bearer $MINECRAFT_RELEASE_TOKEN" \
  -H "Content-Type: application/json" --data-binary @- "$WEBSITE_API_URL" <<< "$plugin") \
  || fail "dev.manator.org refused the update: $response"

echo "::notice::Updated MyPermissions on dev.manator.org to $version"
