"""BOM / 商家采购表导入、管理、库存对比与扣库。"""

from __future__ import annotations

import csv
import hashlib
import io
from datetime import datetime
from urllib.parse import quote

from flask import Blueprint, Response, g, jsonify, request

from auth import jwt_required
from bom_parser import parse_merchant_bom, parse_pcb_bom, split_test_points
from models import MaterialBatch, MaterialItem, Part, PartAlias, Transaction, db
from reconcile import compare_bom_vs_stock, reconcile_parts, summarize_reconcile
from services import (
    build_part_key,
    latest_material_batch,
    log_transaction,
    material_batch_to_dict,
    material_items,
    save_material_batch,
    stock_map,
)

bom_bp = Blueprint("bom", __name__, url_prefix="/api")

STATUS_LABELS = {
    "ok": "充足",
    "missing_purchase": "采购缺失",
    "short": "采购不足",
    "stock_short": "库存不足",
    "extra_purchase": "额外采购",
    "need_buy": "需采购",
    "enough": "库存够用",
    "unknown": "未知",
}


def _is_admin() -> bool:
    return (g.current_user.role or "user") == "admin"


def _file_hash(raw: bytes) -> str:
    return hashlib.sha256(raw).hexdigest()


def _read_excel_file(field_name: str = "file"):
    file = request.files.get(field_name)
    if not file or not file.filename:
        raise ValueError("请上传 Excel 文件 (.xlsx / .xlsm)")
    if not file.filename.lower().endswith((".xlsx", ".xlsm")):
        raise ValueError("仅支持 .xlsx / .xlsm 文件")
    raw = file.stream.read()
    if not raw:
        raise ValueError("文件内容为空")
    return file.filename, raw


def _duplicate_batch(kind: str, file_hash: str, username: str):
    return (
        MaterialBatch.query.filter_by(kind=kind, file_hash=file_hash, username=username)
        .order_by(MaterialBatch.id.desc())
        .first()
    )


def _visible_batches(kind: str | None = None) -> list[MaterialBatch]:
    """普通用户只看自己的批次；管理员可看全部。实现「每个用户数据互不干扰」。"""
    query = MaterialBatch.query
    if kind:
        query = query.filter_by(kind=kind)
    if not _is_admin():
        query = query.filter_by(username=g.current_user.username)
    return query.order_by(MaterialBatch.id.desc()).all()


def _get_batch(batch_id, kind: str | None = None) -> MaterialBatch | None:
    try:
        batch_id = int(batch_id)
    except (TypeError, ValueError):
        return None
    batch = db.session.get(MaterialBatch, batch_id)
    if batch is None:
        return None
    if kind and batch.kind != kind:
        return None
    if not _is_admin() and batch.username != g.current_user.username:
        return None
    return batch


def _resolve_batch(batch_id, kind: str) -> MaterialBatch | None:
    """优先使用指定批次，否则取当前用户最近一次导入。"""
    if batch_id:
        return _get_batch(batch_id, kind)
    return latest_material_batch(kind, username=None if _is_admin() else g.current_user.username)


def _status_rows(rows: list[dict]) -> list[dict]:
    for row in rows:
        row["status_label"] = STATUS_LABELS.get(row.get("status"), row.get("status", ""))
    return rows


def _alias_map() -> dict[str, dict]:
    parts = {part.part_key: part for part in Part.query.filter_by(archived=False).all()}
    result: dict[str, dict] = {}
    for alias in PartAlias.query.all():
        target = parts.get(alias.stock_key)
        if target is None:
            continue
        result[alias.bom_key] = {
            "bom_key": alias.bom_key,
            "bom_comment": alias.bom_comment or "",
            "bom_footprint": alias.bom_footprint or "",
            "stock_key": target.part_key,
            "stock_comment": target.comment or "",
            "stock_footprint": target.footprint or "",
            "stock_stock": target.stock or 0,
        }
    return result


