#!/usr/bin/env bash
# Sends the published version with its features and commands to dev.manator.org.
# The format is described in website/README.md.
# Usage: update-website.sh <version>
# Environment: WEBSITE_API_URL, WEBSITE_API_TOKEN
set -euo pipefail
source "$(dirname "$0")/release.sh"

version=$1

if [ -z "${WEBSITE_API_TOKEN:-}" ]; then
  echo "::warning::dev.manator.org was not updated, because the repository secret WEBSITE_API_TOKEN is missing."
  exit 0
fi

plugin=$(jq -c --arg version "$version" --arg changelog "$(changelog "$version")" \
  --arg released "$(date -u +%Y-%m-%dT%H:%M:%SZ)" '
  . + { version: $version, releasedAt: $released, changelog: ($changelog | sub("^\\s+"; "")) }' \
  website/mypermissions.json)

# Sending the same version twice changes nothing, so a retry is safe
response=$(curl -sS --fail-with-body --retry 3 --max-time 60 -X PATCH -H "Authorization: Bearer $WEBSITE_API_TOKEN" \
  -H "Content-Type: application/json" --data-binary @- "$WEBSITE_API_URL" <<< "$plugin") \
  || fail "dev.manator.org refused the update: $response"

echo "::notice::Updated MyPermissions on dev.manator.org to $version"
