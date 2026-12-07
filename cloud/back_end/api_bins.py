"""料盒与二维码。"""

from __future__ import annotations

import csv
import io

from flask import Blueprint, Response, g, jsonify, request

from auth import jwt_required
from models import Bin, Part, db
from services import bins_overview, part_to_dict, qr_png, status_of

bins_bp = Blueprint("bins", __name__, url_prefix="/api/bins")


@bins_bp.get("")
@jwt_required()
def list_bins():
    return jsonify({"ok": True, "items": bins_overview()})


@bins_bp.post("")
@jwt_required()
def create_bin():
    data = request.get_json(silent=True) or {}
    code = (data.get("code") or "").strip()
    if not code:
        return jsonify({"ok": False, "error": "料盒码不能为空"}), 400
    if Bin.query.filter_by(code=code).first():
        return jsonify({"ok": False, "error": "料盒码已存在"}), 409
    bin_item = Bin(code=code, name=(data.get("name") or "").strip(), note=(data.get("note") or "").strip())
    db.session.add(bin_item)
    db.session.commit()
    return jsonify({"ok": True, "item": bin_item.to_dict()})


@bins_bp.put("/<int:bin_id>")
@jwt_required(["admin"])
def update_bin(bin_id: int):
    bin_item = db.session.get(Bin, bin_id)
    if bin_item is None:
        return jsonify({"ok": False, "error": "料盒不存在"}), 404
    data = request.get_json(silent=True) or {}
    code = (data.get("code") or bin_item.code).strip()
    if code != bin_item.code and Bin.query.filter_by(code=code).first():
        return jsonify({"ok": False, "error": "料盒码已存在"}), 409
    bin_item.code = code
    bin_item.name = (data.get("name") or bin_item.name or "").strip()
    bin_item.note = (data.get("note") or bin_item.note or "").strip()
    db.session.commit()
    return jsonify({"ok": True, "item": bin_item.to_dict()})


@bins_bp.delete("/<int:bin_id>")
@jwt_required(["admin"])
def delete_bin(bin_id: int):
    bin_item = db.session.get(Bin, bin_id)
    if bin_item is None:
        return jsonify({"ok": False, "error": "料盒不存在"}), 404
    if Part.query.filter_by(location=bin_item.code, archived=False).count() > 0:
        return jsonify({"ok": False, "error": "料盒内仍有元器件，请先移出"}), 400
    db.session.delete(bin_item)
    db.session.commit()
    return jsonify({"ok": True})


@bins_bp.post("/import")
@jwt_required()
def import_bins():
    """CSV 批量导入料盒（列：料盒码/名称/备注，也兼容 库位/Location）。"""
    file = request.files.get("file")
    if not file or not file.filename:
        return jsonify({"ok": False, "error": "请上传 CSV 文件"}), 400
    if not file.filename.lower().endswith(".csv"):
        return jsonify({"ok": False, "error": "仅支持 .csv 文件"}), 400
    raw = file.stream.read()
    text = None
    for encoding in ("utf-8-sig", "gbk", "utf-8"):
        try:
            text = raw.decode(encoding)
            break
        except UnicodeDecodeError:
            continue
    if text is None:
        return jsonify({"ok": False, "error": "无法识别文件编码，请使用 UTF-8"}), 400

    def pick(row: dict, *names: str) -> str:
        for name in names:
            if name in row and row[name] not in (None, ""):
                return str(row[name]).strip()
        return ""

    created = 0
    updated = 0
    skipped = 0
    for row in csv.DictReader(io.StringIO(text)):
        code = pick(row, "料盒码", "料盒编码", "编码", "库位", "Code", "code", "Location")
        if not code:
            skipped += 1
            continue
        name = pick(row, "名称", "料盒名称", "Name", "name")
        note = pick(row, "备注", "说明", "Note", "note")
        item = Bin.query.filter_by(code=code).first()
        if item is None:
            item = Bin(code=code, name=name, note=note)
            db.session.add(item)
            created += 1
        else:
            if name:
                item.name = name
            if note:
                item.note = note
            updated += 1
    db.session.commit()
    return jsonify(
        {
            "ok": True,
            "created": created,
            "updated": updated,
            "skipped": skipped,
            "count": created + updated,
        }
    )