def _stock_context() -> tuple[dict[str, int], dict[str, int], dict[str, dict]]:
    exact = stock_map()
    aliases = _alias_map()
    effective = dict(exact)
    for bom_key, alias in aliases.items():
        effective[bom_key] = int(alias.get("stock_stock") or 0)
    return exact, effective, aliases


def _mark_pairs(rows: list[dict], exact: dict[str, int], aliases: dict[str, dict]) -> None:
    for row in rows:
        key = row.get("key") or ""
        row["raw_stock"] = exact.get(key, int(row.get("stock") or 0))
        alias = aliases.get(key)
        if alias:
            row["paired"] = True
            row["paired_key"] = alias.get("stock_key", "")
            row["paired_comment"] = alias.get("stock_comment", "")
            row["paired_footprint"] = alias.get("stock_footprint", "")
            row["stock"] = int(alias.get("stock_stock") or 0)
        else:
            row["paired"] = False


def _save_alias_pairs(pairs) -> int:
    """批量保存配对关系，返回成功数量。"""
    saved = 0
    for pair in pairs or []:
        if not isinstance(pair, dict):
            continue
        stock_key = (pair.get("stock_key") or "").strip()
        bom_key = (pair.get("bom_key") or pair.get("key") or "").strip()
        if not bom_key or not stock_key:
            continue
        target = Part.query.filter_by(part_key=stock_key).first()
        if target is None:
            continue
        bom_comment = (pair.get("bom_comment") or pair.get("comment") or "").strip()
        bom_footprint = (pair.get("bom_footprint") or pair.get("footprint") or "").strip()
        alias = PartAlias.query.filter_by(bom_key=bom_key).first()
        if alias is None:
            alias = PartAlias(bom_key=bom_key, created_at=datetime.now())
            db.session.add(alias)
        alias.bom_comment = bom_comment
        alias.bom_footprint = bom_footprint
        alias.stock_key = stock_key
        alias.updated_at = datetime.now()
        saved += 1
    if saved:
        db.session.flush()
    return saved


# ---------------- 配对关系 ----------------

@bom_bp.get("/aliases")
@jwt_required()
def list_aliases():
    return jsonify({"ok": True, "items": list(_alias_map().values())})


@bom_bp.post("/aliases")
@jwt_required()
def save_alias():
    data = request.get_json(silent=True) or {}
    stock_key = (data.get("stock_key") or "").strip()
    if not stock_key:
        return jsonify({"ok": False, "error": "请选择要配对的库存器件"}), 400
    target = Part.query.filter_by(part_key=stock_key).first()
    if target is None:
        return jsonify({"ok": False, "error": "目标库存器件不存在"}), 404
    bom_comment = (data.get("bom_comment") or "").strip()
    bom_footprint = (data.get("bom_footprint") or "").strip()
    bom_key = (data.get("bom_key") or "").strip() or build_part_key(bom_comment, bom_footprint)
    if not bom_key:
        return jsonify({"ok": False, "error": "BOM 型号不能为空"}), 400
    _save_alias_pairs(
        [
            {
                "bom_key": bom_key,
                "bom_comment": bom_comment,
                "bom_footprint": bom_footprint,
                "stock_key": stock_key,
            }
        ]
    )
    db.session.commit()
    return jsonify({"ok": True, "item": _alias_map().get(bom_key)})


@bom_bp.delete("/aliases/<path:bom_key>")
@jwt_required()
def delete_alias(bom_key: str):
    alias = PartAlias.query.filter_by(bom_key=bom_key).first()
    if alias is not None:
        db.session.delete(alias)
        db.session.commit()
    return jsonify({"ok": True, "deleted": alias is not None})


# ---------------- 导入 ----------------

