#!/bin/sh
set -eu
HERE=$(cd "$(dirname "$0")" && pwd)
WORK="$HERE/.work"
JAVAC="${JAVAC:-javac}"
mkdir -p "$WORK/classes" "$WORK/tool"
if [ ! -d "$WORK/logisim.app" ]; then
    git clone --depth 1 https://github.com/De-Rossi-Consulting/logisim.app.git "$WORK/logisim.app"
fi
LOGISIM="$WORK/logisim.app/logisim"
find "$LOGISIM/src" -name '*.java' > "$WORK/sources.txt"
LIBRARIES=$(find "$LOGISIM/libs" -name '*.jar' | sort | tr '\n' ':')
"$JAVAC" -nowarn -encoding UTF-8 --release 8 -cp "$LIBRARIES" -d "$WORK/classes" @"$WORK/sources.txt"
(cd "$LOGISIM/src" && find . -type f ! -name '*.java' | tar -cf - -T -) | (cd "$WORK/classes" && tar -xf -)
"$JAVAC" -nowarn -encoding UTF-8 -cp "$WORK/classes" -d "$WORK/tool" "$HERE/src/LogisimOracle.java"
echo "$WORK/tool:$WORK/classes:$LIBRARIES" > "$WORK/classpath.txt"
echo "Oracle ready. Example: ./oracle.sh fuzz /tmp/fuzz 42 10 && ./oracle.sh expect /tmp/fuzz"
