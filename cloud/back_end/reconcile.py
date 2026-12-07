"""元器件匹配与核对。"""

from __future__ import annotations

import re
from collections import defaultdict
from typing import Any


def _norm(text: str) -> str:
    if not text:
        return ""
    value = str(text).strip().upper()
    value = value.replace("Ω", "OHM").replace("Ω", "OHM")
    value = re.sub(r"\s+", "", value)
    return value


RESISTOR_FOOTPRINT = re.compile(r"^(R\d{3,4}|RES[-_])", re.IGNORECASE)
CAPACITOR_FOOTPRINT = re.compile(r"^(C\d{3,4}|CAP[-_])", re.IGNORECASE)
INDUCTOR_FOOTPRINT = re.compile(r"^(L\d|IND[-_])", re.IGNORECASE)


def _fmt_number(value: float) -> str:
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
    """阻/容/感数值归一：0Ω 与 0、2.49kΩ 与 2.49K、100nF 与 0.1uF 视为同一值。"""
    text = "" if comment is None else str(comment).strip()
    package = _norm(footprint)
    if RESISTOR_FOOTPRINT.match(package):
        value = _parse_resistance(text)
        if value is not None:
            return f"R{_fmt_number(value)}"
    elif CAPACITOR_FOOTPRINT.match(package):
        value = _parse_capacitance(text)
        if value is not None:
            return f"C{_fmt_number(value)}"
    elif INDUCTOR_FOOTPRINT.match(package):
        value = _parse_inductance(text)
        if value is not None:
            return f"L{_fmt_number(value)}"
    return _norm(text)


def build_part_key(comment: str, footprint: str = "") -> str:
    """以 型号(Comment) + 封装 作为库存主键，阻容感按数值归一。"""
    c = canonical_comment(comment, footprint)
    f = _norm(footprint)
    if not c and not f:
        return ""
    return f"{c}||{f}"


def merge_by_key(parts: list[dict[str, Any]], qty_field: str) -> dict[str, dict[str, Any]]:
    merged: dict[str, dict[str, Any]] = {}
    for part in parts:
        key = build_part_key(part.get("comment", ""), part.get("footprint", ""))
        if not key:
            # 无封装的附加采购项，仅用 comment
            key = build_part_key(part.get("comment", ""), "")
        if not key:
            continue

        if key not in merged:
            merged[key] = {
                "key": key,
                "comment": part.get("comment", ""),
                "footprint": part.get("footprint", ""),
                "designator": part.get("designator", ""),
                "bom_qty": 0,
                "purchase_qty": 0,
                "unit_price": part.get("unit_price"),
                "total_price": 0.0,
                "note": part.get("note", ""),
            }
        else:
            # 合并位号
            existing_des = merged[key]["designator"]
            new_des = part.get("designator", "")
            if new_des and new_des not in existing_des:
                merged[key]["designator"] = (
                    f"{existing_des},{new_des}" if existing_des else new_des
                )
            if merged[key]["unit_price"] is None and part.get("unit_price") is not None:
                merged[key]["unit_price"] = part.get("unit_price")
            if not merged[key]["note"] and part.get("note"):
                merged[key]["note"] = part.get("note")

        merged[key][qty_field] = merged[key].get(qty_field, 0) + int(part.get(qty_field) or 0)
        if part.get("total_price") is not None:
            merged[key]["total_price"] = float(merged[key].get("total_price") or 0) + float(
                part["total_price"]
            )
        if qty_field == "bom_qty" and part.get("bom_qty"):
            # PCB 侧以用量字段累计
            pass
    return merged


