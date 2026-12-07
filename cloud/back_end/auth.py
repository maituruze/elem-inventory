"""JWT 认证与权限装饰器。"""

from __future__ import annotations

import datetime
import functools

import jwt
from flask import current_app, g, jsonify, request
from werkzeug.security import check_password_hash, generate_password_hash

from models import User, db


def hash_password(password: str) -> str:
    return generate_password_hash(password)


def verify_password(password: str, password_hash: str) -> bool:
    return check_password_hash(password_hash, password)


def create_token(user: User) -> str:
    payload = {
        "sub": str(user.id),
        "username": user.username,
        "role": user.role,
        "exp": datetime.datetime.utcnow()
        + datetime.timedelta(days=current_app.config["JWT_EXPIRES_DAYS"]),
        "iat": datetime.datetime.utcnow(),
    }
    return jwt.encode(payload, current_app.config["JWT_SECRET"], algorithm="HS256")


def _resolve_user() -> tuple[User | None, str | None]:
    header = request.headers.get("Authorization", "")
    if not header.lower().startswith("bearer "):
        return None, "缺少登录凭证"
    token = header[7:].strip()
    try:
        payload = jwt.decode(token, current_app.config["JWT_SECRET"], algorithms=["HS256"])
    except jwt.ExpiredSignatureError:
        return None, "登录已过期，请重新登录"
    except jwt.InvalidTokenError:
        return None, "登录凭证无效"
    try:
        user = db.session.get(User, int(payload.get("sub", 0)))
    except (TypeError, ValueError):
        return None, "登录凭证无效"
    if user is None:
        return None, "用户不存在"
    return user, None


def jwt_required(roles: list[str] | tuple[str, ...] | None = None):
    def decorator(func):
        @functools.wraps(func)
        def wrapper(*args, **kwargs):
            user, error = _resolve_user()
            if error:
                return jsonify({"ok": False, "error": error}), 401
            if user.status != "active":
                return (
                    jsonify({"ok": False, "error": "账号未通过审批或已停用，请联系管理员"}),
                    403,
                )
            if roles and user.role not in roles:
                return jsonify({"ok": False, "error": "没有权限执行该操作"}), 403
            g.current_user = user
            return func(*args, **kwargs)

        return wrapper

    return decorator
