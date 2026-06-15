#!/usr/bin/env bash
set -euo pipefail

# Refresca lib/ desde Maven Central (solo cuando se necesiten nuevas versiones).
# El build normal usa mvn -o y no descarga nada de red.

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

mkdir -p lib

mvn -q dependency:copy -Dartifact=org.subethamail:subethasmtp:3.1.7 -DoutputDirectory=lib
mvn -q dependency:copy -Dartifact=com.sun.mail:javax.mail:1.6.2 -DoutputDirectory=lib
mvn -q dependency:copy -Dartifact=javax.activation:activation:1.1.1 -DoutputDirectory=lib
mvn -q dependency:copy -Dartifact=org.slf4j:slf4j-api:1.7.36 -DoutputDirectory=lib
mvn -q dependency:copy -Dartifact=org.slf4j:slf4j-simple:1.7.36 -DoutputDirectory=lib

echo "Librerías locales en lib/:"
ls -1 lib/*.jar
