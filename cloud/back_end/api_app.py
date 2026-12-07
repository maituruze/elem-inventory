"""安卓 APK 在线升级：版本上传、激活、列表、下载。"""

from __future__ import annotations

import hashlib
import re
from datetime import datetime
from pathlib import Path

from flask import Blueprint, current_app, g, jsonify, request, send_file

from auth import jwt_required
from models import ApkVersion, db

app_bp = Blueprint("app_api", __name__, url_prefix="/api/app")


def parse_version(raw: str) -> tuple[str, int]:
    """把 1.2 / 1.2.3 解析为 (版本名, versionCode=major*10000+minor*100+patch)。"""
    name = (raw or "").strip().split()[0] if (raw or "").strip() else ""
    if not name:
        return "", 0
    name = re.sub(r"[^0-9A-Za-z._-]", "_", name)[:32]
    parts = [int(x) for x in re.findall(r"\d+", name)]
    while len(parts) < 3:
        parts.append(0)
    code = parts[0] * 10000 + parts[1] * 100 + parts[2]
    return name, code


def _apk_dir() -> Path:
    return Path(current_app.config["APK_DIR"])


def _all_versions():
    return ApkVersion.query.order_by(ApkVersion.version_code.desc(), ApkVersion.id.desc()).all()


@app_bp.get("/latest")
@jwt_required()
def latest_version():
    version = (
        ApkVersion.query.filter_by(is_active=True)
        .order_by(ApkVersion.version_code.desc(), ApkVersion.id.desc())
        .first()
    )
    return jsonify({"ok": True, "item": version.to_dict() if version else None})


@app_bp.get("/versions")
@jwt_required(["admin"])
def list_versions():
    return jsonify({"ok": True, "items": [v.to_dict() for v in _all_versions()]})


@app_bp.post("/upload")
@jwt_required(["admin"])
def upload_apk():
    file = request.files.get("file")
    if not file or not file.filename:
        return jsonify({"ok": False, "error": "请选择 APK 文件"}), 400
    if not file.filename.lower().endswith(".apk"):
        return jsonify({"ok": False, "error": "仅支持 .apk 文件"}), 400

    name, code = parse_version(request.form.get("version") or "")
    if not name or code <= 0:
        return jsonify({"ok": False, "error": "请填写合法版本号，如 1.2 或 1.2.0"}), 400

    changelog = (request.form.get("changelog") or "").strip()[:2000]
    force = (request.form.get("force") or "0") == "1"
    activate = (request.form.get("activate") or "1") == "1"

    directory = _apk_dir()
    filename = f"elem-{name}-{datetime.now().strftime('%Y%m%d%H%M%S')}.apk"
    path = directory / filename
    try:
        file.save(path)
        size = path.stat().st_size
        if size <= 0:
            path.unlink(missing_ok=True)
            return jsonify({"ok": False, "error": "APK 文件内容为空"}), 400
        digest = hashlib.sha256()
        with path.open("rb") as fp:
            for chunk in iter(lambda: fp.read(1024 * 1024), b""):
                digest.update(chunk)

        version = ApkVersion.query.filter_by(version_name=name).first()
        if version is None:
            version = ApkVersion(version_name=name, created_at=datetime.now())
            db.session.add(version)
        old_file = version.filename
        version.version_code = code
        version.filename = filename
        version.file_size = size
        version.sha256 = digest.hexdigest()
        version.changelog = changelog
        version.force_update = force
        version.uploaded_by = g.current_user.username
        version.created_at = datetime.now()

        if activate:
            ApkVersion.query.filter(ApkVersion.id != version.id).update({"is_active": False})
            version.is_active = True
        db.session.commit()

        if old_file and old_file != filename:
            (directory / old_file).unlink(missing_ok=True)
        return jsonify({"ok": True, "item": version.to_dict()})
    except Exception as exc:  # noqa: BLE001
        db.session.rollback()
        path.unlink(missing_ok=True)
        return jsonify({"ok": False, "error": f"上传失败：{exc}"}), 500


@app_bp.post("/versions/<int:version_id>/activate")
@jwt_required(["admin"])
def activate_version(version_id: int):
    version = db.session.get(ApkVersion, version_id)
    if version is None:
        return jsonify({"ok": False, "error": "版本不存在"}), 404
    if not (_apk_dir() / version.filename).exists():
        return jsonify({"ok": False, "error": "APK 文件缺失，请重新上传"}), 400
    ApkVersion.query.update({"is_active": False})
    version.is_active = True
    db.session.commit()
    return jsonify({"ok": True, "item": version.to_dict()})


@app_bp.delete("/versions/<int:version_id>")
@jwt_required(["admin"])
def delete_version(version_id: int):
    version = db.session.get(ApkVersion, version_id)
    if version is None:
        return jsonify({"ok": False, "error": "版本不存在"}), 404
    if version.is_active:
        return jsonify({"ok": False, "error": "当前激活版本不能删除，请先激活其它版本"}), 400
    filename = version.filename
    db.session.delete(version)
    db.session.commit()
    (_apk_dir() / filename).unlink(missing_ok=True)
    return jsonify({"ok": True, "deleted": version_id})


@app_bp.get("/download/<int:version_id>")
@jwt_required()
def download_apk(version_id: int):
    version = db.session.get(ApkVersion, version_id)
    if version is None:
        return jsonify({"ok": False, "error": "版本不存在"}), 404
    path = _apk_dir() / version.filename
    if not path.exists():
        return jsonify({"ok": False, "error": "APK 文件缺失"}), 404
    return send_file(
        path,
        mimetype="application/vnd.android.package-archive",
        as_attachment=True,
        download_name=f"ELEM-{version.version_name}.apk",
    )
