"""库存每日快照与管理员回溯。"""

from __future__ import annotations

import json
import threading
import time
from datetime import date, datetime, timedelta

from flask import Blueprint, current_app, g, jsonify
from sqlalchemy.exc import IntegrityError

from auth import jwt_required
from models import InventorySnapshot, Part, db
from services import log_transaction

snapshots_bp = Blueprint("snapshots", __name__, url_prefix="/api/snapshots")


def _snapshot_items() -> list[dict]:
    parts = (
        Part.query.filter_by(archived=False)
        .order_by(Part.part_key)
        .all()
    )
    items = []
    for part in parts:
        items.append(
            {
                "key": part.part_key,
                "comment": part.comment or "",
                "footprint": part.footprint or "",
                "designator": part.designator or "",
                "stock": int(part.stock or 0),
                "price": part.unit_price,
                "category": part.category or "",
                "location": part.location or "",
                "supplier": part.supplier or "",
                "note": part.note or "",
            }
        )
    return items


def create_snapshot_for_date(
    target_date: date,
    *,
    note: str = "",
    username: str = "system",
    overwrite: bool = False,
) -> tuple[InventorySnapshot | None, bool]:
    """按日期保存快照；同一天已存在时默认直接返回，overwrite=True 则刷新。"""
    existing = InventorySnapshot.query.filter_by(snapshot_date=target_date).first()
    if existing is not None and not overwrite:
        return existing, False

    items = _snapshot_items()
    total_stock = sum(int(item["stock"] or 0) for item in items)
    payload = json.dumps({"items": items}, ensure_ascii=False)
    if existing is not None:
        existing.item_count = len(items)
        existing.total_stock = total_stock
        existing.payload = payload
        existing.note = note
        existing.created_by = username
        existing.created_at = datetime.now()
        db.session.commit()
        return existing, False

    snapshot = InventorySnapshot(
        snapshot_date=target_date,
        label=target_date.strftime("%Y-%m-%d"),
        item_count=len(items),
        total_stock=total_stock,
        payload=payload,
        note=note,
        created_by=username,
        created_at=datetime.now(),
    )
    db.session.add(snapshot)
    try:
        db.session.commit()
    except IntegrityError:
        db.session.rollback()
        return InventorySnapshot.query.filter_by(snapshot_date=target_date).first(), False
    return snapshot, True


def ensure_startup_snapshot(app) -> None:
    """启动时补存当天快照，避免服务夜间停机导致当天缺失。"""
    try:
        with app.app_context():
            create_snapshot_for_date(
                date.today(), note="启动时自动补存", username="system"
            )
    except Exception:  # noqa: BLE001
        app.logger.exception("启动库存快照失败")


_scheduler_started = False


def start_snapshot_scheduler(app) -> None:
    """每日 0 点自动保存一次库存快照。"""
    global _scheduler_started
    if _scheduler_started:
        return
    _scheduler_started = True

    def loop() -> None:
        while True:
            now = datetime.now()
            next_midnight = (now + timedelta(days=1)).replace(
                hour=0, minute=0, second=0, microsecond=0
            )
            time.sleep(max((next_midnight - now).total_seconds(), 30))
            try:
                with app.app_context():
                    create_snapshot_for_date(
                        date.today(), note="每日 0 点自动快照", username="system"
                    )
            except Exception:  # noqa: BLE001
                app.logger.exception("每日库存快照失败")

    threading.Thread(target=loop, name="inventory-snapshot", daemon=True).start()


@snapshots_bp.get("")
@jwt_required(["admin"])
def list_snapshots():
    items = (
        InventorySnapshot.query.order_by(InventorySnapshot.snapshot_date.desc())
        .limit(180)
        .all()
    )
    return jsonify({"ok": True, "items": [item.to_dict() for item in items]})


@snapshots_bp.post("")
@jwt_required(["admin"])
def create_snapshot():
    today = date.today()
    existed = InventorySnapshot.query.filter_by(snapshot_date=today).first() is not None
    snapshot, _ = create_snapshot_for_date(
        today,
        note="管理员手动快照",
        username=g.current_user.username,
        overwrite=True,
    )
    if snapshot is None:
        return jsonify({"ok": False, "error": "快照保存失败"}), 500
    return jsonify(
        {
            "ok": True,
            "created": not existed,
            "item": snapshot.to_dict(with_items=True),
            "message": "已更新今日快照" if existed else "已保存今日快照",
        }
    )


