"""登录、邮箱验证码注册、当前用户、找回/修改密码。"""

from __future__ import annotations

import datetime
import re

from flask import Blueprint, current_app, g, jsonify, request
from sqlalchemy import or_

from auth import create_token, hash_password, jwt_required, verify_password
from mailer import generate_code, send_verification_email
from models import User, VerificationCode, db

auth_bp = Blueprint("auth", __name__, url_prefix="/api/auth")

USERNAME_RE = re.compile(r"^[A-Za-z0-9_\-\u4e00-\u9fff]{3,32}$")
EMAIL_RE = re.compile(r"^[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}$")
PURPOSES = {"register", "reset", "bind"}


def _normalize_email(value: str) -> str:
    return (value or "").strip().lower()


def _validate_email(email: str) -> str | None:
    if not email:
        return "请输入邮箱地址"
    if len(email) > 128 or not EMAIL_RE.match(email):
        return "邮箱格式不正确"
    return None


def _derive_username(email: str) -> str:
    """未填写用户名时，从邮箱前缀生成合法且唯一的用户名。"""
    base = re.sub(r"[^A-Za-z0-9_\-]", "_", email.split("@", 1)[0]) or "user"
    base = base[:24] or "user"
    candidate = base
    index = 1
    while User.query.filter_by(username=candidate).first() is not None:
        index += 1
        candidate = f"{base}{index}"
    return candidate


def _latest_code(email: str, purpose: str) -> VerificationCode | None:
    return (
        VerificationCode.query.filter_by(email=email, purpose=purpose, used=False)
        .order_by(VerificationCode.id.desc())
        .first()
    )


def _check_code(email: str, purpose: str, code: str) -> str | None:
    record = _latest_code(email, purpose)
    if record is None:
        return "验证码无效或已过期，请重新获取"
    if record.expires_at and record.expires_at < datetime.datetime.now():
        return "验证码已过期，请重新获取"
    if record.code != (code or "").strip():
        return "验证码错误"
    return None


def _issue_code(email: str, purpose: str, display_name: str = "") -> tuple[dict, int]:
    last = (
        VerificationCode.query.filter_by(email=email, purpose=purpose)
        .order_by(VerificationCode.id.desc())
        .first()
    )
    resend = int(current_app.config["CODE_RESEND_SECONDS"])
    if last and last.created_at:
        elapsed = (datetime.datetime.now() - last.created_at).total_seconds()
        if elapsed < resend:
            wait = int(resend - elapsed) + 1
            return {"ok": False, "error": f"发送过于频繁，请 {wait} 秒后再试"}, 429

    code = generate_code(6)
    expires = datetime.datetime.now() + datetime.timedelta(
        seconds=int(current_app.config["CODE_EXPIRE_SECONDS"])
    )
    VerificationCode.query.filter_by(email=email, purpose=purpose).delete()
    record = VerificationCode(
        email=email,
        code=code,
        purpose=purpose,
        expires_at=expires,
        used=False,
        created_at=datetime.datetime.now(),
    )
    db.session.add(record)
    db.session.commit()

    ok, reason = send_verification_email(email, code, purpose=purpose, display_name=display_name)
    if not ok:
        db.session.delete(record)
        db.session.commit()
        return {
            "ok": False,
            "error": "验证码邮件发送失败，请稍后重试或联系管理员",
            "detail": reason,
        }, 502
    return {
        "ok": True,
        "message": "验证码已发送至邮箱，请查收（含垃圾邮件箱）",
        "expiresIn": int(current_app.config["CODE_EXPIRE_SECONDS"]),
        "resendAfter": resend,
    }, 200


@auth_bp.post("/send-code")
def send_code():
    data = request.get_json(silent=True) or {}
    email = _normalize_email(data.get("email"))
    purpose = (data.get("purpose") or "register").strip()
    if purpose not in PURPOSES:
        return jsonify({"ok": False, "error": "验证码用途无效"}), 400
    error = _validate_email(email)
    if error:
        return jsonify({"ok": False, "error": error}), 400

    existing = User.query.filter_by(email=email).first()
    if purpose == "register" and existing is not None:
        return jsonify({"ok": False, "error": "该邮箱已注册，请直接登录"}), 409
    if purpose == "reset" and existing is None:
        return jsonify({"ok": False, "error": "该邮箱尚未注册"}), 404
    if purpose == "bind" and existing is not None:
        return jsonify({"ok": False, "error": "该邮箱已被其他账号使用"}), 409

    payload, status = _issue_code(
        email, purpose, display_name=existing.display_name if existing else ""
    )
    return jsonify(payload), status


@auth_bp.post("/forgot-password")
def forgot_password():
    data = request.get_json(silent=True) or {}
    email = _normalize_email(data.get("email"))
    error = _validate_email(email)
    if error:
        return jsonify({"ok": False, "error": error}), 400
    user = User.query.filter_by(email=email).first()
    if user is None:
        return jsonify({"ok": False, "error": "该邮箱尚未注册"}), 404
    payload, status = _issue_code(email, "reset", display_name=user.display_name or "")
    return jsonify(payload), status