@bom_bp.post("/bom/inspect")
@jwt_required()
def inspect_bom():
    try:
        _, raw = _read_excel_file()
        parts = parse_pcb_bom(io.BytesIO(raw))
    except Exception as exc:  # noqa: BLE001
        return jsonify({"ok": False, "error": f"解析 BOM 失败：{exc}"}), 400
    kept, points = split_test_points(parts)
    return jsonify(
        {
            "ok": True,
            "total": len(parts),
            "normal_count": len(kept),
            "test_point_count": len(points),
            "test_points": points[:50],
        }
    )


def _upload_material(kind: str):
    filename, raw = _read_excel_file()
    project_name = (request.form.get("project_name") or "").strip()
    if not project_name:
        return jsonify({"ok": False, "error": "请填写项目名称"}), 400
    if kind == "bom":
        parts = parse_pcb_bom(io.BytesIO(raw))
    else:
        parts = parse_merchant_bom(io.BytesIO(raw))

    username = g.current_user.username
    file_hash = _file_hash(raw)
    force = (request.form.get("force") or "0") == "1"
    existing = _duplicate_batch(kind, file_hash, username)
    if existing and not force:
        return (
            jsonify(
                {
                    "ok": False,
                    "error": "该文件已导入过，可勾选“强制重新导入”或直接选择历史文件",
                    "duplicate": material_batch_to_dict(existing),
                }
            ),
            409,
        )

    test_points: list[str] = []
    if kind == "bom" and (request.form.get("exclude_test_points") or "0") == "1":
        parts, test_points = split_test_points(parts)

    batch = save_material_batch(
        kind=kind,
        filename=filename,
        project_name=project_name,
        parts=parts,
        file_hash=file_hash,
        username=username,
    )
    return jsonify(
        {
            "ok": True,
            "batch": material_batch_to_dict(batch),
            "count": len(parts),
            "test_points_excluded": len(test_points),
        }
    )


@bom_bp.post("/bom/upload")
@jwt_required()
def upload_bom():
    try:
        return _upload_material("bom")
    except Exception as exc:  # noqa: BLE001
        return jsonify({"ok": False, "error": f"解析 BOM 失败：{exc}"}), 400


@bom_bp.post("/purchase/upload")
@jwt_required()
def upload_purchase():
    """仅保存采购表，不直接增加库存；需确认配对后调用 /purchase/apply。"""
    try:
        return _upload_material("purchase")
    except Exception as exc:  # noqa: BLE001
        return jsonify({"ok": False, "error": f"解析采购表失败：{exc}"}), 400


# ---------------- 批次管理 ----------------

@bom_bp.get("/bom/batches")
@jwt_required()
def list_batches():
    kind = (request.args.get("kind") or "").strip() or None
    if kind not in (None, "bom", "purchase"):
        kind = None
    batches = _visible_batches(kind)[:60]
    return jsonify(
        {
            "ok": True,
            "items": [material_batch_to_dict(b) for b in batches],
            "isolated": not _is_admin(),
        }
    )


@bom_bp.delete("/bom/batches/<int:batch_id>")
@jwt_required()
def delete_batch(batch_id: int):
    batch = _get_batch(batch_id)
    if batch is None:
        return jsonify({"ok": False, "error": "批次不存在或无权操作"}), 404
    MaterialItem.query.filter_by(batch_id=batch.id).delete()
    db.session.delete(batch)
    db.session.commit()
    return jsonify({"ok": True, "deleted": batch_id})


# ---------------- 对比 ----------------

