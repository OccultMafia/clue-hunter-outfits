#!/usr/bin/env sh
# Compiles the pure classes (data + Planner) with tools/SelfTests.jtool and runs the tests. JDK 11+.
#   sh tools/self-test.sh
set -e
cd "$(dirname "$0")/.."
API=$(ls "$HOME"/.runelite/pureapi/lib/runelite-api-1.13.10.jar)
OUT=$(mktemp -d)
cp tools/SelfTests.jtool "$OUT/SelfTests.java"
TEST="$OUT/SelfTests.java"
CP="$OUT:$API"
if command -v cygpath >/dev/null; then CP=$(cygpath -wp "$CP"); TEST=$(cygpath -w "$TEST"); D=$(cygpath -w "$OUT"); else D="$OUT"; fi
javac -nowarn -encoding UTF-8 -d "$D" -cp "$CP" Item.java Items.java Req.java Tele.java Step.java OutfitSet.java Planner.java "$TEST"
java -cp "$CP" SelfTests
