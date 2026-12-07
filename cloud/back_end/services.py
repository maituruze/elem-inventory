"""业务工具：主键归一、序列化、CSV/XLSX 导入导出、二维码。"""

from __future__ import annotations

import csv
import io
import re
from datetime import datetime
from typing import Any

from openpyxl import Workbook
from openpyxl.styles import Alignment, Font, PatternFill
from openpyxl.utils import get_column_letter
import qrcode

from models import Bin, ImportBatch, MaterialBatch, MaterialItem, Part, Transaction, db

XLSX_PALETTE = [
    "DCE9F7", "E2EFDA", "FFF2CC", "FCE4D6", "E5DFF0", "D9E1F2", "EDEDED", "DDEBF7",
    "E2F0D9", "FFF2CC", "F8CBAD", "D0E0E3", "EAD1DC", "E4DFEC", "D9EAD3", "F4CCCC",
]

RESISTOR_FOOTPRINT = re.compile(r"^(R\d{3,4}|RES[-_])", re.IGNORECASE)
CAPACITOR_FOOTPRINT = re.compile(r"^(C\d{3,4}|CAP[-_])", re.IGNORECASE)
INDUCTOR_FOOTPRINT = re.compile(r"^(L\d|IND[-_])", re.IGNORECASE)


def _norm(text: Any) -> str:
    value = "" if text is None else str(text).strip().upper()
    value = value.replace("Ω", "OHM").replace("Ω", "OHM")
    return re.sub(r"\s+", "", value)


def _fmt_num(value: float) -> str:
    text = f"{value:.9f}".rstrip("0").rstrip(".")
    return text or "0"


def _parse_resistance(text: str) -> float | None:
    value = text.strip().replace(" ", "")
    value = re.sub(r"(?i)(ohms?|Ω)$", "", value)
    match = re.fullmatch(r"(\d+(?:\.\d+)?)([mMkKGR]?)", value)
    if not match:
        return None
    multipliers = {"m": 1e-3, "M": 1e6, "k": 1e3, "K": 1e3, "G": 1e9, "R": 1.0, "": 1.0}
    return float(match.group(1)) * multipliers[match.group(2)]


def _parse_capacitance(text: str) -> float | None:
    value = text.strip().replace(" ", "")
    match = re.fullmatch(r"(\d+(?:\.\d+)?)([pnumµμ]?)F", value, re.IGNORECASE)
    if not match:
        return None
    multipliers = {"p": 1.0, "n": 1e3, "u": 1e6, "µ": 1e6, "μ": 1e6, "m": 1e9, "": 1e12}
    return float(match.group(1)) * multipliers[(match.group(2) or "").lower()]


def _parse_inductance(text: str) -> float | None:
    value = text.strip().replace(" ", "")
    match = re.fullmatch(r"(\d+(?:\.\d+)?)([pnum]?)H", value, re.IGNORECASE)
    if not match:
        return None
    multipliers = {"p": 1e-3, "n": 1.0, "u": 1e3, "m": 1e6, "": 1e9}
    return float(match.group(1)) * multipliers[(match.group(2) or "").lower()]


def canonical_comment(comment: str, footprint: str = "") -> str:
    text = "" if comment is None else str(comment).strip()
    package = _norm(footprint)
    if RESISTOR_FOOTPRINT.match(package):
        value = _parse_resistance(text)
        if value is not None:
            return f"R{_fmt_num(value)}"
    elif CAPACITOR_FOOTPRINT.match(package):
        value = _parse_capacitance(text)
        if value is not None:
            return f"C{_fmt_num(value)}"
    elif INDUCTOR_FOOTPRINT.match(package):
        value = _parse_inductance(text)
        if value is not None:
            return f"L{_fmt_num(value)}"
    return _norm(text)


def build_part_key(comment: str, footprint: str = "") -> str:
    c = canonical_comment(comment, footprint)
    f = _norm(footprint)
    if not c and not f:
        return ""
    return f"{c}||{f}"


def designator_list(value: str) -> list[str]:
    seen: list[str] = []
    for token in re.split(r"[,;，；\s]+", value or ""):
        if token and token not in seen:
            seen.append(token)
    return seen


