# Java SMTP Relay

Relay SMTP en Java 11 que recibe correo de Sterling File Gateway, extrae el MIME completo (`.eml` + adjuntos) para abrir en Outlook, y opcionalmente reenvía a un servidor upstream (MailHog, relay corporativo).

## Requisitos

- Java 11+
- Maven (solo para compilar; el despliegue es un fat JAR offline)

## Build

```bash
./scripts/build.sh
```

## Despliegue

```bash
./scripts/package-deploy.sh
# Genera dist/java-smtp-relay-1.0.0-deploy.tar.gz
```

## Arranque

```bash
./scripts/run-server.sh
# o
java -jar target/java-smtp-relay-1.0.0.jar
```

## Sterling

Configurar el consumer SMTP (`BPSMTPSENDEMAILPUT`):

| Parámetro | Valor |
|-----------|-------|
| RemoteHost | IP del relay |
| RemotePort | 2525 |

## Pruebas robustas

```bash
./scripts/run-robust-tests.sh
```

Incluye: tablas HTML, imagen inline (CID), adjuntos múltiples, ISO-8859-1, japonés, árabe, tabla de 200 filas.

## Salida por mensaje

```
mail-inbound/<fecha>/<messageId>/
  message.eml       → abrir en Outlook
  body.html         → cuerpo HTML extraído
  body.txt          → cuerpo texto plano
  metadata.json     → From, To, Subject, adjuntos, inline
  attachments/      → archivos adjuntos
  inline/           → imágenes embebidas (CID)
```

## Codificación

Soporta ASCII y caracteres con tilde (UTF-8, ISO-8859-1, quoted-printable, base64). Los nombres de adjunto codificados (`=?UTF-8?...?=`) se decodifican correctamente.