@auth_bp.post("/register")
def register():
    data = request.get_json(silent=True) or {}
    email = _normalize_email(data.get("email"))
    code = (data.get("code") or "").strip()
    password = data.get("password") or ""
    display_name = (data.get("displayName") or data.get("nickname") or "").strip()
    username = (data.get("username") or "").strip()

    error = _validate_email(email)
    if error:
        return jsonify({"ok": False, "error": error}), 400
    if not display_name:
        return jsonify({"ok": False, "error": "请填写昵称"}), 400
    if not code:
        return jsonify({"ok": False, "error": "请输入邮箱验证码"}), 400
    if not password or len(password) < 6:
        return jsonify({"ok": False, "error": "密码至少 6 位"}), 400
    if username and not USERNAME_RE.match(username):
        return jsonify({"ok": False, "error": "用户名需 3-32 位，支持中文/字母/数字/下划线"}), 400
    if User.query.filter_by(email=email).first():
        return jsonify({"ok": False, "error": "该邮箱已注册"}), 409
    if username and User.query.filter_by(username=username).first():
        return jsonify({"ok": False, "error": "用户名已存在"}), 409

    code_error = _check_code(email, "register", code)
    if code_error:
        return jsonify({"ok": False, "error": code_error}), 400

    is_first = User.query.count() == 0
    if not username:
        username = _derive_username(email)

    user = User(
        username=username,
        email=email,
        password_hash=hash_password(password),
        display_name=display_name or username,
        role="admin" if is_first else "user",
        status="active" if is_first else "pending",
        approved_at=datetime.datetime.now() if is_first else None,
        approved_by="system" if is_first else "",
    )
    db.session.add(user)
    VerificationCode.query.filter_by(email=email, purpose="register").delete()
    db.session.commit()
    return jsonify(
        {
            "ok": True,
            "needApproval": not is_first,
            "message": "注册成功，已自动成为管理员" if is_first else "注册成功，等待管理员审批后即可登录",
            "user": user.to_dict(),
        }
    )


@auth_bp.post("/reset-password")
def reset_password():
    data = request.get_json(silent=True) or {}
    email = _normalize_email(data.get("email"))
    code = (data.get("code") or "").strip()
    new_password = data.get("newPassword") or data.get("password") or ""
    error = _validate_email(email)
    if error:
        return jsonify({"ok": False, "error": error}), 400
    if not code:
        return jsonify({"ok": False, "error": "请输入邮箱验证码"}), 400
    if len(new_password) < 6:
        return jsonify({"ok": False, "error": "新密码至少 6 位"}), 400
    user = User.query.filter_by(email=email).first()
    if user is None:
        return jsonify({"ok": False, "error": "该邮箱尚未注册"}), 404
    code_error = _check_code(email, "reset", code)
    if code_error:
        return jsonify({"ok": False, "error": code_error}), 400
    user.password_hash = hash_password(new_password)
    VerificationCode.query.filter_by(email=email, purpose="reset").delete()
    db.session.commit()
    return jsonify({"ok": True, "message": "密码已重置，请使用新密码登录"})


@auth_bp.post("/change-email")
@jwt_required()
def change_email():
    """登录用户凭新邮箱验证码换绑邮箱。"""
    data = request.get_json(silent=True) or {}
    email = _normalize_email(data.get("email"))
    code = (data.get("code") or "").strip()
    error = _validate_email(email)
    if error:
        return jsonify({"ok": False, "error": error}), 400
    if not code:
        return jsonify({"ok": False, "error": "请输入新邮箱收到的验证码"}), 400
    user = g.current_user
    if email == (user.email or "").lower():
        return jsonify({"ok": False, "error": "新邮箱与当前邮箱相同"}), 400
    if User.query.filter(User.email == email, User.id != user.id).first():
        return jsonify({"ok": False, "error": "该邮箱已被其他账号使用"}), 409
    code_error = _check_code(email, "bind", code)
    if code_error:
        return jsonify({"ok": False, "error": code_error}), 400
    user.email = email
    VerificationCode.query.filter_by(email=email, purpose="bind").delete()
    db.session.commit()
    return jsonify({"ok": True, "message": f"邮箱已换绑为 {email}", "user": user.to_dict()})


@auth_bp.post("/login")
def login():
    data = request.get_json(silent=True) or {}
    account = (data.get("account") or data.get("username") or data.get("email") or "").strip()
    password = data.get("password") or ""
    if not account or not password:
        return jsonify({"ok": False, "error": "邮箱/用户名和密码不能为空"}), 400
    user = User.query.filter(
        or_(User.username == account, User.email == account.lower())
    ).first()
    if user is None or not verify_password(password, user.password_hash):
        return jsonify({"ok": False, "error": "邮箱/用户名或密码错误"}), 401
    if user.status == "pending":
        return jsonify({"ok": False, "error": "账号待管理员审批，请稍后再试"}), 403
    if user.status != "active":
        return jsonify({"ok": False, "error": "账号已停用，请联系管理员"}), 403

    user.last_login_at = datetime.datetime.now()
    db.session.commit()
    return jsonify({"ok": True, "token": create_token(user), "user": user.to_dict()})


@auth_bp.get("/me")
@jwt_required()
def me():
    return jsonify({"ok": True, "user": g.current_user.to_dict()})


@auth_bp.post("/password")
@jwt_required()
def change_password():
    data = request.get_json(silent=True) or {}
    old_password = data.get("oldPassword") or ""
    new_password = data.get("newPassword") or ""
    if len(new_password) < 6:
        return jsonify({"ok": False, "error": "新密码至少 6 位"}), 400
    user = g.current_user
    if not verify_password(old_password, user.password_hash):
        return jsonify({"ok": False, "error": "原密码不正确"}), 400
    user.password_hash = hash_password(new_password)
    db.session.commit()
    return jsonify({"ok": True, "message": "密码已更新，请重新登录"})
