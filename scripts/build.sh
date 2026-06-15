#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

mvn -o -q clean package
"$ROOT/scripts/fatjar.sh"

echo
echo "JAR generado (offline, dependencias desde lib/):"
ls -1 target/java-smtp-relay-*.jar
