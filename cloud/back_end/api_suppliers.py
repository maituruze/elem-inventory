"""供应商名录：查询（全员）、新增/编辑/归档/恢复（管理员）。"""

from __future__ import annotations

from urllib.parse import urlparse

from flask import Blueprint, g, jsonify, request
from sqlalchemy import func

from auth import jwt_required
from models import Supplier, db

suppliers_bp = Blueprint("suppliers", __name__, url_prefix="/api/suppliers")


def _normalize_types(raw: str) -> list[str]:
    text = (raw or "").replace("，", ",").replace("、", ",")
    seen: list[str] = []
    for item in text.split(","):
        value = item.strip()
        if value and value not in seen:
            seen.append(value)
    return seen


def _normalize_link(raw: str) -> tuple[str, str | None]:
    """补全协议并校验，只允许 http/https。"""
    link = (raw or "").strip()
    if not link:
        return "", "链接不能为空"
    if not link.lower().startswith(("http://", "https://")):
        link = f"https://{link}"
    parsed = urlparse(link)
    host = parsed.hostname or ""
    if (
        parsed.scheme not in {"http", "https"}
        or not parsed.netloc
        or not host
        or any(ch.isspace() for ch in link)
        or ("." not in host and host != "localhost")
    ):
        return "", "链接格式不正确，请填写如 https://www.szlcsc.com"
    return link, None


def _supplier_payload(data: dict) -> tuple[dict | None, str | None]:
    name = (data.get("name") or "").strip()
    if not name:
        return None, "供应商名称不能为空"
    types = _normalize_types(data.get("productTypes") or data.get("types") or "")
    if not types:
        return None, "主要商品类型不能为空"
    link, link_error = _normalize_link(data.get("link") or "")
    if link_error:
        return None, link_error
    return {
        "name": name,
        "product_types": ",".join(types),
        "link": link,
        "note": (data.get("note") or "").strip(),
    }, None


def _name_conflict(name: str, exclude_id: int = 0) -> bool:
    return (
        Supplier.query.filter(func.lower(Supplier.name) == name.lower(), Supplier.id != exclude_id).first()
        is not None
    )


@suppliers_bp.get("")
@jwt_required()
def list_suppliers():
    q = (request.args.get("q") or "").strip()
    type_filter = (request.args.get("type") or "").strip()
    include_archived = request.args.get("archived") == "1"

    query = Supplier.query
    if not include_archived:
        query = query.filter_by(archived=False)
    if q:
        like = f"%{q}%"
        query = query.filter(
            Supplier.name.ilike(like)
            | Supplier.product_types.ilike(like)
            | Supplier.note.ilike(like)
            | Supplier.link.ilike(like)
        )
    items = query.all()
    if type_filter:
        items = [item for item in items if type_filter in item.type_list()]
    items.sort(key=lambda item: (bool(item.archived), item.name.lower()))

    type_pool: set[str] = set()
    for item in Supplier.query.filter_by(archived=False).all():
        type_pool.update(item.type_list())
    return jsonify(
        {
            "ok": True,
            "items": [item.to_dict() for item in items],
            "types": sorted(type_pool),
            "count": len(items),
        }
    )


@suppliers_bp.post("")
@jwt_required()
def create_supplier():
    data = request.get_json(silent=True) or {}
    payload, error = _supplier_payload(data)
    if error:
        return jsonify({"ok": False, "error": error}), 400
    if _name_conflict(payload["name"]):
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


@suppliers_bp.put("/<int:supplier_id>")
@jwt_required(["admin"])
def update_supplier(supplier_id: int):
    supplier = db.session.get(Supplier, supplier_id)
    if supplier is None:
        return jsonify({"ok": False, "error": "供应商不存在"}), 404
    data = request.get_json(silent=True) or {}
    payload, error = _supplier_payload(data)
    if error:
        return jsonify({"ok": False, "error": error}), 400
    if _name_conflict(payload["name"], exclude_id=supplier.id):
        return jsonify({"ok": False, "error": "该供应商已存在"}), 409
    supplier.name = payload["name"]
    supplier.product_types = payload["product_types"]
    supplier.link = payload["link"]
    supplier.note = payload["note"]
    supplier.updated_by = g.current_user.username
    db.session.commit()
    return jsonify({"ok": True, "item": supplier.to_dict()})


@suppliers_bp.delete("/<int:supplier_id>")
@jwt_required(["admin"])
def archive_supplier(supplier_id: int):
    supplier = db.session.get(Supplier, supplier_id)
    if supplier is None:
        return jsonify({"ok": False, "error": "供应商不存在"}), 404
    supplier.archived = True
    supplier.updated_by = g.current_user.username
    db.session.commit()
    return jsonify({"ok": True, "item": supplier.to_dict()})


@suppliers_bp.post("/<int:supplier_id>/restore")
@jwt_required(["admin"])
def restore_supplier(supplier_id: int):
    supplier = db.session.get(Supplier, supplier_id)
    if supplier is None:
        return jsonify({"ok": False, "error": "供应商不存在"}), 404
    supplier.archived = False
    supplier.updated_by = g.current_user.username
    db.session.commit()
    return jsonify({"ok": True, "item": supplier.to_dict()})