@bom_bp.post("/compare/bom-stock")
@jwt_required()
def compare_bom_stock():
    boards = max(int(request.form.get("boards", request.args.get("boards", 1)) or 1), 1)
    file = request.files.get("file")
    test_points = []
    if file and file.filename:
        try:
            raw = file.stream.read()
            parts = parse_pcb_bom(io.BytesIO(raw))
        except Exception as exc:  # noqa: BLE001
            return jsonify({"ok": False, "error": f"解析 BOM 失败：{exc}"}), 400
        if (request.form.get("exclude_test_points") or "0") == "1":
            parts, test_points = split_test_points(parts)
        source = file.filename
        batch = None
    else:
        batch = _resolve_batch(request.form.get("bom_batch_id") or request.args.get("bom_batch_id"), "bom")
        if batch is None:
            return jsonify({"ok": False, "error": "请先上传 PCB BOM，或选择一个历史 BOM"}), 400
        parts = material_items(batch.id)
        source = batch.filename or "已导入 BOM"

    exact, effective, aliases = _stock_context()
    rows = compare_bom_vs_stock(parts, stock_map=effective, boards=boards)
    _mark_pairs(rows, exact, aliases)
    _status_rows(rows)
    summary = summarize_reconcile(rows)
    summary["need_buy_qty"] = sum(row.get("buy_need", 0) for row in rows)
    summary["test_points"] = len(test_points)
    return jsonify(
        {
            "ok": True,
            "mode": "bom_stock",
            "boards": boards,
            "source": source,
            "latest_bom": material_batch_to_dict(batch) if batch else None,
            "summary": summary,
            "items": rows,
        }
    )


@bom_bp.get("/compare/bom-purchase")
@jwt_required()
def compare_bom_purchase():
    boards = max(int(request.args.get("boards", 1) or 1), 1)
    bom_batch = _resolve_batch(request.args.get("bom_batch_id"), "bom")
    purchase_batch = _resolve_batch(request.args.get("purchase_batch_id"), "purchase")
    if bom_batch is None and purchase_batch is None:
        return jsonify({"ok": False, "error": "请先导入 PCB BOM 与/或商家采购表"}), 400
    bom_items = material_items(bom_batch.id) if bom_batch else []
    purchase_items = material_items(purchase_batch.id) if purchase_batch else []
    exact, effective, aliases = _stock_context()
    rows = reconcile_parts(bom_items, purchase_items, stock_map=effective, boards=boards)
    _mark_pairs(rows, exact, aliases)
    _status_rows(rows)
    for row in rows:
        row["remaining"] = row.get("stock", 0)
    return jsonify(
        {
            "ok": True,
            "mode": "bom_purchase",
            "boards": boards,
            "latest_bom": material_batch_to_dict(bom_batch) if bom_batch else None,
            "latest_purchase": material_batch_to_dict(purchase_batch) if purchase_batch else None,
            "summary": summarize_reconcile(rows),
            "items": rows,
        }
    )


@bom_bp.get("/export/purchase.csv")
@jwt_required()
def export_purchase_csv():
    boards = max(int(request.args.get("boards", 1) or 1), 1)
    batch = _resolve_batch(request.args.get("bom_batch_id"), "bom")
    if batch is None:
        return jsonify({"ok": False, "error": "请先导入 BOM"}), 400
    rows = compare_bom_vs_stock(
        material_items(batch.id), stock_map=_stock_context()[1], boards=boards
    )
    need_rows = [row for row in rows if row.get("buy_need", 0) > 0]
    buf = io.StringIO()
    writer = csv.writer(buf)
    writer.writerow(
        ["型号", "封装", "需采购数量", "单板用量", "需求合计", "库存剩余", "位号"]
    )
    for row in need_rows:
        writer.writerow(
            [
                row.get("comment", ""),
                row.get("footprint", ""),
                row.get("buy_need", 0),
                row.get("need_per_board", 0),
                row.get("need_total", 0),
                row.get("stock", 0),
                row.get("designator", ""),
            ]
        )
    filename = "需采购器件清单.csv"
    return Response(
        buf.getvalue().encode("utf-8-sig"),
        mimetype="text/csv; charset=utf-8",
        headers={
            "Content-Disposition": (
                f"attachment; filename=purchase.csv; filename*=UTF-8''{quote(filename)}"
            )
        },
    )


# ---------------- 采购表：预览 / 确认入库 ----------------

