#!/usr/bin/env bash
# Útvonaltervező próba a parancssorból, Gradle nélkül (gyors, kevés memória).
# A motort (app/src/main/.../RoutePlanner) és a CLI-t (app/src/test/.../RoutePlanner) fordítja
# javac-cal, a protobuf jarokat a Gradle cache-ből veszi. Súgó: scripts/route-planner.sh help
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT="$ROOT/build/route-planner"
CLASSES="$OUT/classes"
PKG=hu/krisz768/bettertuke/RoutePlanner
CACHE="${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1"

find_jar() {
    local jar
    jar=$(find "$CACHE/$1" -name "$2" 2>/dev/null | sort -V | tail -1)
    if [ -z "$jar" ]; then
        echo "Nem találom: $2 a Gradle cache-ben, előbb buildeld egyszer az appot." >&2
        exit 1
    fi
    echo "$jar"
}

CP="$(find_jar org.mobilitydata/gtfs-realtime-bindings/0.2.0 'gtfs-realtime-bindings-0.2.0.jar'):$(find_jar com.google.protobuf/protobuf-java/4.34.0 'protobuf-java-4.34.0.jar')"

SOURCES=("$ROOT"/app/src/main/java/$PKG/*.java "$ROOT/app/src/test/java/$PKG/GtfsFeed.java" "$ROOT/app/src/test/java/$PKG/RoutePlannerCli.java")

# Fordítás csak ha valamelyik forrás újabb a legutóbbinál
STAMP="$CLASSES/.stamp"
NEEDS_BUILD=0
if [ ! -f "$STAMP" ]; then
    NEEDS_BUILD=1
else
    for f in "${SOURCES[@]}"; do
        if [ "$f" -nt "$STAMP" ]; then NEEDS_BUILD=1; break; fi
    done
fi
if [ "$NEEDS_BUILD" = 1 ]; then
    rm -rf "$CLASSES"
    mkdir -p "$CLASSES"
    javac -encoding UTF-8 --release 17 -nowarn -cp "$CP" -d "$CLASSES" "${SOURCES[@]}"
    touch "$STAMP"
fi

exec java -Xmx256m -Drouteplanner.cache="$OUT" -cp "$CLASSES:$CP" hu.krisz768.bettertuke.RoutePlanner.RoutePlannerCli "$@"
