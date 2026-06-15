#!/usr/bin/env python3
"""Suite de pruebas robustas para java_smtp_relay."""

from __future__ import annotations

import base64
import smtplib
import sys
from email import encoders
from email.header import Header
from email.mime.base import MIMEBase
from email.mime.image import MIMEImage
from email.mime.multipart import MIMEMultipart
from email.mime.text import MIMEText
from email.utils import formatdate, make_msgid

HOST = sys.argv[1] if len(sys.argv) > 1 else "127.0.0.1"
PORT = int(sys.argv[2]) if len(sys.argv) > 2 else 2525

# PNG 1x1 rojo
PNG_1X1 = base64.b64decode(
    "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=="
)


def send(msg: MIMEMultipart, label: str) -> None:
    msg["Date"] = formatdate(localtime=True)
    if "Message-ID" not in msg:
        msg["Message-ID"] = make_msgid(domain="sterling.test")
    with smtplib.SMTP(HOST, PORT, timeout=15) as smtp:
        smtp.send_message(msg)
    print(f"OK  {label}")


def test_html_table_multilang() -> None:
    msg = MIMEMultipart("alternative")
    msg["From"] = "sterling_dev@colpatria.com"
    msg["To"] = "ops@colpatria.com"
    msg["Subject"] = str(
        Header(
            "Tabla multilenguaje: ES ñáéíóú | EN hello | PT ção | 日本語 | 中文 | العربية",
            "utf-8",
        )
    )

    plain = (
        "Español: información y gestión\n"
        "English: transfer report\n"
        "Português: informação bancária\n"
        "日本語: 振込レポート\n"
        "中文: 转账报告\n"
        "العربية: تقرير التحويل"
    )
    html = """
    <html><body>
    <h2>Reporte Sterling MFT</h2>
    <table border="1" cellpadding="6" cellspacing="0">
      <tr><th>Idioma</th><th>Texto</th><th>Monto</th></tr>
      <tr><td>Español</td><td>Recaudo domiciliación Bogotá</td><td>$1.250.000</td></tr>
      <tr><td>English</td><td>Direct debit collection</td><td>$1,250,000</td></tr>
      <tr><td>Português</td><td>Cobrança bancária São Paulo</td><td>R$ 6.200,00</td></tr>
      <tr><td>日本語</td><td>口座振替レポート</td><td>¥ 180,000</td></tr>
      <tr><td>中文</td><td>代扣报告</td><td>¥ 180,000</td></tr>
      <tr><td>العربية</td><td>تقرير الخصم المباشر</td><td>١٬٢٥٠٬٠٠٠</td></tr>
    </table>
    </body></html>
  """
    msg.attach(MIMEText(plain, "plain", "utf-8"))
    msg.attach(MIMEText(html, "html", "utf-8"))
    send(msg, "HTML table + multilenguaje")


def test_inline_image_html() -> None:
    msg = MIMEMultipart("related")
    msg["From"] = "sterling_dev@colpatria.com"
    msg["To"] = "ops@colpatria.com"
    msg["Subject"] = "Imagen inline en cuerpo HTML"

    html = """
    <html><body>
      <p>Logo del reporte:</p>
      <img src="cid:logo_sterling">
      <p>Validación visual para Outlook.</p>
    </body></html>
    """
    msg.attach(MIMEText(html, "html", "utf-8"))

    image = MIMEImage(PNG_1X1, _subtype="png")
    image.add_header("Content-ID", "<logo_sterling>")
    image.add_header("Content-Disposition", "inline", filename="logo_sterling.png")
    msg.attach(image)
    send(msg, "Imagen inline CID en HTML")


def test_nested_mixed_attachments() -> None:
    msg = MIMEMultipart("mixed")
    msg["From"] = "sterling_dev@colpatria.com"
    msg["To"] = "ops@colpatria.com"
    msg["Subject"] = str(Header("Adjuntos múltiples: CSV + PDF + imagen", "utf-8"))

    body = MIMEMultipart("alternative")
    body.attach(MIMEText("Cuerpo ASCII simple.", "plain", "us-ascii"))
    body.attach(MIMEText("<p>Cuerpo <b>HTML</b> con acentos: gestión.</p>", "html", "utf-8"))
    msg.attach(body)

    csv = MIMEBase("text", "csv")
    csv.set_payload("id,nombre,monto\n1,José García,1000\n".encode("utf-8"))
    encoders.encode_base64(csv)
    csv.add_header("Content-Disposition", "attachment", filename="recaudo_ñ.csv")
    msg.attach(csv)

    pdf = MIMEBase("application", "pdf")
    pdf.set_payload(b"%PDF-1.4 minimal fake pdf for test")
    encoders.encode_base64(pdf)
    pdf.add_header("Content-Disposition", "attachment", filename="informe.pdf")
    msg.attach(pdf)

    img = MIMEImage(PNG_1X1, _subtype="png")
    img.add_header("Content-Disposition", "attachment", filename="grafico.png")
    msg.attach(img)

    send(msg, "Mixed: alternative + 3 adjuntos")


def test_iso8859_subject_body() -> None:
    msg = MIMEMultipart()
    msg["From"] = "sterling_dev@colpatria.com"
    msg["To"] = "ops@colpatria.com"
    msg["Subject"] = str(Header("Asunto ISO-8859-1: Señoría y gestión", "iso-8859-1"))
    text = "Contenido con tildes en ISO-8859-1: información, corazón, Niño."
    msg.attach(MIMEText(text, "plain", "iso-8859-1"))
    send(msg, "ISO-8859-1 subject + body")


def test_encoded_filename_japanese() -> None:
    msg = MIMEMultipart()
    msg["From"] = "sterling_dev@colpatria.com"
    msg["To"] = "ops@colpatria.com"
    msg["Subject"] = str(Header("日本語ファイル名テスト", "utf-8"))

    part = MIMEBase("application", "octet-stream")
    part.set_payload("振込データ\n".encode("utf-8"))
    encoders.encode_base64(part)
    part.add_header("Content-Disposition", "attachment", filename=("utf-8", "", "振込_レポート.csv"))
    msg.attach(part)
    send(msg, "Nombre adjunto japonés UTF-8")


def test_large_html_body() -> None:
    rows = "".join(
        f"<tr><td>{i}</td><td>Cliente ñáéí {i}</td><td>{i * 1000}</td></tr>"
        for i in range(1, 201)
    )
    html = f"<html><body><table>{rows}</table></body></html>"
    msg = MIMEMultipart("alternative")
    msg["From"] = "sterling_dev@colpatria.com"
    msg["To"] = "ops@colpatria.com"
    msg["Subject"] = "Tabla grande 200 filas"
    msg.attach(MIMEText("Resumen ASCII", "plain", "us-ascii"))
    msg.attach(MIMEText(html, "html", "utf-8"))
    send(msg, "HTML tabla grande (200 filas)")


def main() -> int:
    tests = [
        test_html_table_multilang,
        test_inline_image_html,
        test_nested_mixed_attachments,
        test_iso8859_subject_body,
        test_encoded_filename_japanese,
        test_large_html_body,
    ]
    print(f"Enviando {len(tests)} pruebas a {HOST}:{PORT}")
    failed = 0
    for test in tests:
        try:
            test()
        except Exception as exc:
            failed += 1
            print(f"FAIL {test.__name__}: {exc}", file=sys.stderr)
    print(f"\nResultado: {len(tests) - failed}/{len(tests)} enviados")
    return 1 if failed else 0


if __name__ == "__main__":
    raise SystemExit(main())
