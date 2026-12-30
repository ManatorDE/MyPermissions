#!/usr/bin/env bash
# Announces a published version on Discord. The templates are in .github/discord.
# Usage: notify-discord.sh <version>
# Environment: DISCORD_WEBHOOK_URL
set -euo pipefail
source "$(dirname "$0")/release.sh"

version=$1

if [ -z "${DISCORD_WEBHOOK_URL:-}" ]; then
  echo "::warning::No message sent to Discord, because the repository secret DISCORD_WEBHOOK_URL is missing."
  exit 0
fi

channel=$(release_type "$version")
[ "$channel" != release ] || channel=stable

# Discord allows 4096 characters in a description and 6000 in all embeds together. Alpha and beta
# messages need some of them for the warnings.
limit=3900
[ "$channel" = stable ] || limit=2800

# Fills the placeholders of the template. Longer texts end after the last line that fits.
message=$(jq -c --arg version "$version" --arg base "${version%%-*}" \
  --arg changes "$(changelog "$version")" --arg risks "$(risks "$version")" --argjson limit "$limit" --slurpfile builds "$builds" '
  def shorten($max): sub("^\\s+"; "")
    | if length > $max then (.[:$max] | sub("\\n[^\\n]*$"; "")) + "\n\n… and more, see the full list on Modrinth" else . end;
  { paper: "Paper", spigot: "Spigot", folia: "Folia", fabric: "Fabric", forge: "Forge", neoforge: "NeoForge" } as $names
  | {
    $version, $base,
    changes: ($changes | shorten($limit)),
    risks: ($risks | shorten(1200)),
    site: "https://dev.manator.org/plugins/minecraft-plugins?plugin=mypermissions",
    modrinth: "https://modrinth.com/plugin/mypermissions/versions",
    curseforge: ([
      { id: 269115, url: "https://www.curseforge.com/minecraft/bukkit-plugins/mypermissions/files" },
      { id: 1917508, url: "https://www.curseforge.com/minecraft/mc-mods/mypermissions-for-fabric-forge/files" }
      | . as $project
      | [$builds[0][] | select(.curseforge == $project.id) | .platforms[]] | unique
      | select(length > 0) | map($names[.] // .) | "[\(join(", "))](\($project.url))"
    ] | join("\n")),
    issues: "https://github.com/ManatorDE/MyPermissions/issues"
  } as $values
  | walk(if type == "string" then gsub("\\{(?<name>[a-z]+)\\}"; $values[.name]) else . end)' \
  ".github/discord/$channel.json")

response=$(curl -sS --fail-with-body --max-time 60 -H "Content-Type: application/json" \
  --data-binary @- "$DISCORD_WEBHOOK_URL?wait=true" <<< "$message") \
  || fail "Discord refused the message: $response"

echo "::notice::Announced MyPermissions $version on Discord"
