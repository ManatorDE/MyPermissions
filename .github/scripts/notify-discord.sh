#!/usr/bin/env bash
# Announces a published version on Discord.
# Usage: notify-discord.sh <version>
# Environment: DISCORD_WEBHOOK_URL
set -euo pipefail
source "$(dirname "$0")/release.sh"

version=$1

if [ -z "${DISCORD_WEBHOOK_URL:-}" ]; then
  echo "::warning::No message sent to Discord, because the repository secret DISCORD_WEBHOOK_URL is missing."
  exit 0
fi

# Discord allows 4096 characters in the description
message=$(jq -nc --arg version "$version" --arg changelog "$(changelog "$version")" '
  ($changelog | sub("^\\s+"; "") | if length > 3900 then .[:3900] + " …" else . end) as $text
  | {
    allowed_mentions: { parse: [] },
    embeds: [{
      title: "MyPermissions \($version) is available",
      url: "https://modrinth.com/plugin/mypermissions",
      description: $text,
      color: 5763719,
      fields: [{
        name: "Download",
        value: "[Modrinth](https://modrinth.com/plugin/mypermissions/versions) · [CurseForge](https://www.curseforge.com/minecraft/bukkit-plugins/mypermissions/files)"
      }]
    }]
  }')

response=$(curl -sS --fail-with-body --max-time 60 -H "Content-Type: application/json" \
  --data-binary @- "$DISCORD_WEBHOOK_URL?wait=true" <<< "$message") \
  || fail "Discord refused the message: $response"

echo "::notice::Announced MyPermissions $version on Discord"