def _purchase_rows(batch: MaterialBatch) -> list[dict]:
    aliases = _alias_map()
    parts = {p.part_key: p for p in Part.query.filter_by(archived=False).all()}
    rows = []
    for item in material_items(batch.id):
        key = item["key"]
        qty = int(item.get("purchase_qty") or 0)
        alias = aliases.get(key)
        target_key = alias.get("stock_key") if alias else (key if key in parts else "")
        target = parts.get(target_key) if target_key else None
        rows.append(
            {
                "key": key,
                "comment": item.get("comment", ""),
                "footprint": item.get("footprint", ""),
                "qty": qty,
                "unit_price": item.get("unit_price"),
                "total_price": item.get("total_price"),
                "designator": item.get("designator", ""),
                "paired": bool(alias),
                "matched": target is not None,
                "stock_key": target.part_key if target else target_key,
                "stock_comment": target.comment if target else "",
                "stock_footprint": target.footprint if target else "",
                "stock_stock": target.stock if target else 0,
            }
        )
    rows.sort(key=lambda r: (r["matched"], -r["qty"]))
    return rows


@bom_bp.get("/purchase/preview")
@jwt_required()
def purchase_preview():
    batch = _resolve_batch(request.args.get("purchase_batch_id"), "purchase")
    if batch is None:
        return jsonify({"ok": False, "error": "请先导入采购表"}), 400
    rows = _purchase_rows(batch)
    applied = (
        Transaction.query.filter_by(source="purchase_apply", batch_label=f"采购入库#{batch.id}").first()
        is not None
    )
    return jsonify(
        {
            "ok": True,
            "batch": material_batch_to_dict(batch),
            "applied": applied,
            "summary": {
                "total": len(rows),
                "matched": sum(1 for r in rows if r["matched"]),
                "unmatched": sum(1 for r in rows if not r["matched"]),
                "qty": sum(r["qty"] for r in rows),
            },
            "items": rows,
        }
    )


@bom_bp.post("/purchase/apply")
@jwt_required()
def purchase_apply():
    """确认配对后把采购数量计入库存（可勾选未配对项自动新建）。"""
    data = request.get_json(silent=True) or {}
    batch = _get_batch(data.get("purchase_batch_id") or data.get("batch_id"), "purchase")
    if batch is None:
        return jsonify({"ok": False, "error": "采购批次不存在或无权操作"}), 404

    _save_alias_pairs(data.get("pairs") or [])
    create_missing = bool(data.get("create_missing"))
    username = g.current_user.username
    batch_label = f"采购入库#{batch.id}"

    if Transaction.query.filter_by(source="purchase_apply", batch_label=batch_label).first():
        return jsonify({"ok": False, "error": "该采购表已确认入库，请勿重复操作"}), 409

    aliases = _alias_map()
    added_qty = 0
    created = 0
    updated = 0
    skipped: list[dict] = []
    for item in material_items(batch.id):
        key = item["key"]
        qty = int(item.get("purchase_qty") or 0)
        if qty <= 0:
            continue
        alias = aliases.get(key)
        target_key = alias.get("stock_key") if alias else key
        part = Part.query.filter_by(part_key=target_key).first()
        if part is None:
            if not create_missing:
                skipped.append({"comment": item.get("comment", ""), "footprint": item.get("footprint", ""), "qty": qty})
                continue
            comment = (item.get("comment") or "").strip()
            footprint = (item.get("footprint") or "").strip()
            part = Part(
                part_key=build_part_key(comment, footprint),
                comment=comment,
                footprint=footprint,
                designator=(item.get("designator") or "").strip(),
                stock=0,
                safety_stock=0,
                archived=False,
                created_at=datetime.now(),
            )
            db.session.add(part)
            db.session.flush()
            created += 1
        if item.get("unit_price") is not None:
            part.unit_price = item.get("unit_price")
        part.stock = (part.stock or 0) + qty
        part.archived = False
        part.updated_at = datetime.now()
        log_transaction(
            part=part,
            delta=qty,
            balance=part.stock,
            reason="采购表确认入库",
            source="purchase_apply",
            username=username,
            batch_label=batch_label,
        )
        added_qty += qty
        updated += 1

    db.session.commit()
    return jsonify(
        {
            "ok": True,
            "count": updated,
            "created": created,
            "stock_added": added_qty,
            "skipped": skipped,
        }
    )


