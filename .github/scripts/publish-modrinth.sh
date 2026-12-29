#!/usr/bin/env bash
# Uploads all JARs from builds.json to Modrinth, except those that Modrinth already has.
# Usage: publish-modrinth.sh <version> <directory of the JARs>
# Environment: MODRINTH_TOKEN, MODRINTH_PROJECT
set -euo pipefail
source "$(dirname "$0")/release.sh"

version=$1
directory=$2
api=${MODRINTH_API:-https://api.modrinth.com/v2}
user_agent="MyPermissions release workflow"

get() {
  curl -sS --fail-with-body --retry 3 --max-time 60 -A "$user_agent" "$api/$1"
}

project=$(get "project/$MODRINTH_PROJECT") || fail "Modrinth did not return the project: $project"
project_id=$(jq -r '.id' <<< "$project")
versions=$(get "project/$project_id/version?include_changelog=false") || fail "Modrinth did not return the versions: $versions"

# Uploads one JAR with its entry from builds.json
upload() {
  local build=$1 jar=$2 data response id slug required dependencies='[]'
  for slug in $(jq -r '.requires // [] | .[]' <<< "$build"); do
    required=$(get "project/$slug") || fail "Modrinth did not return the project $slug: $required"
    dependencies=$(jq -c --argjson project "$required" '. + [{ project_id: $project.id, dependency_type: "required" }]' <<< "$dependencies")
  done
  data=$(jq -nc --arg project "$project_id" --arg version "$version" --arg type "$(release_type "$version")" \
    --arg changelog "$(changelog "$version")" --argjson build "$build" --argjson dependencies "$dependencies" '{
      project_id: $project,
      name: "MyPermissions \($version)",
      version_number: $version,
      version_type: $type,
      changelog: $changelog,
      game_versions: $build.minecraft,
      loaders: $build.platforms,
      $dependencies,
      featured: false,
      status: "listed",
      file_parts: ["file"],
      primary_file: "file"
    }')

  # No retry: a repeated upload could publish the same version twice.
  response=$(curl -sS --fail-with-body --max-time 300 -A "$user_agent" -H "Authorization: $MODRINTH_TOKEN" \
    --form-string "data=$data" -F "file=@$jar;type=application/java-archive" "$api/version") \
    || fail "The upload to Modrinth failed: $response"
  id=$(jq -r '.id // empty' <<< "$response" 2> /dev/null) || true
  [ -n "$id" ] || fail "Modrinth answered without a version ID: $response"

  echo "::notice::Published ${jar##*/} on Modrinth: https://modrinth.com/plugin/$MODRINTH_PROJECT/version/$id"
  echo "published=true" >> "${GITHUB_OUTPUT:-/dev/null}"
}

while read -r build; do
  file=$(jq -r '.file' <<< "$build")
  file=${file//\{version\}/$version}
  if jq -e --arg version "$version" --arg file "$file" \
    'any(.[]; .version_number == $version and any(.files[]; .filename == $file))' <<< "$versions" > /dev/null; then
    echo "::notice::Modrinth already has $file"
    continue
  fi
  [ -n "${MODRINTH_TOKEN:-}" ] || fail "The repository secret MODRINTH_TOKEN is missing. Add it, then re-run this job."
  check_release "$version" "$directory/$file"
  upload "$build" "$directory/$file"
done < <(jq -c '.[]' "$builds")
