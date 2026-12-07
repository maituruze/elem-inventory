"""云端后端配置（开源版）。

所有敏感项均通过环境变量或 .env 注入，仓库内不包含任何真实域名、邮箱密码或密钥。
"""

from __future__ import annotations

import os
from pathlib import Path

from dotenv import load_dotenv

BASE_DIR = Path(__file__).resolve().parent
load_dotenv(BASE_DIR / ".env")


class Config:
    # 生产环境务必替换为 ≥32 位随机串（见 README「首次配置」）
    SECRET_KEY = os.getenv("SECRET_KEY", "change-me-in-dotenv")
    JWT_SECRET = os.getenv("JWT_SECRET", SECRET_KEY)
    JWT_EXPIRES_DAYS = int(os.getenv("JWT_EXPIRES_DAYS", "7"))

    DATA_DIR = Path(os.getenv("DATA_DIR", BASE_DIR / "data"))
    DATA_DIR.mkdir(parents=True, exist_ok=True)
    APK_DIR = Path(os.getenv("APK_DIR", DATA_DIR / "apk"))
    APK_DIR.mkdir(parents=True, exist_ok=True)
    _default_db = (DATA_DIR / "element.db").as_posix()
    SQLALCHEMY_DATABASE_URI = os.getenv("DATABASE_URL", f"sqlite:///{_default_db}")
    SQLALCHEMY_TRACK_MODIFICATIONS = False
    SQLALCHEMY_ENGINE_OPTIONS = {"pool_pre_ping": True}

    FRONTEND_DIR = Path(os.getenv("FRONTEND_DIR", BASE_DIR.parent / "front_end"))
    ADMIN_USERNAME = os.getenv("ADMIN_USERNAME", "admin")
    ADMIN_PASSWORD = os.getenv("ADMIN_PASSWORD", "admin123")
    ADMIN_DISPLAY_NAME = os.getenv("ADMIN_DISPLAY_NAME", "系统管理员")
    DEFAULT_BIN_PREFIX = os.getenv("DEFAULT_BIN_PREFIX", "A")

    # 邮箱验证码 SMTP（留空则无法发送验证码，可改用管理员审批/密码登录）
    EMAIL_SENDER = os.getenv("EMAIL_SENDER", "")
    EMAIL_PASSWORD = os.getenv("EMAIL_PASSWORD", "")
    EMAIL_SMTP_HOST = os.getenv("EMAIL_SMTP_HOST", "smtp.qq.com")
    EMAIL_SMTP_PORT = int(os.getenv("EMAIL_SMTP_PORT", "465"))
    CODE_EXPIRE_SECONDS = int(os.getenv("CODE_EXPIRE_SECONDS", "300"))
    CODE_RESEND_SECONDS = int(os.getenv("CODE_RESEND_SECONDS", "60"))

    MAX_CONTENT_LENGTH = 32 * 1024 * 1024
