"""CSV / XLSX 导入导出。"""

from __future__ import annotations

from urllib.parse import quote

from flask import Blueprint, Response, g, jsonify, request

from auth import jwt_required
from models import ImportBatch, Part
from services import (
    EXPORT_HEADERS,
    export_csv,
    export_xlsx,
    import_parts,
    parse_csv_rows,
)

imports_bp = Blueprint("imports", __name__, url_prefix="/api")


def _active_parts() -> list[Part]:
    return Part.query.filter_by(archived=False).order_by(Part.comment, Part.footprint).all()


def _attachment(filename: str, fallback: str) -> str:
    return f"attachment; filename={fallback}; filename*=UTF-8''{quote(filename)}"


@imports_bp.get("/export/parts.csv")
@jwt_required()
def export_parts_csv():
    body = export_csv(_active_parts())
    return Response(
        body,
        mimetype="text/csv; charset=utf-8",
        headers={"Content-Disposition": _attachment("元器件余量.csv", "parts.csv")},
    )


@imports_bp.get("/export/parts.xlsx")
@jwt_required()
def export_parts_xlsx():
    body = export_xlsx(_active_parts())
    return Response(
        body,
        mimetype="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        headers={"Content-Disposition": _attachment("元器件余量.xlsx", "parts.xlsx")},
    )


@imports_bp.get("/import/template.csv")
def import_template():
    lines = ",".join(EXPORT_HEADERS) + "\n"
    example = "10K,0603,R1|R2,100,0.01,电阻,A-01-01,立创,示例行,\n"
    return Response(
        (lines + example).encode("utf-8-sig"),
        mimetype="text/csv; charset=utf-8",
        headers={"Content-Disposition": _attachment("元器件导入模板.csv", "template.csv")},
    )


@imports_bp.post("/import/csv")
@jwt_required(["admin"])
def import_csv():
    file = request.files.get("file")
    if not file or not file.filename:
        return jsonify({"ok": False, "error": "请上传 CSV 文件"}), 400
    if not file.filename.lower().endswith(".csv"):
        return jsonify({"ok": False, "error": "仅支持 .csv 文件"}), 400
    mode = (request.form.get("mode") or "merge").strip()
    if mode not in {"merge", "replace"}:
        return jsonify({"ok": False, "error": "mode 只能是 merge 或 replace"}), 400
    try:
        rows = parse_csv_rows(file.stream.read())
    except ValueError as exc:
        return jsonify({"ok": False, "error": f"解析 CSV 失败：{exc}"}), 400
    if not rows:
        return jsonify({"ok": False, "error": "CSV 中没有可导入的数据"}), 400
    result = import_parts(rows, mode=mode, username=g.current_user.username, filename=file.filename)
    return jsonify({"ok": True, **result})


@imports_bp.get("/import/batches")
@jwt_required(["admin"])
def list_batches():
    items = ImportBatch.query.order_by(ImportBatch.id.desc()).limit(50).all()
    return jsonify(
        {
            "ok": True,
            "items": [
                {
                    "id": item.id,
                    "kind": item.kind,
                    "filename": item.filename,
                    "count": item.item_count,
                    "username": item.username,
                    "createdAt": item.created_at.strftime("%Y-%m-%d %H:%M:%S") if item.created_at else "",
                }
                for item in items
            ],
        }
    )
