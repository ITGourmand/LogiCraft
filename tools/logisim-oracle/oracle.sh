#!/bin/sh
set -eu
HERE=$(cd "$(dirname "$0")" && pwd)
CLASSPATH_FILE="$HERE/.work/classpath.txt"
if [ ! -f "$CLASSPATH_FILE" ]; then
    echo "Run ./build-oracle.sh first." >&2
    exit 1
fi
exec java -Djava.awt.headless=true -cp "$(cat "$CLASSPATH_FILE")" LogisimOracle "$@"
