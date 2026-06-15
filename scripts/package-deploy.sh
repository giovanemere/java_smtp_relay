#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

VERSION="$(mvn -o -q help:evaluate -Dexpression=project.version -DforceStdout)"
DIST_DIR="$ROOT/dist"
STAGE_DIR="$DIST_DIR/java-smtp-relay-${VERSION}-deploy"
ARCHIVE="$DIST_DIR/java-smtp-relay-${VERSION}-deploy.tar.gz"

"$ROOT/scripts/build.sh" >/dev/null

rm -rf "$STAGE_DIR"
mkdir -p "$STAGE_DIR"

cp "target/java-smtp-relay-${VERSION}.jar" "$STAGE_DIR/"
cp smtp.properties.example "$STAGE_DIR/smtp.properties"

cat > "$STAGE_DIR/start.sh" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
exec java -jar java-smtp-relay-1.1.0.jar "$@"
EOF
chmod +x "$STAGE_DIR/start.sh"

cat > "$STAGE_DIR/LEEME.txt" <<EOF
SMTP Relay - despliegue standalone
===================================

REQUISITO: Java 11+ (ej. OpenJDK 11.0.30)

CONTENIDO
---------
  java-smtp-relay-${VERSION}.jar   Relay SMTP autocontenido (fat JAR)
  smtp.properties                  Configuracion completa
  start.sh                         Arranque rapido
  LEEME.txt                        Esta guia

ARRANQUE
--------
  tar -xzf java-smtp-relay-${VERSION}-deploy.tar.gz
  cd java-smtp-relay-${VERSION}-deploy
  vi smtp.properties
  ./start.sh

  O: java -jar java-smtp-relay-${VERSION}.jar --help

PUERTO POR DEFECTO
------------------
  SMTP: 2525 (evita conflicto con MailHog en 1025)

STERLING FILE GATEWAY
---------------------
  Configurar el consumer SMTP (BPSMTPSENDEMAILPUT):
    RemoteHost = IP del relay
    RemotePort = 2525

  O en customer_overrides.properties (lab):
    evf_configuration.filegateway.smtpHost=<relay-host>
    evf_configuration.filegateway.smtpPort=2525

SALIDA POR MENSAJE
------------------
  mail-inbound/<fecha>/<messageId>/
    message.eml       Abrir en Outlook (doble clic)
    metadata.json     From, To, Subject, adjuntos
    attachments/      Archivos extraidos del MIME

CODIFICACION
------------
  Soporta ASCII y tildes (UTF-8, ISO-8859-1, quoted-printable, base64).
  Nombres de adjuntos con acentos se decodifican (=?UTF-8?...?=).

RELAY UPSTREAM (OPCIONAL)
-------------------------
  smtp.relay.enabled=true
  smtp.relay.host=192.168.137.47
  smtp.relay.port=1025
  (MailHog lab)
EOF

mkdir -p "$DIST_DIR"
tar -czf "$ARCHIVE" -C "$DIST_DIR" "java-smtp-relay-${VERSION}-deploy"

echo "Paquete creado: $ARCHIVE"
echo
echo "Contenido:"
tar -tzf "$ARCHIVE"
echo
ls -lh "$ARCHIVE"
