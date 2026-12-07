"""管理员用户管理：审批、角色、启停、重置密码。"""

from __future__ import annotations

import datetime

from flask import Blueprint, g, jsonify, request

from auth import hash_password, jwt_required
from models import User, db

users_bp = Blueprint("users", __name__, url_prefix="/api/users")


def _admin_count() -> int:
    return User.query.filter_by(role="admin", status="active").count()


def _get_user(user_id: int) -> User | None:
    return db.session.get(User, user_id)


@users_bp.get("")
@jwt_required(["admin"])
def list_users():
    users = User.query.order_by(User.created_at.desc()).all()
    pending = [u for u in users if u.status == "pending"]
    return jsonify({"ok": True, "items": [u.to_dict() for u in users], "pending": len(pending)})


@users_bp.post("/<int:user_id>/approve")
@jwt_required(["admin"])
def approve_user(user_id: int):
    user = _get_user(user_id)
    if user is None:
        return jsonify({"ok": False, "error": "用户不存在"}), 404
    if user.status == "disabled":
        return jsonify({"ok": False, "error": "已停用用户请先启用"}), 400
    user.status = "active"
    user.approved_at = datetime.datetime.now()
    user.approved_by = g.current_user.username
    db.session.commit()
    return jsonify({"ok": True, "user": user.to_dict()})


@users_bp.post("/<int:user_id>/role")
@jwt_required(["admin"])
def set_role(user_id: int):
    data = request.get_json(silent=True) or {}
    role = (data.get("role") or "").strip()
    if role not in {"admin", "user"}:
        return jsonify({"ok": False, "error": "角色只能是 admin 或 user"}), 400
    user = _get_user(user_id)
    if user is None:
        return jsonify({"ok": False, "error": "用户不存在"}), 404
    if user.role == "admin" and role != "admin" and _admin_count() <= 1:
        return jsonify({"ok": False, "error": "至少保留一个管理员"}), 400
    user.role = role
    db.session.commit()
    return jsonify({"ok": True, "user": user.to_dict()})


@users_bp.post("/<int:user_id>/status")
@jwt_required(["admin"])
def set_status(user_id: int):
    data = request.get_json(silent=True) or {}
    status = (data.get("status") or "").strip()
    if status not in {"active", "disabled", "pending"}:
        return jsonify({"ok": False, "error": "状态无效"}), 400
    user = _get_user(user_id)
    if user is None:
        return jsonify({"ok": False, "error": "用户不存在"}), 404
    if user.id == g.current_user.id and status != "active":
        return jsonify({"ok": False, "error": "不能停用当前登录账号"}), 400
    if user.role == "admin" and status != "active" and _admin_count() <= 1:
        return jsonify({"ok": False, "error": "至少保留一个可用管理员"}), 400
    user.status = status
    if status == "active" and user.approved_at is None:
        user.approved_at = datetime.datetime.now()
        user.approved_by = g.current_user.username
    db.session.commit()
    return jsonify({"ok": True, "user": user.to_dict()})


@users_bp.post("/<int:user_id>/reset-password")
@jwt_required(["admin"])
def reset_password(user_id: int):
    data = request.get_json(silent=True) or {}
    password = data.get("password") or ""
    if len(password) < 6:
        return jsonify({"ok": False, "error": "密码至少 6 位"}), 400
    user = _get_user(user_id)
    if user is None:
        return jsonify({"ok": False, "error": "用户不存在"}), 404
    user.password_hash = hash_password(password)
    db.session.commit()
    return jsonify({"ok": True, "message": f"已重置 {user.username} 的密码"})
