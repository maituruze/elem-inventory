"""第三方 AI 调用：授权码管理、能力清单、只读与受限写接口。

鉴权：请求头 X-AI-Code（或 ?code=），授权码由系统用户在“设置与权限 → AI 授权码”中创建/删除。
写操作的权限与授权码所属账号的角色一致（例如新增/编辑元器件仍仅管理员可用）。
"""

from __future__ import annotations

import datetime
import secrets
from functools import wraps

from flask import Blueprint, g, jsonify, request
from sqlalchemy import func, or_

from api_bins import _bin_payload
from api_parts import _part_payload
from api_suppliers import _supplier_payload
from auth import jwt_required
from models import AiAccessCode, Bin, Part, Supplier, Transaction, User, db
from services import (
    apply_stock_change,
    bins_overview,
    log_transaction,
    part_to_dict,
    status_of,
    transaction_to_dict,
)

ai_bp = Blueprint("ai", __name__, url_prefix="/api/ai")
ai_codes_bp = Blueprint("ai_codes", __name__, url_prefix="/api/ai-codes")

MAX_CODES_PER_USER = 10


def _read_limit(default: int = 100, maximum: int = 500) -> int:
    try:
        value = int(request.args.get("limit", default) or default)
    except (TypeError, ValueError):
        value = default
    return max(1, min(value, maximum))


# ---------------- 授权码鉴权 ----------------
def ai_code_required(fn):
    @wraps(fn)
    def wrapper(*args, **kwargs):
        code = (request.headers.get("X-AI-Code") or request.args.get("code") or "").strip()
        if not code:
            return (
                jsonify(
                    {
                        "ok": False,
                        "error": "缺少授权码：请在请求头 X-AI-Code 中提供，例如 X-AI-Code: ai_xxx",
                    }
                ),
                401,
            )
        record = AiAccessCode.query.filter_by(code=code).first()
        if record is None:
            return jsonify({"ok": False, "error": "授权码无效或已被删除"}), 401
        user = db.session.get(User, record.user_id)
        if user is None or user.status != "active":
            return jsonify({"ok": False, "error": "授权码所属账号不可用"}), 403
        record.last_used_at = datetime.datetime.now()
        db.session.commit()
        g.current_user = user
        g.ai_code = record
        return fn(*args, **kwargs)

    return wrapper


def _is_admin() -> bool:
    return g.current_user.role == "admin"


# ---------------- 授权码管理（登录用户管理自己的授权码） ----------------
@ai_codes_bp.get("")
@jwt_required()
def list_codes():
    items = (
        AiAccessCode.query.filter_by(user_id=g.current_user.id)
        .order_by(AiAccessCode.id.desc())
        .all()
    )
    return jsonify({"ok": True, "items": [item.to_dict() for item in items]})


@ai_codes_bp.post("")
@jwt_required()
def create_code():
    data = request.get_json(silent=True) or {}
    label = (data.get("label") or "").strip()[:64] or "AI 授权码"
    count = AiAccessCode.query.filter_by(user_id=g.current_user.id).count()
    if count >= MAX_CODES_PER_USER:
        return jsonify({"ok": False, "error": f"每个账号最多创建 {MAX_CODES_PER_USER} 个授权码"}), 400
    record = AiAccessCode(
        user_id=g.current_user.id,
        label=label,
        code=f"ai_{secrets.token_urlsafe(24)}",
    )
    db.session.add(record)
    db.session.commit()
    return jsonify({"ok": True, "item": record.to_dict()})


@ai_codes_bp.delete("/<int:code_id>")
@jwt_required()
def delete_code(code_id: int):
    record = db.session.get(AiAccessCode, code_id)
    if record is None or record.user_id != g.current_user.id:
        return jsonify({"ok": False, "error": "授权码不存在"}), 404
    db.session.delete(record)
    db.session.commit()
    return jsonify({"ok": True})