def designator_preview(value: str, limit: int = 3) -> tuple[str, int]:
    items = designator_list(value)
    preview = ",".join(items[:limit])
    if len(items) > limit:
        preview = f"{preview} +{len(items) - limit}"
    return preview, len(items)


def status_of(part: Part) -> str:
    return "bad" if (part.stock or 0) <= 0 else "good"


def part_to_dict(part: Part) -> dict:
    preview, total = designator_preview(part.designator or "")
    price = part.unit_price if part.unit_price is not None else 0
    return {
        "id": part.id,
        "key": part.part_key,
        "partNo": part.comment,
        "comment": part.comment,
        "name": part.name or "",
        "footprint": part.footprint or "",
        "designator": part.designator or "",
        "designatorPreview": preview,
        "designatorTotal": total,
        "stock": part.stock or 0,
        "safety": part.safety_stock or 0,
        "price": price,
        "category": part.category or "",
        "location": part.location or "",
        "supplier": part.supplier or "",
        "note": part.note or "",
        "archived": bool(part.archived),
        "status": status_of(part),
        "value": round((part.stock or 0) * price, 2),
        "updatedAt": part.updated_at.strftime("%Y-%m-%d %H:%M:%S") if part.updated_at else "",
    }


def transaction_to_dict(tx: Transaction) -> dict:
    return {
        "id": tx.id,
        "partKey": tx.part_key,
        "partNo": tx.comment,
        "footprint": tx.footprint or "",
        "changeQty": tx.change_qty,
        "balance": tx.balance,
        "reason": tx.reason or "",
        "source": tx.source or "",
        "batchLabel": tx.batch_label or "",
        "username": tx.username or "",
        "createdAt": tx.created_at.strftime("%Y-%m-%d %H:%M:%S") if tx.created_at else "",
    }


def log_transaction(
    *,
    part: Part,
    delta: int,
    balance: int,
    reason: str,
    source: str,
    username: str,
    batch_label: str = "",
    meta: str = "",
) -> Transaction:
    tx = Transaction(
        part_key=part.part_key,
        comment=part.comment,
        footprint=part.footprint or "",
        change_qty=delta,
        balance=balance,
        reason=reason,
        source=source,
        batch_label=batch_label,
        meta=meta,
        username=username,
        created_at=datetime.now(),
    )
    db.session.add(tx)
    return tx


def apply_stock_change(part: Part, delta: int, *, allow_negative: bool = False) -> int:
    new_stock = (part.stock or 0) + int(delta)
    if new_stock < 0 and not allow_negative:
        raise ValueError(f"库存不足：当前 {part.stock}，无法变动 {delta}")
    part.stock = new_stock
    part.archived = False
    part.updated_at = datetime.now()
    return new_stock


def bins_overview() -> list[dict]:
    bins = Bin.query.order_by(Bin.code).all()
    known = {b.code for b in bins}
    parts = Part.query.filter_by(archived=False).all()
    extra_codes = sorted({(p.location or "").strip() for p in parts} - known - {""})
    result = []
    for item in bins:
        entry = _bin_dict(item.code, item.name, item.note, parts)
        entry["id"] = item.id
        result.append(entry)
    for code in extra_codes:
        entry = _bin_dict(code, f"料盒 {code}", "", parts)
        entry["id"] = None
        result.append(entry)
    return result


def _bin_dict(code: str, name: str, note: str, parts: list[Part]) -> dict:
    items = [p for p in parts if (p.location or "").strip() == code]
    stock = sum(p.stock or 0 for p in items)
    warn = sum(1 for p in items if status_of(p) == "bad")
    health = "blank" if not items else ("bad" if warn else "good")
    return {
        "code": code,
        "name": name or f"料盒 {code}",
        "note": note or "",
        "count": len(items),
        "stock": stock,
        "warn": warn,
        "health": health,
    }


def qr_png(text: str, box_size: int = 8) -> bytes:
    image = qrcode.make(text, box_size=box_size, border=2)
    buf = io.BytesIO()
    image.save(buf, format="PNG")
    return buf.getvalue()


EXPORT_HEADERS = [
    "型号", "封装", "位号(前三个)", "库存", "单价",
    "分类", "库位", "供应商", "备注", "更新时间",
]


