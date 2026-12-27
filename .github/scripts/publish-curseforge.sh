#!/usr/bin/env bash
# Uploads the plugin to CurseForge.
# Usage: publish-curseforge.sh <version> <jar>
# Environment: CURSEFORGE_TOKEN, CURSEFORGE_PROJECT_ID, GAME_VERSIONS (separated by spaces)
set -euo pipefail

version=$1
jar=$2
# Bukkit plugins use the API of dev.bukkit.org. minecraft.curseforge.com only accepts mods.
api=${CURSEFORGE_API:-https://dev.bukkit.org/api}

fail() {
  echo "::error::$1"
  exit 1
}

[ -n "${CURSEFORGE_TOKEN:-}" ] || fail "The repository secret CURSEFORGE_TOKEN is missing. Add it, then re-run this job."
[ -f "$jar" ] || fail "$jar does not exist"

case ${version,,} in
  *snapshot*) fail "$version is a snapshot and can't be published" ;;
  *alpha*) release_type=alpha ;;
  *beta* | *pre* | *rc*) release_type=beta ;;
  *) release_type=release ;;
esac

get() {
  curl -sS --fail-with-body --retry 3 --max-time 60 -H "X-Api-Token: $CURSEFORGE_TOKEN" "$api/$1"
}

types=$(get game/version-types) || fail "CurseForge refused the request for version types: $types"
versions=$(get game/versions) || fail "CurseForge refused the request for game versions: $versions"

# The same version name exists for mods and for Bukkit. Only the Bukkit IDs are valid here.
type_id=$(jq -r '[.[] | select(.slug == "bukkit")][0].id // empty' <<< "$types")
[ -n "$type_id" ] || fail "CurseForge lists no version type 'bukkit'"

ids='[]'
for name in $GAME_VERSIONS; do
  id=$(jq -r --argjson type "$type_id" --arg name "$name" \
    '[.[] | select(.gameVersionTypeID == $type and .name == $name)][0].id // empty' <<< "$versions")
  [ -n "$id" ] || fail "CurseForge does not know Minecraft version $name for Bukkit plugins"
  ids=$(jq -c --argjson id "$id" '. + [$id]' <<< "$ids")
done

# The section "## <version>" of CHANGELOG.md
changelog=$(awk -v heading="## $version" '
  { sub(/\r$/, "") }
  /^## / { found = ($0 == heading); next }
  found' CHANGELOG.md)
[ -n "${changelog//[[:space:]]/}" ] || fail "CHANGELOG.md has no section '## $version'"

metadata=$(jq -nc --arg version "$version" --arg changelog "$changelog" --arg type "$release_type" --argjson ids "$ids" '{
  displayName: "MyPermissions V\($version)",
  changelog: $changelog,
  changelogType: "markdown",
  releaseType: $type,
  gameVersions: $ids
}')

# No retry: a repeated upload could publish the same version twice.
response=$(curl -sS --fail-with-body --max-time 300 -H "X-Api-Token: $CURSEFORGE_TOKEN" \
  --form-string "metadata=$metadata" -F "file=@$jar" \
  "$api/projects/$CURSEFORGE_PROJECT_ID/upload-file") \
  || fail "The upload failed: $response. Check on CurseForge whether $version is there before you re-run this job."
file_id=$(jq -r '.id // empty' <<< "$response" 2> /dev/null) || true
[ -n "$file_id" ] || fail "CurseForge answered without a file ID: $response. Check on CurseForge whether $version is there before you re-run this job."

echo "::notice::Published MyPermissions $version on CurseForge (file $file_id)"
