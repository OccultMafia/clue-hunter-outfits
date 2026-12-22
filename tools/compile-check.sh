#!/usr/bin/env sh
# Compiles every .java in the script folder against the PureApi stubs and the RuneLite jars, to
# catch errors before the Scripter's hot reload does. Output goes to a temp folder (never out/).
#   sh tools/compile-check.sh
set -e
cd "$(dirname "$0")/.."
H="$HOME/.runelite"
SEP=":"
CP=$(ls "$H"/pureapi/ide/PureApi-stubs-*.jar | head -1)$SEP$(ls "$H"/pureapi/lib/runelite-api-1.13.10.jar)
for j in "$H"/repository2/*.jar; do
  case "$j" in *1.13.9*|*natives*) continue;; esac
  CP="$CP$SEP$j"
done
command -v cygpath >/dev/null && CP=$(cygpath -wp "$(echo "$CP" | tr ";" ":")")
OUT=$(mktemp -d)
javac -nowarn -encoding UTF-8 -proc:none -d "$OUT" -cp "$CP" $(find . -name '*.java' -not -path './out/*' -not -path './.idea/*' -not -path './tools/*')
rm -rf "$OUT"
echo "compile OK"
