#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

HOST="${1:-127.0.0.1}"
PORT="${2:-2525}"
DATA_DIR="${SMTP_DATA_DIR:-$ROOT/mail-inbound-test}"

export SMTP_DATA_DIR="$DATA_DIR"

echo "==> Build"
"$ROOT/scripts/build.sh" >/dev/null

echo "==> Reiniciar relay en :$PORT (data=$DATA_DIR)"
pkill -f "java-smtp-relay.*\.jar" 2>/dev/null || true
sleep 1
java -jar target/java-smtp-relay-*.jar "$PORT" &
SERVER_PID=$!
trap 'kill "$SERVER_PID" 2>/dev/null || true' EXIT
sleep 2

echo "==> Enviar suite de pruebas"
python3 "$ROOT/scripts/send-test-suite.py" "$HOST" "$PORT"
sleep 2

echo
echo "==> Verificar resultados"
FAIL=0
EXPECTED_BASE=(
  "message.eml"
  "metadata.json"
)

MSG_DIRS=$(find "$DATA_DIR" -mindepth 2 -maxdepth 2 -type d 2>/dev/null | sort)
COUNT=$(echo "$MSG_DIRS" | grep -c . || true)
echo "Mensajes recibidos: $COUNT (esperado >= 6)"

if [[ "$COUNT" -lt 6 ]]; then
  echo "FAIL: menos de 6 mensajes guardados"
  FAIL=1
fi

while IFS= read -r dir; do
  [[ -z "$dir" ]] && continue
  name=$(basename "$dir")
  for file in "${EXPECTED_BASE[@]}"; do
    if [[ ! -f "$dir/$file" ]]; then
      echo "FAIL $name: falta $file"
      FAIL=1
    fi
  done
  if [[ -f "$dir/metadata.json" ]]; then
    if grep -q '"hasHtmlBody": true' "$dir/metadata.json" && [[ ! -s "$dir/body.html" ]]; then
      echo "FAIL $name: body.html vacío o ausente"
      FAIL=1
    fi
    if grep -q '"hasTextBody": true' "$dir/metadata.json" && [[ ! -s "$dir/body.txt" ]]; then
      echo "FAIL $name: body.txt vacío o ausente"
      FAIL=1
    fi
    if grep -q '"inline": \[' "$dir/metadata.json" && grep -q '"inline": \[' "$dir/metadata.json" && ! grep -q '"inline": \[  \]' "$dir/metadata.json"; then
      inline_count=$(find "$dir/inline" -type f 2>/dev/null | wc -l)
      if [[ "$inline_count" -eq 0 ]]; then
        echo "FAIL $name: inline esperado sin archivos"
        FAIL=1
      fi
    fi
    if grep -q '"attachments": \[' "$dir/metadata.json" && ! grep -q '"attachments": \[  \]' "$dir/metadata.json"; then
      att_count=$(find "$dir/attachments" -type f 2>/dev/null | wc -l)
      if [[ "$att_count" -eq 0 ]]; then
        echo "FAIL $name: adjuntos esperados sin archivos"
        FAIL=1
      fi
    fi
  fi
done <<< "$MSG_DIRS"

FAILED_DIR="$DATA_DIR/failed"
if [[ -d "$FAILED_DIR" ]] && find "$FAILED_DIR" -name message.eml | grep -q .; then
  echo "FAIL: hay mensajes en $FAILED_DIR"
  find "$FAILED_DIR" -type f
  FAIL=1
fi

if [[ "$FAIL" -eq 0 ]]; then
  echo "PASS: suite robusta OK"
  echo "Revisar: $DATA_DIR"
else
  echo "FAIL: revisar logs y $DATA_DIR"
  exit 1
fi