def export_rows(parts: list[Part]) -> list[list]:
    rows = []
    for part in parts:
        preview, _ = designator_preview(part.designator or "")
        rows.append(
            [
                part.comment,
                part.footprint or "",
                preview,
                part.stock or 0,
                "" if part.unit_price is None else part.unit_price,
                part.category or "",
                part.location or "",
                part.supplier or "",
                part.note or "",
                part.updated_at.strftime("%Y-%m-%d %H:%M:%S") if part.updated_at else "",
            ]
        )
    return rows


def export_csv(parts: list[Part]) -> bytes:
    buf = io.StringIO()
    writer = csv.writer(buf)
    writer.writerow(EXPORT_HEADERS)
    writer.writerows(export_rows(parts))
    return buf.getvalue().encode("utf-8-sig")


def export_xlsx(parts: list[Part]) -> bytes:
    wb = Workbook()
    ws = wb.active
    ws.title = "元器件余量"
    ws.append(EXPORT_HEADERS)
    for cell in ws[1]:
        cell.font = Font(bold=True, color="FFFFFF")
        cell.fill = PatternFill("solid", fgColor="1F4E78")
        cell.alignment = Alignment(horizontal="center", vertical="center")

    footprints = sorted({(p.footprint or "") for p in parts}, key=lambda x: x.lower())
    color_map = {
        footprint: XLSX_PALETTE[idx % len(XLSX_PALETTE)]
        for idx, footprint in enumerate(footprints)
    }
    for row in export_rows(parts):
        ws.append(row)
        cell = ws.cell(row=ws.max_row, column=3)
        cell.fill = PatternFill("solid", fgColor=color_map.get(row[2], "FFFFFF"))
        cell.number_format = "@"

    widths = [28, 20, 32, 28, 10, 12, 10, 16, 16, 24, 28, 20]
    for idx, width in enumerate(widths, start=1):
        ws.column_dimensions[get_column_letter(idx)].width = width
    ws.freeze_panes = "A2"
    stream = io.BytesIO()
    wb.save(stream)
    return stream.getvalue()


def parse_csv_rows(raw: bytes) -> list[dict]:
    text = None
    for encoding in ("utf-8-sig", "gbk", "utf-8"):
        try:
            text = raw.decode(encoding)
            break
        except UnicodeDecodeError:
            continue
    if text is None:
        raise ValueError("无法识别文件编码")

    reader = csv.DictReader(io.StringIO(text))

    def pick(row: dict, *names: str) -> str:
        for name in names:
            if name in row and row[name] not in (None, ""):
                return str(row[name]).strip()
        return ""

    def to_int(value: str, default: int = 0) -> int:
        try:
            return int(round(float(value))) if value else default
        except (TypeError, ValueError):
            return default

    def to_float(value: str) -> float | None:
        try:
            return float(value) if value else None
        except (TypeError, ValueError):
            return None

    rows: list[dict] = []
    for item in reader:
        comment = pick(item, "型号", "型号 / Comment", "Comment", "comment")
        footprint = pick(item, "封装", "Footprint", "footprint")
        if not comment and not footprint:
            continue
        key = build_part_key(comment, footprint)
        if not key:
            continue
        rows.append(
            {
                "part_key": key,
                "comment": comment,
                "name": pick(item, "名称", "Name", "name"),
                "footprint": footprint,
                "designator": pick(item, "位号(前三个)", "位号", "Designator", "designator"),
                "stock": max(to_int(pick(item, "库存", "剩余数量", "Stock", "stock")), 0),
                "unit_price": to_float(pick(item, "单价", "Price", "price")),
                "category": pick(item, "分类", "Category", "category"),
                "location": pick(item, "库位", "料盒", "Location", "location"),
                "supplier": pick(item, "供应商", "Supplier", "supplier"),
                "note": pick(item, "备注", "Note", "note"),
            }
        )
    return rows


