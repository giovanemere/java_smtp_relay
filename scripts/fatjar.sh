#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

VERSION="$(mvn -o -q help:evaluate -Dexpression=project.version -DforceStdout)"
THIN_JAR="target/java-smtp-relay-${VERSION}.jar"
SERVER_JAR="target/java-smtp-relay-${VERSION}.jar"

if [[ ! -f "$THIN_JAR" ]]; then
  echo "No se encontró $THIN_JAR. Ejecuta primero: mvn -o package" >&2
  exit 1
fi

staging="$(mktemp -d)"
(
  cd "$staging"
  jar xf "$ROOT/$THIN_JAR"
  for lib_jar in subethasmtp-3.1.7.jar javax.mail-1.6.2.jar activation-1.1.1.jar slf4j-api-1.7.36.jar slf4j-simple-1.7.36.jar; do
    jar xf "$ROOT/lib/$lib_jar"
  done
  find . -name '*.SF' -delete
  find . -name '*.DSA' -delete
  find . -name '*.RSA' -delete
  cat > META-INF/MANIFEST.MF <<EOF
Manifest-Version: 1.0
Main-Class: com.sterling.smtp.SmtpRelayMain

EOF
  jar cfm "$ROOT/$SERVER_JAR" META-INF/MANIFEST.MF .
)

rm -rf "$staging"

echo "Fat JAR creado:"
ls -1 "$SERVER_JAR"
