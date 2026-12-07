"""解析 PCB BOM 与商家采购表格。"""

from __future__ import annotations

import re
from typing import Any

from openpyxl import load_workbook


def _norm_header(value: Any) -> str:
    text = "" if value is None else str(value)
    return re.sub(r"\s+", "", text).strip().lower()


def _to_number(value: Any) -> float | None:
    if value is None or value == "":
        return None
    if isinstance(value, (int, float)):
        return float(value)
    text = str(value).strip().replace(",", "")
    if not text:
        return None
    # 商家表单价可能是备注文字，例如「国产6元 原装14【配国产】」
    match = re.search(r"-?\d+(?:\.\d+)?", text)
    if not match:
        return None
    try:
        return float(match.group(0))
    except ValueError:
        return None


def _to_int(value: Any) -> int | None:
    number = _to_number(value)
    if number is None:
        return None
    return int(round(number))


def _clean_text(value: Any) -> str:
    if value is None:
        return ""
    return str(value).strip()


def _find_header_map(headers: list[Any]) -> dict[str, int]:
    normalized = [_norm_header(h) for h in headers]
    mapping: dict[str, int] = {}

    aliases = {
        "no": ["no.", "no", "序号", "编号"],
        "bom_qty": ["quantity", "用量", "单板用量", "需求数量"],
        "stock_qty": ["数量", "采购数量", "购买数量", "订购数量"],
        "unit_price": ["单价", "单价(", "price"],
        "total_price": ["总价", "金额", "合计"],
        "comment": ["comment", "型号", "规格", "值", "元器件", "器件", "名称", "value"],
        "designator": ["designator", "位号", "标号", "refdes", "reference"],
        "footprint": ["footprint", "封装", "package"],
    }

    for field, names in aliases.items():
        for idx, header in enumerate(normalized):
            if header in names:
                mapping[field] = idx
                break

    # Quantity 在商家表中表示单板用量；若同时存在「数量」列，则 Quantity 仍走 bom_qty
    if "bom_qty" not in mapping:
        for idx, header in enumerate(normalized):
            if header in {"qty", "数量"}:
                mapping["bom_qty"] = idx
                break

    return mapping


def _row_has_part(comment: str, designator: str, footprint: str) -> bool:
    return bool(comment or designator or footprint)


TEST_POINT_MARKERS = ("TEST-POINT", "TESTPOINT", "TEST POINT", "TEST_POINT", "测试点")


def is_test_point(part: dict[str, Any]) -> bool:
    """测试点 Test-Point：Comment / Footprint 命中关键字即视为测试点。"""
    text = f"{part.get('comment', '')}|{part.get('footprint', '')}".upper()
    return any(marker in text for marker in TEST_POINT_MARKERS)


def split_test_points(
    parts: list[dict[str, Any]],
) -> tuple[list[dict[str, Any]], list[dict[str, Any]]]:
    """把 BOM 拆成「普通元件」与「测试点」两组，保持原有顺序。"""
    kept: list[dict[str, Any]] = []
    points: list[dict[str, Any]] = []
    for part in parts:
        (points if is_test_point(part) else kept).append(part)
    return kept, points


def _iter_data_rows(ws):
    rows = list(ws.iter_rows(values_only=True))
    if not rows:
        return [], {}

    header_idx = 0
    header_map = _find_header_map(list(rows[0]))
    # 若首行不是表头，尝试在前 5 行里找
    if "comment" not in header_map and "designator" not in header_map:
        for i, row in enumerate(rows[:5]):
            candidate = _find_header_map(list(row))
            if "comment" in candidate or "designator" in candidate:
                header_idx = i
                header_map = candidate
                break

    return rows[header_idx + 1 :], header_map


def parse_pcb_bom(file_stream) -> list[dict[str, Any]]:
    """解析电路板 PCB BOM：No / Quantity / Comment / Designator / Footprint。"""
    wb = load_workbook(file_stream, data_only=True)
    ws = wb.active
    data_rows, header_map = _iter_data_rows(ws)

    required = ["comment", "designator", "footprint"]
    if not any(k in header_map for k in required):
        raise ValueError("无法识别 PCB BOM 表头，请确认包含 Comment / Designator / Footprint 列")

    parts: list[dict[str, Any]] = []
    for row in data_rows:
        if not row or all(cell is None or str(cell).strip() == "" for cell in row):
            continue

        def cell(field: str, default=None):
            idx = header_map.get(field)
            if idx is None or idx >= len(row):
                return default
            return row[idx]

        comment = _clean_text(cell("comment"))
        designator = _clean_text(cell("designator"))
        footprint = _clean_text(cell("footprint"))
        if not _row_has_part(comment, designator, footprint):
            continue
        # 过滤合计行
        if comment in {"总价", "合计"} or designator in {"总价", "合计"}:
            continue

        bom_qty = _to_int(cell("bom_qty"))
        if bom_qty is None:
            # 若未填用量，按位号数量估算
            bom_qty = len([x for x in designator.split(",") if x.strip()]) or 1

        parts.append(
            {
                "no": _clean_text(cell("no")),
                "bom_qty": bom_qty,
                "comment": comment,
                "designator": designator,
                "footprint": footprint,
            }
        )
    return parts


def parse_merchant_bom(file_stream) -> list[dict[str, Any]]:
    """解析商家采购表：含 Quantity(用量)、数量(采购量)、单价、总价 等。"""
    wb = load_workbook(file_stream, data_only=True)
    ws = wb.active
    data_rows, header_map = _iter_data_rows(ws)

    if "comment" not in header_map and "stock_qty" not in header_map:
        raise ValueError("无法识别商家采购表表头，请确认包含 Comment 与数量列")

    parts: list[dict[str, Any]] = []
    for row in data_rows:
        if not row or all(cell is None or str(cell).strip() == "" for cell in row):
            continue

        def cell(field: str, default=None):
            idx = header_map.get(field)
            if idx is None or idx >= len(row):
                return default
            return row[idx]

        comment = _clean_text(cell("comment"))
        designator = _clean_text(cell("designator"))
        footprint = _clean_text(cell("footprint"))

        # 商家表尾部可能有附加采购项（无位号/封装）
        stock_qty = _to_int(cell("stock_qty"))
        unit_price = _to_number(cell("unit_price"))
        total_price = _to_number(cell("total_price"))
        bom_qty = _to_int(cell("bom_qty"))

        # 跳过纯合计/空行
        unit_raw = _clean_text(cell("unit_price"))
        if unit_raw in {"总价", "合计"} or comment in {"总价", "合计"}:
            continue
        if not comment and not designator and not footprint and stock_qty in (None, 0):
            continue
        if not comment and stock_qty in (None, 0):
            continue

        if bom_qty is None and designator:
            bom_qty = len([x for x in designator.split(",") if x.strip()]) or None

        # 单价列若是备注文字（非纯数字），保留原文到 note
        note = ""
        if unit_raw and not re.fullmatch(r"-?\d+(?:\.\d+)?", unit_raw):
            note = unit_raw
            if unit_raw in {"不用", "不买", "取消"}:
                unit_price = None

        parts.append(
            {
                "no": _clean_text(cell("no")),
                "bom_qty": bom_qty or 0,
                "purchase_qty": stock_qty or 0,
                "unit_price": unit_price,
                "total_price": total_price,
                "comment": comment,
                "designator": designator,
                "footprint": footprint,
                "note": note,
            }
        )
    return parts