@snapshots_bp.get("/<int:snapshot_id>")
@jwt_required(["admin"])
def snapshot_detail(snapshot_id: int):
    snapshot = db.session.get(InventorySnapshot, snapshot_id)
    if snapshot is None:
        return jsonify({"ok": False, "error": "快照不存在"}), 404
    return jsonify({"ok": True, "item": snapshot.to_dict(with_items=True)})


@snapshots_bp.post("/<int:snapshot_id>/restore")
@jwt_required(["admin"])
def restore_snapshot(snapshot_id: int):
    snapshot = db.session.get(InventorySnapshot, snapshot_id)
    if snapshot is None:
        return jsonify({"ok": False, "error": "快照不存在"}), 404
    try:
        payload = json.loads(snapshot.payload or "{}")
    except Exception:  # noqa: BLE001
        return jsonify({"ok": False, "error": "快照内容损坏，无法回溯"}), 400
    snapshot_items = {
        str(item.get("key") or ""): item for item in payload.get("items", [])
    }
    snapshot_items.pop("", None)
    if not snapshot_items:
        return jsonify({"ok": False, "error": "该快照没有库存数据"}), 400

    username = g.current_user.username
    batch_label = f"回溯#{snapshot.id}"
    reason = f"回溯到 {snapshot.label or snapshot.snapshot_date}"
    now = datetime.now()
    created = 0
    updated = 0
    archived = 0
    total_delta = 0
    current = {part.part_key: part for part in Part.query.all()}

    for key, item in snapshot_items.items():
        stock = max(int(item.get("stock") or 0), 0)
        part = current.get(key)
        if part is None:
            part = Part(
                part_key=key,
                comment=(item.get("comment") or "").strip(),
                footprint=(item.get("footprint") or "").strip(),
                designator=(item.get("designator") or "").strip(),
                stock=0,
                unit_price=item.get("price"),
                category=(item.get("category") or "").strip(),
                location=(item.get("location") or "").strip(),
                supplier=(item.get("supplier") or "").strip(),
                note=(item.get("note") or "").strip(),
                archived=False,
                created_at=now,
                updated_at=now,
            )
            db.session.add(part)
            db.session.flush()
            delta = stock
            created += 1
        else:
            delta = stock - int(part.stock or 0)
            part.comment = (item.get("comment") or part.comment or "").strip()
            part.footprint = (item.get("footprint") or part.footprint or "").strip()
            part.designator = (item.get("designator") or part.designator or "").strip()
            part.unit_price = item.get("price")
            part.category = (item.get("category") or part.category or "").strip()
            part.location = (item.get("location") or "").strip()
            part.supplier = (item.get("supplier") or "").strip()
            part.note = (item.get("note") or "").strip()
            part.stock = stock
            part.archived = False
            part.updated_at = now
            updated += 1
        total_delta += delta
        if delta:
            log_transaction(
                part=part,
                delta=delta,
                balance=stock,
                reason=reason,
                source="snapshot_restore",
                username=username,
                batch_label=batch_label,
            )

    for key, part in current.items():
        if key in snapshot_items or part.archived:
            continue
        old_stock = int(part.stock or 0)
        if old_stock:
            log_transaction(
                part=part,
                delta=-old_stock,
                balance=0,
                reason=f"{reason}（不在快照内，归档）",
                source="snapshot_restore",
                username=username,
                batch_label=batch_label,
            )
        part.stock = 0
        part.archived = True
        part.updated_at = now
        archived += 1

    db.session.commit()
    return jsonify(
        {
            "ok": True,
            "message": f"已回溯到 {snapshot.label or snapshot.snapshot_date}",
            "created": created,
            "updated": updated,
            "archived": archived,
            "stockDelta": total_delta,
            "snapshot": snapshot.to_dict(),
        }
    )
