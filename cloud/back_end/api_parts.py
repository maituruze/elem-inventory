"""元器件、库存调整、统计、流水。"""

from __future__ import annotations

import datetime

from flask import Blueprint, g, jsonify, request
from sqlalchemy import or_

from auth import jwt_required
from models import Part, PartAlias, Transaction, db
from services import (
    apply_stock_change,
    bins_overview,
    build_part_key,
    log_transaction,
    part_to_dict,
    status_of,
    transaction_to_dict,
)

parts_bp = Blueprint("parts", __name__, url_prefix="/api")

SORT_OPTIONS = {"comment", "footprint", "stock_asc", "stock_desc", "updated"}


def _get_part(part_id: int) -> Part | None:
    return db.session.get(Part, part_id)


def _part_payload(
    data: dict, existing: Part | None = None, source: str = "manual"
) -> tuple[Part | None, str | None]:
    comment = (data.get("comment") or data.get("partNo") or "").strip()
    footprint = (data.get("footprint") or "").strip()
    if existing is None and not comment:
        return None, "型号不能为空"
    if existing is not None:
        comment = comment or existing.comment
        footprint = footprint or existing.footprint or ""

    part_key = build_part_key(comment, footprint)
    duplicate = Part.query.filter(Part.part_key == part_key, Part.id != (existing.id if existing else 0)).first()
    if duplicate:
        return None, "同型号+封装的器件已存在"

    def to_int(value, default: int = 0) -> int:
        try:
            return int(round(float(value))) if value not in (None, "") else default
        except (TypeError, ValueError):
            return default

    def to_float(value, default=None):
        try:
            return float(value) if value not in (None, "") else default
        except (TypeError, ValueError):
            return default

    old_key = existing.part_key if existing is not None and existing.id else ""
    if existing is None:
        existing = Part(part_key=part_key, stock=0, created_at=datetime.datetime.now())
        db.session.add(existing)

    existing.part_key = part_key
    if existing.id and old_key and old_key != part_key:
        PartAlias.query.filter_by(stock_key=old_key).update({"stock_key": part_key})
    existing.comment = comment
    existing.name = (data.get("name") or existing.name or "").strip()
    existing.footprint = footprint
    existing.designator = (data.get("designator") or "").strip()
    existing.safety_stock = max(to_int(data.get("safety"), existing.safety_stock or 0), 0)
    existing.unit_price = to_float(data.get("price"), existing.unit_price)
    existing.category = (data.get("category") or existing.category or "未分类").strip()
    existing.location = (data.get("location") or "").strip()
    existing.supplier = (data.get("supplier") or "").strip()
    existing.note = (data.get("note") or "").strip()

    new_stock = to_int(data.get("stock"), existing.stock or 0)
    new_stock = max(new_stock, 0)
    delta = new_stock - (existing.stock or 0)
    existing.stock = new_stock
    existing.updated_at = datetime.datetime.now()
    if delta:
        log_transaction(
            part=existing,
            delta=delta,
            balance=new_stock,
            reason="编辑库存" if existing.id else "新建库存",
            source=source,
            username=g.current_user.username,
        )
    return existing, None


@parts_bp.get("/parts")
@jwt_required()
def list_parts():
    q = (request.args.get("q") or "").strip()
    sort = (request.args.get("sort") or "comment").strip()
    status = (request.args.get("status") or "").strip()
    include_archived = request.args.get("archived") == "1"

    query = Part.query
    if not include_archived:
        query = query.filter_by(archived=False)
    if q:
        like = f"%{q}%"
        query = query.filter(
            or_(
                Part.comment.ilike(like),
                Part.footprint.ilike(like),
                Part.designator.ilike(like),
                Part.location.ilike(like),
                Part.category.ilike(like),
                Part.supplier.ilike(like),
                Part.note.ilike(like),
            )
        )
    items = query.all()
    if status in {"good", "warn", "bad"}:
        items = [p for p in items if status_of(p) == status]

    if sort == "footprint":
        items.sort(key=lambda p: ((p.footprint or "").lower(), (p.comment or "").lower()))
    elif sort == "stock_asc":
        items.sort(key=lambda p: (p.stock or 0, (p.comment or "").lower()))
    elif sort == "stock_desc":
        items.sort(key=lambda p: (-(p.stock or 0), (p.comment or "").lower()))
    elif sort == "updated":
        items.sort(key=lambda p: p.updated_at or datetime.datetime.min, reverse=True)
    else:
        items.sort(key=lambda p: ((p.comment or "").lower(), (p.footprint or "").lower()))

    return jsonify({"ok": True, "items": [part_to_dict(p) for p in items], "total": len(items)})


@parts_bp.get("/parts/<int:part_id>")
@jwt_required()
def get_part(part_id: int):
    part = _get_part(part_id)
    if part is None:
        return jsonify({"ok": False, "error": "元器件不存在"}), 404
    return jsonify({"ok": True, "item": part_to_dict(part)})