# ---------------- 能力清单 ----------------
def _manifest() -> dict:
    return {
        "service": "ELEM·库 元器件库存管理系统",
        "version": "1.0",
        "auth": {
            "header": "X-AI-Code",
            "example": "X-AI-Code: ai_xxx",
            "note": "向系统用户索取授权码；用户在“设置与权限 → AI 授权码”中新增或删除授权码。",
        },
        "read": [
            {"method": "GET", "path": "/api/ai/capabilities", "description": "获取本能力清单"},
            {"method": "GET", "path": "/api/ai/stats", "description": "库存总量、品类数、预警与缺货统计"},
            {
                "method": "GET",
                "path": "/api/ai/parts",
                "description": "查询元器件列表",
                "params": {"q": "型号/封装/分类/库位关键字", "category": "分类", "status": "good/warn/bad", "limit": "1-500，默认 100"},
            },
            {"method": "GET", "path": "/api/ai/bins", "description": "料盒概览（每个盒子的元件种类、在库数、健康度）"},
            {"method": "GET", "path": "/api/ai/bins/{料盒码}", "description": "单个料盒详情与盒内元器件"},
            {
                "method": "GET",
                "path": "/api/ai/suppliers",
                "description": "查询供应商名录",
                "params": {"q": "名称/商品类型/备注关键字", "type": "商品类型"},
            },
            {
                "method": "GET",
                "path": "/api/ai/transactions",
                "description": "最近出入库流水",
                "params": {"limit": "1-500", "partKey": "型号键", "username": "操作人"},
            },
        ],
        "write": [
            {
                "method": "POST",
                "path": "/api/ai/parts/{id}/adjust",
                "description": "出入库调整（正数入库，负数出库），会按授权码所属账号记录流水",
                "body": {"delta": "整数，非 0", "reason": "调整原因"},
                "permission": "所有账号",
            },
            {
                "method": "POST",
                "path": "/api/ai/bins/assign",
                "description": "批量把元器件放入料盒（无库存变动）",
                "body": {"code": "料盒码", "partIds": "[元器件ID]"},
                "permission": "所有账号",
            },
            {
                "method": "POST",
                "path": "/api/ai/bins/remove",
                "description": "批量把元器件移出料盒（仅清空库位）",
                "body": {"code": "料盒码", "partIds": "[元器件ID]"},
                "permission": "所有账号",
            },
            {
                "method": "POST",
                "path": "/api/ai/bins",
                "description": "新建料盒",
                "body": {"code": "料盒码，必填", "name": "名称", "note": "备注"},
                "permission": "所有账号",
            },
            {
                "method": "POST",
                "path": "/api/ai/suppliers",
                "description": "新增供应商",
                "body": {"name": "必填", "productTypes": "必填，逗号分隔", "link": "必填", "note": "选填"},
                "permission": "所有账号",
            },
            {
                "method": "POST",
                "path": "/api/ai/parts",
                "description": "新增元器件",
                "body": {"comment": "型号，必填", "footprint": "封装", "stock": "库存", "price": "单价", "category": "分类", "location": "库位", "supplier": "供应商", "note": "备注"},
                "permission": "仅管理员账号",
            },
            {
                "method": "PUT",
                "path": "/api/ai/parts/{id}",
                "description": "编辑元器件",
                "body": {"comment": "型号，必填", "footprint": "封装", "stock": "库存", "price": "单价", "category": "分类", "location": "库位", "supplier": "供应商", "note": "备注"},
                "permission": "仅管理员账号",
            },
        ],
        "forbidden": [
            "用户管理、审批、角色调整、禁用账号",
            "APK 上传 / 激活 / 删除 / 版本管理",
            "库存快照创建与回溯、覆盖式导入、清空库存",
            "归档 / 删除元器件、删除料盒",
            "编辑 / 归档供应商（仅支持新增）",
            "修改密码、换绑邮箱、管理他人授权码",
            "导出全量数据、打印标签等前端功能",
        ],
        "notes": [
            "所有写操作都会记录在出入库流水中，操作人为授权码所属账号。",
            "授权码等价于账号身份，请勿泄露；不再使用时请及时删除。",
            "除本清单列出的接口外，其余 /api/ 接口均不接受授权码，需要网页登录（JWT）。",
            "建议先调用 /api/ai/capabilities 获取最新清单，再按需调用读写接口。",
        ],
    }


@ai_bp.get("")
@ai_code_required
def ai_root():
    return _capabilities_payload()


@ai_bp.get("/capabilities")
@ai_code_required
def capabilities():
    return _capabilities_payload()


def _capabilities_payload():
    data = _manifest()
    data.update(
        {
            "ok": True,
            "owner": {
                "username": g.current_user.username,
                "displayName": g.current_user.display_name or g.current_user.username,
                "role": g.current_user.role,
            },
            "codeLabel": g.ai_code.label or "AI 授权码",
        }
    )
    return jsonify(data)


