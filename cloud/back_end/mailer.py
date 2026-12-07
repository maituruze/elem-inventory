"""QQ 邮箱 SMTP 验证码邮件（复用加热台控制器项目的成熟实现）。"""

from __future__ import annotations

import random
import smtplib
import string
from email.mime.multipart import MIMEMultipart
from email.mime.text import MIMEText

from flask import current_app

PURPOSE_LABELS = {
    "register": "注册",
    "reset": "找回密码",
    "bind": "换绑邮箱",
}


def generate_code(length: int = 6) -> str:
    return "".join(random.choice(string.digits) for _ in range(length))


def send_verification_email(receiver: str, code: str, purpose: str = "register", display_name: str = "") -> tuple[bool, str]:
    """发送验证码邮件，成功返回 (True, "")，失败返回 (False, 原因)。"""
    sender = current_app.config["EMAIL_SENDER"]
    password = current_app.config["EMAIL_PASSWORD"]
    label = PURPOSE_LABELS.get(purpose, "验证")
    minutes = max(1, int(current_app.config["CODE_EXPIRE_SECONDS"]) // 60)

    subject = f"【ELEM·库】{label}验证码：{code}"
    body = (
        f"您好{'，' + display_name if display_name else ''}：\n\n"
        f"您正在进行 ELEM·库 元器件库存管理系统「{label}」操作，验证码为：\n\n"
        f"    {code}\n\n"
        f"验证码 {minutes} 分钟内有效，请勿泄露给他人。\n"
        f"如非本人操作，请忽略本邮件。\n\n"
        f"—— ELEM·库 元器件库存管理系统"
    )

    msg = MIMEMultipart()
    msg["From"] = sender
    msg["To"] = receiver
    msg["Subject"] = subject
    msg.attach(MIMEText(body, "plain", "utf-8"))

    server = None
    try:
        server = smtplib.SMTP_SSL(
            current_app.config["EMAIL_SMTP_HOST"],
            int(current_app.config["EMAIL_SMTP_PORT"]),
            timeout=15,
        )
        server.login(sender, password)
        server.sendmail(sender, [receiver], msg.as_string())
        current_app.logger.info("验证码邮件已发送至 %s（%s）", receiver, purpose)
        return True, ""
    except Exception as exc:  # noqa: BLE001 - 邮件失败需要回传前端
        current_app.logger.warning("验证码邮件发送失败 %s: %s", receiver, exc)
        return False, str(exc)
    finally:
        if server is not None:
            try:
                server.quit()
            except Exception:  # noqa: BLE001
                pass
