#!/usr/bin/env bash
# Tests which messages notify-discord.sh sends and deletes. Discord and GitHub are replaced by the
# functions below, so nothing is sent.
# Usage: test-notify-discord.sh
set -euo pipefail
cd "$(dirname "$0")/../.."

STATE=$(mktemp -d)
export STATE DISCORD_WEBHOOK_URL=https://discord.invalid/hook GITHUB_REPOSITORY=owner/repo GITHUB_SHA=head
trap 'rm -rf "$STATE"' EXIT

# Discord: a new message gets the next number as its ID
curl() {
  local url="" delete=false argument
  for argument in "$@"; do
    case $argument in
      https://*) url=$argument ;;
      DELETE) delete=true ;;
    esac
  done
  if $delete; then
    echo "delete ${url##*/}" >> "$STATE/log"
    printf '%s' "${DELETE_STATUS:-204}"
  else
    cat > "$STATE/message"
    echo x >> "$STATE/sent"
    printf '{"id":"%s"}' "$((100 + $(wc -l < "$STATE/sent")))"
  fi
}

# GitHub: a ref is a file with the text of its commit
gh() {
  local arguments="$*" channel
  [ -z "${GITHUB_DOWN:-}" ] || return 1
  case $arguments in
    *matching-refs/discord/*)
      channel=${2##*/}
      if [ -f "$STATE/$channel" ]; then echo "[{\"ref\":\"refs/discord/$channel\",\"object\":{\"sha\":\"$channel\"}}]"; else echo '[]'; fi ;;
    *"-X DELETE"*) rm "$STATE/${4##*/}" ;;
    *git/commits/head*) echo tree ;;
    *git/commits/*) cat "$STATE/${2##*/}" ;;
    *git/commits*) printf '%s\n' "${4#message=}" > "$STATE/new"; echo new ;;
    *"-X PATCH"*) mv "$STATE/new" "$STATE/${4##*/}" ;;
    *ref=refs/discord/*)
      channel=${4##*/}
      [ ! -f "$STATE/$channel" ] || return 1
      mv "$STATE/new" "$STATE/$channel" ;;
    *) echo "unexpected: gh $arguments" >&2; return 1 ;;
  esac
}
export -f curl gh

# The version has to be in CHANGELOG.md for a real release, but not for this test
announce() {
  .github/scripts/notify-discord.sh "$1" > "$STATE/output"
}

expect() {
  local name=$1 expected=$2 actual
  actual=$(cat "$STATE/log" 2> /dev/null || true)
  : > "$STATE/log"
  if [ "$actual" != "$expected" ]; then
    echo "::error::$name: expected '$expected', but got '$actual'"
    exit 1
  fi
  echo "ok: $name"
}

announce 9.0.0-alpha.1
expect "the first alpha deletes nothing" ""
announce 9.0.0-alpha.2
expect "the next alpha replaces the last one" "delete 101"
announce 9.0.0-beta.1
expect "a beta replaces the alpha of the same version" "delete 102"
announce 9.1.0-alpha.1
expect "an alpha of a later version keeps the beta" ""
DELETE_STATUS=404 announce 9.0.0-beta.2
expect "a beta keeps the alpha of a later version" "delete 103"
announce 9.1.0-alpha.2
expect "a message that is already gone doesn't stop the next one" "delete 104"
announce 8.0.0
expect "a stable version deletes nothing" ""
DELETE_STATUS=500 announce 9.1.0-alpha.3
grep -q '::warning::The previous alpha message' "$STATE/output"
expect "an error of Discord is only a warning" "delete 106"
announce 9.1.0-alpha.4
expect "the version after an error is replaced again" "delete 108"
GITHUB_DOWN=1 announce 9.1.0-alpha.5
grep -q '::warning::The ID of the message' "$STATE/output"
expect "an error of GitHub is only a warning" ""
jq -e '.content | contains("@everyone") and contains("9.1.0-alpha.5")' "$STATE/message" > /dev/null
echo "ok: the message names the version"