# ---------------- 只读接口 ----------------
@ai_bp.get("/stats")
@ai_code_required
def ai_stats():
    parts = Part.query.filter_by(archived=False).all()
    stock = sum(part.stock or 0 for part in parts)
    warn = sum(1 for part in parts if status_of(part) == "warn")
    bad = sum(1 for part in parts if status_of(part) == "bad")
    bins = len({(part.location or "").strip() for part in parts if (part.location or "").strip()})
    value = round(sum((part.stock or 0) * (part.unit_price or 0) for part in parts), 2)
    return jsonify(
        {
            "ok": True,
            "stats": {
                "types": len(parts),
                "stock": stock,
                "warn": warn,
                "bad": bad,
                "bins": bins,
                "value": value,
            },
        }
    )


@ai_bp.get("/parts")
@ai_code_required
def ai_parts():
    q = (request.args.get("q") or "").strip()
    category = (request.args.get("category") or "").strip()
    status = (request.args.get("status") or "").strip()
    query = Part.query.filter_by(archived=False)
    if q:
        like = f"%{q}%"
        query = query.filter(
            or_(
                Part.comment.ilike(like),
                Part.footprint.ilike(like),
                Part.category.ilike(like),
                Part.location.ilike(like),
                Part.supplier.ilike(like),
                Part.note.ilike(like),
            )
        )
    if category:
        query = query.filter_by(category=category)
    items = query.order_by(Part.comment).all()
    if status in {"good", "warn", "bad"}:
        items = [part for part in items if status_of(part) == status]
    items = items[:_read_limit()]
    return jsonify({"ok": True, "count": len(items), "items": [part_to_dict(part) for part in items]})


@ai_bp.get("/bins")
@ai_code_required
def ai_bins():
    items = bins_overview()
    return jsonify({"ok": True, "count": len(items), "items": items})


@ai_bp.get("/bins/<string:code>")
@ai_code_required
def ai_bin_detail(code: str):
    return jsonify({"ok": True, **_bin_payload(code)})


@ai_bp.get("/suppliers")
@ai_code_required
def ai_suppliers():
    q = (request.args.get("q") or "").strip()
    type_filter = (request.args.get("type") or "").strip()
    query = Supplier.query.filter_by(archived=False)
    if q:
        like = f"%{q}%"
        query = query.filter(
            Supplier.name.ilike(like)
            | Supplier.product_types.ilike(like)
            | Supplier.note.ilike(like)
            | Supplier.link.ilike(like)
        )
    items = query.order_by(Supplier.name).all()
    if type_filter:
        items = [item for item in items if type_filter in item.type_list()]
    return jsonify({"ok": True, "count": len(items), "items": [item.to_dict() for item in items]})


@ai_bp.get("/transactions")
@ai_code_required
def ai_transactions():
    query = Transaction.query
    part_key = (request.args.get("partKey") or "").strip()
    username = (request.args.get("username") or "").strip()
    if part_key:
        query = query.filter(Transaction.part_key == part_key)
    if username:
        query = query.filter(Transaction.username == username)
    items = query.order_by(Transaction.id.desc()).limit(_read_limit(200)).all()
    return jsonify({"ok": True, "count": len(items), "items": [transaction_to_dict(t) for t in items]})


# ---------------- 受限写接口 ----------------
@ai_bp.post("/parts")
@ai_code_required
def ai_create_part():
    if not _is_admin():
        return jsonify({"ok": False, "error": "该授权码所属账号无新增元器件权限"}), 403
    data = request.get_json(silent=True) or {}
    part, error = _part_payload(data, source="ai")
    if error:
        return jsonify({"ok": False, "error": error}), 400
    db.session.commit()
    return jsonify({"ok": True, "item": part_to_dict(part)})


@ai_bp.put("/parts/<int:part_id>")
@ai_code_required
def ai_update_part(part_id: int):
    if not _is_admin():
        return jsonify({"ok": False, "error": "该授权码所属账号无编辑元器件权限"}), 403
    part = db.session.get(Part, part_id)
    if part is None:
        return jsonify({"ok": False, "error": "元器件不存在"}), 404
    data = request.get_json(silent=True) or {}
    updated, error = _part_payload(data, existing=part, source="ai")
    if error:
        return jsonify({"ok": False, "error": error}), 400
    db.session.commit()
    return jsonify({"ok": True, "item": part_to_dict(updated)})