def import_parts(rows: list[dict], *, mode: str, username: str, filename: str) -> dict:
    batch_label = datetime.now().strftime("CSV导入_%Y-%m-%d_%H:%M:%S")
    created = updated = 0

    if mode == "replace":
        db.session.query(Part).delete()
        db.session.flush()

    for row in rows:
        part = Part.query.filter_by(part_key=row["part_key"]).first()
        if part is None:
            part = Part(
                part_key=row["part_key"],
                comment=row["comment"],
                name=row["name"],
                footprint=row["footprint"],
                designator=row["designator"],
                stock=row["stock"],
                unit_price=row["unit_price"],
                category=row["category"],
                location=row["location"],
                supplier=row["supplier"],
                note=row["note"],
                archived=False,
            )
            db.session.add(part)
            db.session.flush()
            created += 1
            log_transaction(
                part=part,
                delta=row["stock"],
                balance=row["stock"],
                reason="CSV 初始化导入" if mode == "replace" else "CSV 导入新增",
                source="csv_import",
                username=username,
                batch_label=batch_label,
            )
        else:
            delta = row["stock"] - (part.stock or 0)
            part.comment = row["comment"] or part.comment
            part.name = row["name"] or part.name
            part.footprint = row["footprint"] or part.footprint
            part.designator = row["designator"] or part.designator
            if row["unit_price"] is not None:
                part.unit_price = row["unit_price"]
            part.category = row["category"] or part.category
            part.location = row["location"] or part.location
            part.supplier = row["supplier"] or part.supplier
            part.note = row["note"] or part.note
            part.archived = False
            part.stock = row["stock"]
            part.updated_at = datetime.now()
            updated += 1
            if delta:
                log_transaction(
                    part=part,
                    delta=delta,
                    balance=row["stock"],
                    reason="CSV 导入校准",
                    source="csv_import",
                    username=username,
                    batch_label=batch_label,
                )

    db.session.add(
        ImportBatch(
            kind="csv",
            filename=filename,
            item_count=len(rows),
            username=username,
            created_at=datetime.now(),
        )
    )
    db.session.commit()
    return {
        "mode": mode,
        "count": len(rows),
        "created": created,
        "updated": updated,
        "batchLabel": batch_label,
    }


def material_batch_to_dict(batch: MaterialBatch) -> dict:
    return {
        "id": batch.id,
        "kind": batch.kind,
        "filename": batch.filename or "",
        "projectName": batch.project_name or "",
        "count": batch.item_count or 0,
        "username": batch.username or "",
        "createdAt": batch.created_at.strftime("%Y-%m-%d %H:%M:%S") if batch.created_at else "",
    }


def latest_material_batch(kind: str, username: str | None = None) -> MaterialBatch | None:
    query = MaterialBatch.query.filter_by(kind=kind)
    if username:
        query = query.filter_by(username=username)
    return query.order_by(MaterialBatch.id.desc()).first()


def material_items(batch_id: int) -> list[dict]:
    items = (
        MaterialItem.query.filter_by(batch_id=batch_id)
        .order_by(MaterialItem.id)
        .all()
    )
    return [
        {
            "id": item.id,
            "key": item.part_key,
            "comment": item.comment or "",
            "footprint": item.footprint or "",
            "designator": item.designator or "",
            "bom_qty": item.bom_qty or 0,
            "purchase_qty": item.purchase_qty or 0,
            "qty": item.purchase_qty or item.bom_qty or 0,
            "unit_price": item.unit_price,
            "total_price": item.total_price,
            "note": item.note or "",
        }
        for item in items
    ]


def save_material_batch(
    *,
    kind: str,
    filename: str,
    project_name: str,
    parts: list[dict],
    file_hash: str,
    username: str,
) -> MaterialBatch:
    batch = MaterialBatch(
        kind=kind,
        filename=filename,
        project_name=project_name or "",
        item_count=len(parts),
        file_hash=file_hash or "",
        username=username,
        created_at=datetime.now(),
    )
    db.session.add(batch)
    db.session.flush()
    for part in parts:
        comment = (part.get("comment") or "").strip()
        footprint = (part.get("footprint") or "").strip()
        key = build_part_key(comment, footprint)
        db.session.add(
            MaterialItem(
                batch_id=batch.id,
                part_key=key,
                comment=comment,
                footprint=footprint,
                designator=(part.get("designator") or "").strip(),
                bom_qty=int(part.get("bom_qty") or 0),
                purchase_qty=int(part.get("purchase_qty") or 0),
                unit_price=part.get("unit_price"),
                total_price=part.get("total_price"),
                note=(part.get("note") or "").strip(),
            )
        )
    db.session.commit()
    return batch


def stock_map() -> dict[str, int]:
    return {
        part.part_key: part.stock or 0
        for part in Part.query.filter_by(archived=False).all()
    }
