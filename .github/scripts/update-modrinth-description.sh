#!/usr/bin/env bash
# Sets the summary and the description of the project on Modrinth.
# Usage: update-modrinth-description.sh <summary file> <description file>
# Environment: MODRINTH_TOKEN (needs the scope "Write projects") and MODRINTH_PROJECT
set -euo pipefail
source "$(dirname "$0")/release.sh"

summary=$(< "$1")
body=$(< "$2")
url=${MODRINTH_API:-https://api.modrinth.com/v2}/project/$MODRINTH_PROJECT
user_agent="MyPermissions release workflow"

[ -n "${MODRINTH_TOKEN:-}" ] || fail "The repository secret MODRINTH_TOKEN is missing"
[ -n "$summary" ] && [ -n "$body" ] || fail "The summary or the description is empty"

data=$(jq -nc --arg description "$summary" --arg body "$body" '{ $description, $body }')
response=$(curl -sS --fail-with-body --retry 3 --max-time 60 -X PATCH -A "$user_agent" \
  -H "Authorization: $MODRINTH_TOKEN" -H "Content-Type: application/json" --data "$data" "$url") \
  || fail "Modrinth did not accept the description: $response"

project=$(curl -sS --fail-with-body --retry 3 --max-time 60 -A "$user_agent" "$url") \
  || fail "Modrinth did not return the project: $project"
jq -e --arg description "$summary" --arg body "$body" \
  '.description == $description and (.body | rtrimstr("\n")) == $body' <<< "$project" > /dev/null \
  || fail "Modrinth shows a different description than the one sent"
echo "::notice::Updated the description on https://modrinth.com/plugin/$MODRINTH_PROJECT"
