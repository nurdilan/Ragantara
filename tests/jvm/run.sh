#!/bin/sh
# KOTLINC=/path/kotlinc JSON_JAR=/path/json.jar sh tests/jvm/run.sh
set -e
cd "$(dirname "$0")"
S=../../app/src/main/java/id/ragantara
LIB="$(dirname "$KOTLINC")/../lib/kotlinx-coroutines-core-jvm.jar"
"$KOTLINC" -nowarn *.kt $S/Api.kt $S/Social.kt $S/track/Polyline.kt $S/Store.kt $S/track/Track.kt $S/track/Recorder.kt $S/track/Privacy.kt -cp "$LIB:$JSON_JAR" -include-runtime -d /tmp/ragantara-tests.jar
java -cp "/tmp/ragantara-tests.jar:$LIB:$JSON_JAR" TestsKt