def reconcile_parts(
    bom_parts: list[dict[str, Any]],
    merchant_parts: list[dict[str, Any]],
    stock_map: dict[str, int] | None = None,
    boards: int = 1,
) -> list[dict[str, Any]]:
    """核对 PCB BOM 与商家采购，并叠加当前库存。"""
    stock_map = stock_map or {}
    bom_map = merge_by_key(bom_parts, "bom_qty")
    buy_map = merge_by_key(
        [
            {
                **p,
                "purchase_qty": p.get("purchase_qty", 0),
                "bom_qty": 0,
            }
            for p in merchant_parts
        ],
        "purchase_qty",
    )

    # 商家表里也可能带单板用量，单独汇总便于对照
    merchant_bom_map = merge_by_key(
        [{**p, "bom_qty": p.get("bom_qty", 0)} for p in merchant_parts],
        "bom_qty",
    )

    has_bom = bool(bom_map)
    all_keys = sorted(
        set(bom_map) | set(buy_map),
        key=lambda k: (bom_map.get(k, buy_map.get(k, {})).get("comment", ""), k),
    )
    rows: list[dict[str, Any]] = []

    for key in all_keys:
        bom = bom_map.get(key, {})
        buy = buy_map.get(key, {})
        m_bom = merchant_bom_map.get(key, {})

        comment = bom.get("comment") or buy.get("comment") or ""
        footprint = bom.get("footprint") or buy.get("footprint") or ""
        designator = bom.get("designator") or buy.get("designator") or ""

        # 需求量优先取 PCB BOM；仅当未上传任何 BOM 时，才回退商家表用量
        if key in bom_map:
            need_per_board = int(bom.get("bom_qty") or 0)
        elif not has_bom:
            need_per_board = int(m_bom.get("bom_qty") or 0)
        else:
            need_per_board = 0

        need_total = need_per_board * max(boards, 1)
        purchased = int(buy.get("purchase_qty") or 0)
        stock = int(stock_map.get(key, 0))
        available = stock
        gap_vs_purchase = purchased - need_total
        gap_vs_stock = stock - need_total

        in_bom = key in bom_map
        in_purchase = key in buy_map

        if has_bom and in_bom and not in_purchase:
            status = "missing_purchase"  # BOM 有、采购无
        elif has_bom and in_purchase and not in_bom:
            status = "extra_purchase"  # 采购有、BOM 无
        elif need_total > 0 and purchased < need_total:
            status = "short"  # 采购不足（含完全未采购）
        elif need_total > 0 and purchased >= need_total and stock < need_total:
            status = "stock_short"  # 采购够，但当前库存不够组装
        elif need_total > 0 and purchased >= need_total:
            status = "ok"
        elif need_total == 0 and purchased > 0:
            status = "extra_purchase"
        else:
            status = "ok"

        rows.append(
            {
                "key": key,
                "comment": comment,
                "footprint": footprint,
                "designator": designator,
                "need_per_board": need_per_board,
                "boards": boards,
                "need_total": need_total,
                "purchased": purchased,
                "stock": stock,
                "available": available,
                "gap_vs_purchase": gap_vs_purchase,
                "gap_vs_stock": gap_vs_stock,
                "unit_price": buy.get("unit_price"),
                "total_price": buy.get("total_price") or 0,
                "note": buy.get("note") or "",
                "status": status,
                "in_bom": in_bom if has_bom else need_per_board > 0,
                "in_purchase": in_purchase,
            }
        )

    status_order = {
        "missing_purchase": 0,
        "short": 1,
        "stock_short": 2,
        "extra_purchase": 3,
        "unknown": 4,
        "ok": 5,
    }
    rows.sort(key=lambda r: (status_order.get(r["status"], 9), r["comment"]))
    return rows


def summarize_reconcile(rows: list[dict[str, Any]]) -> dict[str, Any]:
    counter: dict[str, int] = defaultdict(int)
    for row in rows:
        counter[row["status"]] += 1
    return {
        "total": len(rows),
        "ok": counter["ok"],
        "missing_purchase": counter["missing_purchase"],
        "short": counter["short"],
        "stock_short": counter["stock_short"],
        "extra_purchase": counter["extra_purchase"],
        "need_buy": counter.get("need_buy", 0),
        "enough": counter.get("enough", 0),
    }


def compare_bom_vs_stock(
    bom_parts: list[dict[str, Any]],
    stock_map: dict[str, int] | None = None,
    boards: int = 1,
) -> list[dict[str, Any]]:
    """BOM 对比当前库存：购买前看缺口（需买数量）。"""
    stock_map = stock_map or {}
    bom_map = merge_by_key(bom_parts, "bom_qty")
    rows: list[dict[str, Any]] = []
    for key, bom in bom_map.items():
        need_per_board = int(bom.get("bom_qty") or 0)
        need_total = need_per_board * max(boards, 1)
        stock = int(stock_map.get(key, 0))
        buy_need = max(0, need_total - stock)
        if buy_need > 0:
            status = "need_buy"
        elif need_total > 0:
            status = "enough"
        else:
            status = "unknown"
        rows.append(
            {
                "key": key,
                "comment": bom.get("comment", ""),
                "footprint": bom.get("footprint", ""),
                "designator": bom.get("designator", ""),
                "need_per_board": need_per_board,
                "boards": boards,
                "need_total": need_total,
                "stock": stock,
                "remaining": stock,
                "buy_need": buy_need,
                "gap_vs_stock": stock - need_total,
                "status": status,
            }
        )
    order = {"need_buy": 0, "enough": 1, "unknown": 2}
    rows.sort(key=lambda r: (order.get(r["status"], 9), r["comment"]))
    return rows


def content_signature(kind: str, filename: str, parts: list[dict[str, Any]]) -> str:
    """生成导入内容指纹，用于防重复。"""
    import hashlib

    lines = [kind, filename or ""]
    for p in parts:
        comment = p.get("comment", "")
        footprint = p.get("footprint", "")
        qty = p.get("purchase_qty", p.get("bom_qty", 0))
        lines.append(f"{comment}|{footprint}|{qty}")
    payload = "\n".join(lines)
    return hashlib.sha256(payload.encode("utf-8")).hexdigest()[:20]