@ai_bp.post("/parts/<int:part_id>/adjust")
@ai_code_required
def ai_adjust_part(part_id: int):
    part = db.session.get(Part, part_id)
    if part is None:
        return jsonify({"ok": False, "error": "元器件不存在"}), 404
    if part.archived:
        return jsonify({"ok": False, "error": "已归档器件请先恢复"}), 400
    data = request.get_json(silent=True) or {}
    try:
        delta = int(data.get("delta"))
    except (TypeError, ValueError):
        return jsonify({"ok": False, "error": "变动数量必须是整数"}), 400
    if delta == 0:
        return jsonify({"ok": False, "error": "变动数量不能为 0"}), 400
    reason = (data.get("reason") or "AI 调整").strip()[:200]
    try:
        balance = apply_stock_change(
            part,
            delta,
            allow_negative=_is_admin() and bool(data.get("allowNegative")),
        )
    except ValueError as exc:
        return jsonify({"ok": False, "error": str(exc)}), 400
    log_transaction(
        part=part,
        delta=delta,
        balance=balance,
        reason=reason,
        source="ai",
        username=g.current_user.username,
    )
    db.session.commit()
    return jsonify({"ok": True, "item": part_to_dict(part), "balance": balance})


@ai_bp.post("/bins")
@ai_code_required
def ai_create_bin():
    data = request.get_json(silent=True) or {}
    code = (data.get("code") or "").strip()
    if not code:
        return jsonify({"ok": False, "error": "料盒码不能为空"}), 400
    if Bin.query.filter_by(code=code).first():
        return jsonify({"ok": False, "error": "料盒码已存在"}), 409
    bin_item = Bin(
        code=code,
        name=(data.get("name") or "").strip(),
        note=(data.get("note") or "").strip(),
    )
    db.session.add(bin_item)
    db.session.commit()
    return jsonify({"ok": True, "item": bin_item.to_dict()})


@ai_bp.post("/bins/assign")
@ai_code_required
def ai_assign_bin():
    data = request.get_json(silent=True) or {}
    code = (data.get("code") or "").strip()
    if not code:
        return jsonify({"ok": False, "error": "料盒码不能为空"}), 400
    part_ids = data.get("partIds") or data.get("part_ids") or []
    if not part_ids:
        return jsonify({"ok": False, "error": "请提供要放入的元器件 ID 列表"}), 400
    try:
        ids = [int(value) for value in part_ids]
    except (TypeError, ValueError):
        return jsonify({"ok": False, "error": "元器件 ID 不合法"}), 400
    bin_item = Bin.query.filter_by(code=code).first()
    if bin_item is None:
        bin_item = Bin(code=code, name=(data.get("name") or "").strip(), note="")
        db.session.add(bin_item)
        db.session.flush()
    parts = Part.query.filter(Part.id.in_(ids)).all()
    for part in parts:
        part.location = code
        part.archived = False
    db.session.commit()
    return jsonify(
        {
            "ok": True,
            "code": code,
            "count": len(parts),
            "missing": max(len(ids) - len(parts), 0),
            "bin": bin_item.to_dict(),
        }
    )


@ai_bp.post("/bins/remove")
@ai_code_required
def ai_remove_bin_parts():
    data = request.get_json(silent=True) or {}
    code = (data.get("code") or "").strip()
    if not code:
        return jsonify({"ok": False, "error": "料盒码不能为空"}), 400
    part_ids = data.get("partIds") or data.get("part_ids") or []
    if not part_ids:
        return jsonify({"ok": False, "error": "请提供要移出的元器件 ID 列表"}), 400
    try:
        ids = [int(value) for value in part_ids]
    except (TypeError, ValueError):
        return jsonify({"ok": False, "error": "元器件 ID 不合法"}), 400
    parts = Part.query.filter(Part.location == code, Part.id.in_(ids)).all()
    for part in parts:
        part.location = ""
    db.session.commit()
    return jsonify(
        {
            "ok": True,
            "code": code,
            "count": len(parts),
            "missing": max(len(ids) - len(parts), 0),
        }
    )


@ai_bp.post("/suppliers")
@ai_code_required
def ai_create_supplier():
    data = request.get_json(silent=True) or {}
    payload, error = _supplier_payload(data)
    if error:
        return jsonify({"ok": False, "error": error}), 400
    exists = Supplier.query.filter(
        func.lower(Supplier.name) == payload["name"].lower()
    ).first()
    if exists is not None:
        return jsonify({"ok": False, "error": "该供应商已存在"}), 409
    supplier = Supplier(
        name=payload["name"],
        product_types=payload["product_types"],
        link=payload["link"],
        note=payload["note"],
        created_by=g.current_user.username,
        updated_by=g.current_user.username,
    )
    db.session.add(supplier)
    db.session.commit()
    return jsonify({"ok": True, "item": supplier.to_dict()})