# ---------------- 扣库 ----------------

def _deduct_rows(batch: MaterialBatch, boards: int) -> list[dict]:
    _, effective, aliases = _stock_context()
    exact = stock_map()
    rows = []
    for item in material_items(batch.id):
        qty = int(item.get("bom_qty") or 0)
        need = qty * max(boards, 1)
        if need <= 0:
            continue
        key = item["key"]
        alias = aliases.get(key)
        target_key = alias.get("stock_key") if alias else key
        stock = int(effective.get(key, exact.get(target_key, 0)))
        rows.append(
            {
                "key": key,
                "stock_key": target_key,
                "comment": item.get("comment", ""),
                "footprint": item.get("footprint", ""),
                "designator": item.get("designator", ""),
                "need_per_board": qty,
                "boards": boards,
                "need_total": need,
                "stock": stock,
                "deduct": min(stock, need),
                "shortage": max(0, need - stock),
                "paired": bool(alias),
            }
        )
    rows.sort(key=lambda r: (-r["shortage"], r["comment"]))
    return rows


def _load_deduct_batch(payload: dict | None = None):
    payload = payload or {}
    return _resolve_batch(
        payload.get("bom_batch_id") or payload.get("batch_id"),
        "bom",
    )


@bom_bp.get("/bom/deduct-preview")
@jwt_required()
def deduct_preview():
    boards = max(int(request.args.get("boards", 1) or 1), 1)
    batch = _resolve_batch(request.args.get("bom_batch_id"), "bom")
    if batch is None:
        return jsonify({"ok": False, "error": "请先导入或选择 BOM"}), 400
    rows = _deduct_rows(batch, boards)
    return jsonify(
        {
            "ok": True,
            "batch": material_batch_to_dict(batch),
            "boards": boards,
            "summary": {
                "total": len(rows),
                "shortage_kinds": sum(1 for r in rows if r["shortage"] > 0),
                "shortage_qty": sum(r["shortage"] for r in rows),
                "deduct_qty": sum(r["deduct"] for r in rows),
            },
            "items": rows,
        }
    )


@bom_bp.post("/bom/deduct")
@jwt_required()
def deduct_stock():
    data = request.get_json(silent=True) or {}
    boards = max(int(data.get("boards") or 1), 1)
    allow_partial = bool(data.get("allow_partial"))
    batch = _load_deduct_batch(data)
    if batch is None:
        return jsonify({"ok": False, "error": "请先导入或选择 BOM"}), 404

    rows = _deduct_rows(batch, boards)
    shortages = [r for r in rows if r["shortage"] > 0]
    if shortages and not allow_partial:
        return (
            jsonify(
                {
                    "ok": False,
                    "error": f"有 {len(shortages)} 种器件库存不足，无法完整扣库",
                    "shortages": shortages,
                }
            ),
            400,
        )

    username = g.current_user.username
    batch_label = f"BOM扣库#{batch.id}#{boards}板"
    deducted = 0
    touched = 0
    for row in rows:
        qty = int(row["deduct"])
        if qty <= 0:
            continue
        part = Part.query.filter_by(part_key=row["stock_key"]).first()
        if part is None:
            continue
        part.stock = max((part.stock or 0) - qty, 0)
        part.updated_at = datetime.now()
        log_transaction(
            part=part,
            delta=-qty,
            balance=part.stock,
            reason=f"BOM 扣库（{boards} 板）",
            source="bom_deduct",
            username=username,
            batch_label=batch_label,
        )
        deducted += qty
        touched += 1

    db.session.commit()
    return jsonify(
        {
            "ok": True,
            "count": touched,
            "deducted": deducted,
            "shortages": shortages,
            "boards": boards,
        }
    )
