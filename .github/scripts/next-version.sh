#!/usr/bin/env bash
# Prints the version that follows <current> (MAJOR.MINOR.PATCH, the version in gradle.properties).
#
#   next-version.sh <current> <patch | minor | major | none | auto>
#
# "auto" reads the Conventional Commits since the last tag v*: a breaking change ("feat!:" or a "BREAKING CHANGE:"
# footer) gives a major (a minor while the major is 0), a "feat:" a minor, anything else a patch.
set -euo pipefail

current=${1:?usage: next-version.sh <current> <patch|minor|major|none|auto>}
bump=${2:?usage: next-version.sh <current> <patch|minor|major|none|auto>}

if ! [[ $current =~ ^([0-9]+)\.([0-9]+)\.([0-9]+)$ ]]; then
    echo "the version in gradle.properties must be MAJOR.MINOR.PATCH, not '$current'" >&2
    exit 1
fi
major=${BASH_REMATCH[1]}
minor=${BASH_REMATCH[2]}
patch=${BASH_REMATCH[3]}

if [ "$bump" = auto ]; then
    previous=$(git describe --tags --abbrev=0 --match 'v*' 2> /dev/null || true)
    range=${previous:+$previous..}HEAD
    subjects=$(git log --format=%s "$range")
    bodies=$(git log --format=%b "$range")
    if grep -qE '^[a-z]+(\([^)]*\))?!:' <<< "$subjects" || grep -q '^BREAKING CHANGE:' <<< "$bodies"; then
        if [ "$major" = 0 ]; then bump="minor"; else bump="major"; fi
    elif grep -qE '^feat(\([^)]*\))?:' <<< "$subjects"; then
        bump="minor"
    else
        bump="patch"
    fi
    echo "auto: $bump (commits since ${previous:-the first commit})" >&2
fi

case "$bump" in
    major) echo "$((major + 1)).0.0" ;;
    minor) echo "$major.$((minor + 1)).0" ;;
    patch) echo "$major.$minor.$((patch + 1))" ;;
    none) echo "$current" ;;
    *)
        echo "unknown bump '$bump' (patch, minor, major, none or auto)" >&2
        exit 1
        ;;
esac