@parts_bp.get("/parts/suggest")
@jwt_required()
def suggest_parts():
    q = (request.args.get("q") or "").strip()
    field = (request.args.get("field") or "").strip()
    limit = max(1, min(int(request.args.get("limit", 12) or 12), 50))
    if not q:
        return jsonify({"ok": True, "items": []})
    like = f"%{q}%"
    if field == "location":
        condition = Part.location.ilike(like)
    elif field == "comment":
        condition = or_(Part.comment.ilike(like), Part.footprint.ilike(like))
    else:
        condition = or_(
            Part.comment.ilike(like),
            Part.footprint.ilike(like),
            Part.designator.ilike(like),
            Part.location.ilike(like),
        )
    items = (
        Part.query.filter_by(archived=False)
        .filter(condition)
        .limit(limit)
        .all()
    )
    return jsonify({"ok": True, "items": [part_to_dict(p) for p in items]})


@parts_bp.post("/parts")
@jwt_required(["admin"])
def create_part():
    data = request.get_json(silent=True) or {}
    part, error = _part_payload(data)
    if error:
        return jsonify({"ok": False, "error": error}), 400
    db.session.commit()
    return jsonify({"ok": True, "item": part_to_dict(part)})


@parts_bp.put("/parts/<int:part_id>")
@jwt_required(["admin"])
def update_part(part_id: int):
    part = _get_part(part_id)
    if part is None:
        return jsonify({"ok": False, "error": "元器件不存在"}), 404
    data = request.get_json(silent=True) or {}
    part, error = _part_payload(data, existing=part)
    if error:
        db.session.rollback()
        return jsonify({"ok": False, "error": error}), 400
    db.session.commit()
    return jsonify({"ok": True, "item": part_to_dict(part)})


@parts_bp.delete("/parts/<int:part_id>")
@jwt_required(["admin"])
def archive_part(part_id: int):
    part = _get_part(part_id)
    if part is None:
        return jsonify({"ok": False, "error": "元器件不存在"}), 404
    if (part.stock or 0) != 0:
        return jsonify({"ok": False, "error": "请先将库存调整为 0 再归档"}), 400
    part.archived = True
    part.updated_at = datetime.datetime.now()
    db.session.commit()
    return jsonify({"ok": True, "message": "已归档，历史流水保留"})


@parts_bp.post("/parts/<int:part_id>/restore")
@jwt_required(["admin"])
def restore_part(part_id: int):
    part = _get_part(part_id)
    if part is None:
        return jsonify({"ok": False, "error": "元器件不存在"}), 404
    part.archived = False
    part.updated_at = datetime.datetime.now()
    db.session.commit()
    return jsonify({"ok": True, "item": part_to_dict(part)})


@parts_bp.post("/parts/<int:part_id>/adjust")
@jwt_required()
def adjust_part(part_id: int):
    part = _get_part(part_id)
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
    reason = (data.get("reason") or "手动调整").strip()
    try:
        balance = apply_stock_change(
            part, delta, allow_negative=g.current_user.role == "admin" and bool(data.get("allowNegative"))
        )
    except ValueError as exc:
        return jsonify({"ok": False, "error": str(exc)}), 400
    log_transaction(
        part=part,
        delta=delta,
        balance=balance,
        reason=reason,
        source="manual",
        username=g.current_user.username,
    )
    db.session.commit()
    return jsonify({"ok": True, "item": part_to_dict(part), "balance": balance})


@parts_bp.get("/transactions")
@jwt_required()
def list_transactions():
    limit = max(1, min(int(request.args.get("limit", 300) or 300), 1000))
    query = Transaction.query
    part_key = (request.args.get("partKey") or "").strip()
    username = (request.args.get("username") or "").strip()
    if part_key:
        query = query.filter(Transaction.part_key == part_key)
    if username:
        query = query.filter(Transaction.username == username)
    items = query.order_by(Transaction.id.desc()).limit(limit).all()
    return jsonify({"ok": True, "items": [transaction_to_dict(t) for t in items]})


@parts_bp.get("/transactions/users")
@jwt_required()
def transaction_users():
    rows = (
        db.session.query(Transaction.username)
        .filter(Transaction.username.isnot(None), Transaction.username != "")
        .distinct()
        .order_by(Transaction.username)
        .all()
    )
    return jsonify({"ok": True, "items": [row[0] for row in rows]})


@parts_bp.get("/stats")
@jwt_required()
def stats():
    parts = Part.query.filter_by(archived=False).all()
    categories: dict[str, int] = {}
    for part in parts:
        key = part.category or "未分类"
        categories[key] = categories.get(key, 0) + (part.stock or 0)
    alerts = sorted(
        [p for p in parts if status_of(p) != "good"],
        key=lambda p: (status_of(p) != "bad", -(p.stock or 0)),
    )[:10]
    recent = Transaction.query.order_by(Transaction.id.desc()).limit(8).all()
    return jsonify(
        {
            "ok": True,
            "stats": {
                "types": len(parts),
                "stock": sum(p.stock or 0 for p in parts),
                "warn": sum(1 for p in parts if status_of(p) == "warn"),
                "bad": sum(1 for p in parts if status_of(p) == "bad"),
                "value": round(sum((p.stock or 0) * (p.unit_price or 0) for p in parts), 2),
                "bins": len({(p.location or "").strip() for p in parts if (p.location or "").strip()}),
            },
            "categories": [{"name": k, "stock": v} for k, v in sorted(categories.items(), key=lambda x: -x[1])],
            "alerts": [part_to_dict(p) for p in alerts],
            "recent": [transaction_to_dict(t) for t in recent],
            "bins": bins_overview(),
        }
    )
