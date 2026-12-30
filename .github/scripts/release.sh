# shellcheck shell=bash
# Shared by the publish scripts, which load it with "source".

fail() {
  echo "::error::$1"
  exit 1
}

# Prints release, beta or alpha for a version number
release_type() {
  case ${1,,} in
    *alpha*) echo alpha ;;
    *beta* | *pre* | *rc*) echo beta ;;
    *) echo release ;;
  esac
}

# Prints the section "## <version>" of a file. Alpha and beta versions use the section of the
# version they lead to, so 2.0.0-beta.1 has the changes of 2.0.0.
section() {
  awk -v heading="## ${2%%-*}" '
    { sub(/\r$/, "") }
    /^## / { found = ($0 == heading); next }
    found' "$1"
}

changelog() {
  section CHANGELOG.md "$1"
}

risks() {
  section .github/discord/known-risks.md "$1"
}

# The JARs of a version with their platforms and Minecraft versions
# shellcheck disable=SC2034 # used by the scripts that load this one
builds=.github/builds.json

# Stops if the version can't be published
check_release() {
  local version=$1 jar=$2 text
  [ -f "$jar" ] || fail "$jar does not exist"
  [[ ${version,,} != *snapshot* ]] || fail "$version is a snapshot and can't be published"
  text=$(changelog "$version")
  [ -n "${text//[[:space:]]/}" ] || fail "CHANGELOG.md has no section '## ${version%%-*}'"
}
