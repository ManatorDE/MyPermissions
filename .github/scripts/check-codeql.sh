#!/usr/bin/env bash
# Fails if CodeQL found an error or a security problem with the severity high or critical.
# These are the same limits that GitHub uses for pull requests, but there it only looks at new problems.
# Usage: check-codeql.sh <directory of the SARIF files>
set -euo pipefail
shopt -s nullglob

files=("$1"/*.sarif)
if [ ${#files[@]} -eq 0 ]; then
  echo "::error::CodeQL created no results in $1"
  exit 1
fi

problems=$(jq -r '
  .runs[]
  | ([.tool.driver, .tool.extensions[]?] | map(.rules[]?) | map({ key: .id, value: . }) | from_entries) as $rules
  | .results[]
  | (.ruleId // .rule.id) as $id
  | $rules[$id] as $rule
  # A result without a known rule counts as a problem, so nothing gets lost
  | select($rule == null
    or ($rule.properties["security-severity"] // "0" | tonumber) >= 7
    or ($rule.properties["problem.severity"] // $rule.defaultConfiguration.level) == "error")
  | .locations[0].physicalLocation as $place
  | "::error file=\($place.artifactLocation.uri),line=\($place.region.startLine // 1)::\($id): \(.message.text | gsub("\\s+"; " "))"' \
  "${files[@]}")

if [ -n "$problems" ]; then
  echo "$problems"
  exit 1
fi
echo "CodeQL found no serious problems"
