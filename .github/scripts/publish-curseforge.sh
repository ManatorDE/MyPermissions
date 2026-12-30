#!/usr/bin/env bash
# Uploads the JARs from builds.json to their projects on CurseForge.
# Usage: publish-curseforge.sh <version> <directory of the JARs>
# Environment: CURSEFORGE_TOKEN, GITHUB_REPOSITORY, GITHUB_SHA and GH_TOKEN (needs contents: write)
set -euo pipefail
source "$(dirname "$0")/release.sh"

version=$1
directory=$2

[ -n "${CURSEFORGE_TOKEN:-}" ] || fail "The repository secret CURSEFORGE_TOKEN is missing. Add it, then re-run this job."

# CurseForge doesn't tell which files it has. So each upload is marked with a Git ref, and a re-run
# after a failure only uploads what is missing. These refs are no branches or tags.
marks=curseforge/$version
uploaded=$(gh api "repos/$GITHUB_REPOSITORY/git/matching-refs/$marks/" --jq '.[].ref') \
  || fail "GitHub did not return the marks of the uploaded files: $uploaded"

get() {
  curl -sS --fail-with-body --retry 3 --max-time 60 -H "X-Api-Token: $CURSEFORGE_TOKEN" "$1"
}

# Prints the IDs of the Minecraft versions, and for mods also of the loaders and the environment
version_ids() {
  local build=$1 kind=$2 types=$3 versions=$4
  jq -nce --argjson build "$build" --arg kind "$kind" --argjson types "$types" --argjson versions "$versions" '
    # The same version name exists for mods and for Bukkit, each with its own ID
    def ids($type): [$types[] | select(.slug | startswith($type)) | .id] as $ids
      | [$versions[] | select(.gameVersionTypeID | IN($ids[]))];
    def find($known; $name): [$known[] | select((.name | ascii_downcase) == $name)][0].id
      // error("CurseForge does not know \($name) for this kind of project");
    if $kind == "bukkit" then
      ids("bukkit") as $minecraft | [$build.minecraft[] | find($minecraft; .)]
    else
      ids("minecraft") as $minecraft | ids("modloader") as $loaders
      | [$build.minecraft[] | find($minecraft; .)]
        + [$build.platforms[] | find($loaders; .)]
        + [ids("environment")[] | select(.name == "Server") | .id]
    end'
}

upload() {
  local build=$1 file=$2 project kind api types versions ids metadata response file_id
  project=$(jq -r '.curseforge' <<< "$build")
  # Bukkit plugins and mods have different addresses for the same interface
  kind=$(jq -r 'if any(.platforms[]; . == "spigot") then "bukkit" else "mods" end' <<< "$build")
  if [ "$kind" = bukkit ]; then
    api=${CURSEFORGE_API:-https://dev.bukkit.org/api}
  else
    api=${CURSEFORGE_API:-https://minecraft.curseforge.com/api}
  fi
  check_release "$version" "$directory/$file"

  types=$(get "$api/game/version-types") || fail "CurseForge refused the request for version types: $types"
  versions=$(get "$api/game/versions") || fail "CurseForge refused the request for game versions: $versions"
  ids=$(version_ids "$build" "$kind" "$types" "$versions") || fail "$file was not uploaded, see the message above"

  metadata=$(jq -nc --arg version "$version" --arg changelog "$(changelog "$version")" \
    --arg type "$(release_type "$version")" --argjson ids "$ids" --argjson build "$build" --arg kind "$kind" '{
      displayName: ("MyPermissions V\($version)" + if $kind == "mods" then " (\($build.platforms | join(", ")) \($build.minecraft[0]) - \($build.minecraft[-1]))" else "" end),
      changelog: $changelog,
      changelogType: "markdown",
      releaseType: $type,
      gameVersions: $ids
    } + if $build.requires then { relations: { projects: [$build.requires[] | { slug: ., type: "requiredDependency" }] } } else {} end')

  # No retry: a repeated upload could publish the same version twice.
  response=$(curl -sS --fail-with-body --max-time 300 -H "X-Api-Token: $CURSEFORGE_TOKEN" \
    --form-string "metadata=$metadata" -F "file=@$directory/$file" "$api/projects/$project/upload-file") \
    || fail "The upload of $file failed: $response. Check on CurseForge whether it is there before you re-run this job."
  file_id=$(jq -r '.id // empty' <<< "$response" 2> /dev/null) || true
  [ -n "$file_id" ] || fail "CurseForge answered without a file ID: $response. Check on CurseForge whether $file is there before you re-run this job."
  echo "::notice::Published $file on CurseForge (project $project, file $file_id)"

  gh api "repos/$GITHUB_REPOSITORY/git/refs" -f "ref=refs/$marks/$file" -f "sha=$GITHUB_SHA" --silent \
    || echo "::warning::$file could not be marked as uploaded. If this job fails, a re-run would upload it again."
}

while read -r build; do
  file=$(jq -r '.file' <<< "$build")
  file=${file//\{version\}/$version}
  if grep -qxF "refs/$marks/$file" <<< "$uploaded"; then
    echo "::notice::CurseForge already has $file"
  else
    upload "$build" "$file"
  fi
done < <(jq -c '.[] | select(.curseforge)' "$builds")
