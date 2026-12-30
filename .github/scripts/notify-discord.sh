#!/usr/bin/env bash
# Announces a published version on Discord. The templates are in .github/discord.
# Usage: notify-discord.sh <version>
# Environment: DISCORD_WEBHOOK_URL, GITHUB_REPOSITORY, GITHUB_SHA and GH_TOKEN (needs contents: write)
#
# The message of the previous alpha or beta is deleted. Discord only deletes a message by its ID, so
# the ID of the last message of each channel is saved in the Git ref refs/discord/<channel>. It is no
# branch or tag and points to a commit with the text "<version> <message ID>".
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

id=$(jq -r '.id // empty' <<< "$response" 2> /dev/null) || true
echo "::notice::Announced MyPermissions $version on Discord (message $id)"

# From here on, problems are only warnings. The message is sent, and a re-run would send it again.
[ "$channel" != stable ] || exit 0
git_api=repos/$GITHUB_REPOSITORY/git

# Deletes the last message of a channel. A beta also replaces the alpha of the same version, but not
# the alpha of a later one.
delete_last() {
  local saved_channel=$1 refs commit text old_version old_id status
  refs=$(gh api "$git_api/matching-refs/discord/$saved_channel") || return 1
  commit=$(jq -r --arg ref "refs/discord/$saved_channel" '.[] | select(.ref == $ref) | .object.sha' <<< "$refs") || return 1
  [ -n "$commit" ] || return 0
  text=$(gh api "$git_api/commits/$commit" --jq '.message') || return 1
  read -r old_version old_id <<< "$text"
  [ "$saved_channel" = "$channel" ] || [ "${old_version%%-*}" = "${version%%-*}" ] || return 0
  [[ $old_id =~ ^[0-9]+$ ]] || return 1

  status=$(curl -sS --retry 3 --max-time 60 -o /dev/null -w '%{http_code}' -X DELETE "$DISCORD_WEBHOOK_URL/messages/$old_id") || return 1
  # 404: somebody already deleted it
  [[ $status == 204 || $status == 404 ]] || return 1
  gh api -X DELETE "$git_api/refs/discord/$saved_channel" --silent || return 1
  echo "::notice::Removed the message about $old_version from Discord"
}

save() {
  local tree commit
  [[ $id =~ ^[0-9]+$ ]] || return 1
  tree=$(gh api "$git_api/commits/$GITHUB_SHA" --jq '.tree.sha') || return 1
  commit=$(gh api "$git_api/commits" -f "message=$version $id" -f "tree=$tree" --jq '.sha') || return 1
  # The ref is still there if the previous message could not be removed
  gh api "$git_api/refs" -f "ref=refs/discord/$channel" -f "sha=$commit" --silent 2> /dev/null \
    || gh api -X PATCH "$git_api/refs/discord/$channel" -f "sha=$commit" -F force=true --silent || return 1
}

for saved_channel in alpha beta; do
  delete_last "$saved_channel" \
    || echo "::warning::The previous $saved_channel message could not be removed from Discord. Please delete it by hand."
done
save || echo "::warning::The ID of the message could not be saved, so the next version can't remove it."