@bins_bp.post("/assign")
@jwt_required()
def assign_bin():
    """把多个元器件批量放入同一个料盒（料盒不存在时自动创建）。"""
    data = request.get_json(silent=True) or {}
    code = (data.get("code") or "").strip()
    if not code:
        return jsonify({"ok": False, "error": "料盒码不能为空"}), 400
    part_ids = data.get("partIds") or data.get("part_ids") or []
    part_keys = data.get("partKeys") or data.get("part_keys") or []
    if not part_ids and not part_keys:
        return jsonify({"ok": False, "error": "请选择要放入料盒的元器件"}), 400

    bin_item = Bin.query.filter_by(code=code).first()
    if bin_item is None:
        bin_item = Bin(
            code=code,
            name=(data.get("name") or "").strip(),
            note=(data.get("note") or "").strip(),
        )
        db.session.add(bin_item)
        db.session.flush()

    query = Part.query
    if part_ids:
        try:
            ids = [int(v) for v in part_ids]
        except (TypeError, ValueError):
            return jsonify({"ok": False, "error": "元器件 ID 不合法"}), 400
        parts = query.filter(Part.id.in_(ids)).all()
    else:
        parts = query.filter(Part.part_key.in_([str(k) for k in part_keys])).all()

    for part in parts:
        part.location = code
        part.archived = False
    db.session.commit()
    return jsonify(
        {
            "ok": True,
            "code": code,
            "count": len(parts),
            "bin": bin_item.to_dict(),
            "missing": max(len(part_ids or part_keys) - len(parts), 0),
        }
    )


@bins_bp.post("/remove")
@jwt_required()
def remove_bin_parts():
    """把选中的元器件从料盒移出（清空库位）。"""
    data = request.get_json(silent=True) or {}
    code = (data.get("code") or "").strip()
    if not code:
        return jsonify({"ok": False, "error": "料盒码不能为空"}), 400
    part_ids = data.get("partIds") or data.get("part_ids") or []
    part_keys = data.get("partKeys") or data.get("part_keys") or []
    if not part_ids and not part_keys:
        return jsonify({"ok": False, "error": "请选择要移出的元器件"}), 400

    query = Part.query.filter(Part.location == code)
    if part_ids:
        try:
            ids = [int(v) for v in part_ids]
        except (TypeError, ValueError):
            return jsonify({"ok": False, "error": "元器件 ID 不合法"}), 400
        parts = query.filter(Part.id.in_(ids)).all()
    else:
        parts = query.filter(Part.part_key.in_([str(k) for k in part_keys])).all()

    for part in parts:
        part.location = ""
    db.session.commit()
    return jsonify(
        {
            "ok": True,
            "code": code,
            "count": len(parts),
            "missing": max(len(part_ids or part_keys) - len(parts), 0),
        }
    )


def _bin_payload(code: str) -> dict:
    code = (code or "").strip()
    bin_item = Bin.query.filter_by(code=code).first()
    parts = (
        Part.query.filter_by(location=code, archived=False)
        .order_by(Part.comment)
        .all()
    )
    stock = sum(p.stock or 0 for p in parts)
    warn = sum(1 for p in parts if status_of(p) != "good")
    health = "blank" if not parts else ("bad" if any(status_of(p) == "bad" for p in parts) else "warn" if warn else "good")
    return {
        "bin": {
            "id": bin_item.id if bin_item else None,
            "code": code,
            "name": (bin_item.name if bin_item else "") or f"料盒 {code}",
            "note": (bin_item.note if bin_item else "") or "",
        },
        "parts": [part_to_dict(p) for p in parts],
        "summary": {"count": len(parts), "stock": stock, "warn": warn, "health": health},
    }


@bins_bp.get("/<string:code>")
@jwt_required()
def bin_detail(code: str):
    if not code.strip():
        return jsonify({"ok": False, "error": "料盒码不能为空"}), 400
    return jsonify({"ok": True, **_bin_payload(code)})


@bins_bp.get("/<string:code>/qr.png")
def bin_qr(code: str):
    """料盒二维码（公开图片，便于网页 <img> 与打印）。内容即料盒码。"""
    png = qr_png(code.strip())
    return Response(
        png,
        mimetype="image/png",
        headers={"Cache-Control": "no-store", "Content-Disposition": f"inline; filename=bin-{code}.png"},
    )
