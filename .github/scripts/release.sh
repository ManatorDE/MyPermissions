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

# Prints the section "## <version>" of CHANGELOG.md
changelog() {
  awk -v heading="## $1" '
    { sub(/\r$/, "") }
    /^## / { found = ($0 == heading); next }
    found' CHANGELOG.md
}

# Stops if the version can't be published
check_release() {
  local version=$1 jar=$2 text
  [ -f "$jar" ] || fail "$jar does not exist"
  [[ ${version,,} != *snapshot* ]] || fail "$version is a snapshot and can't be published"
  text=$(changelog "$version")
  [ -n "${text//[[:space:]]/}" ] || fail "CHANGELOG.md has no section '## $version'"
}
