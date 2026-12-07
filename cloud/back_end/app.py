"""ELEM·库 云端后端入口（Flask + SQLAlchemy + JWT）。"""

from __future__ import annotations

from pathlib import Path

from flask import Flask, jsonify, request, send_from_directory
from sqlalchemy import inspect, text
from werkzeug.exceptions import HTTPException

from api_auth import auth_bp
from api_ai import ai_bp, ai_codes_bp
from api_app import app_bp
from api_bins import bins_bp
from api_bom import bom_bp
from api_imports import imports_bp
from api_parts import parts_bp
from api_snapshots import ensure_startup_snapshot, snapshots_bp, start_snapshot_scheduler
from api_suppliers import suppliers_bp
from api_users import users_bp
from auth import hash_password
from config import Config
from models import User, db


def ensure_schema() -> None:
    """兼容旧库：为 users 表补充 email 字段与唯一索引。"""
    inspector = inspect(db.engine)
    if "users" not in inspector.get_table_names():
        return
    columns = {column["name"] for column in inspector.get_columns("users")}
    if "email" not in columns:
        db.session.execute(text("ALTER TABLE users ADD COLUMN email VARCHAR(128)"))
        db.session.commit()
    try:
        db.session.execute(text("CREATE UNIQUE INDEX ix_users_email ON users (email)"))
        db.session.commit()
    except Exception:  # noqa: BLE001 - 索引已存在时忽略
        db.session.rollback()


def bootstrap_admin(app: Flask) -> None:
    with app.app_context():
        if User.query.count() > 0:
            return
        admin = User(
            username=app.config["ADMIN_USERNAME"],
            password_hash=hash_password(app.config["ADMIN_PASSWORD"]),
            display_name=app.config["ADMIN_DISPLAY_NAME"],
            role="admin",
            status="active",
        )
        db.session.add(admin)
        db.session.commit()
        app.logger.warning(
            "已创建初始管理员 %s，请登录后立即修改密码",
            app.config["ADMIN_USERNAME"],
        )


def create_app() -> Flask:
    app = Flask(__name__, static_folder=None)
    app.config.from_object(Config)
    db.init_app(app)

    app.register_blueprint(auth_bp)
    app.register_blueprint(users_bp)
    app.register_blueprint(parts_bp)
    app.register_blueprint(bins_bp)
    app.register_blueprint(imports_bp)
    app.register_blueprint(bom_bp)
    app.register_blueprint(app_bp)
    app.register_blueprint(snapshots_bp)
    app.register_blueprint(suppliers_bp)
    app.register_blueprint(ai_bp)
    app.register_blueprint(ai_codes_bp)

    @app.after_request
    def add_cors_headers(response):
        origin = request.headers.get("Origin")
        response.headers["Access-Control-Allow-Origin"] = origin or "*"
        response.headers["Access-Control-Allow-Credentials"] = "true"
        response.headers["Access-Control-Allow-Headers"] = "Content-Type, Authorization"
        response.headers["Access-Control-Allow-Methods"] = "GET, POST, PUT, DELETE, OPTIONS"
        return response

    @app.get("/api/health")
    def health():
        return jsonify(
            {
                "ok": True,
                "service": "elem-inventory",
                "version": "1.0.0",
                "database": app.config["SQLALCHEMY_DATABASE_URI"].split("://", 1)[0],
            }
        )

    @app.errorhandler(HTTPException)
    def handle_http_error(exc: HTTPException):
        if request.path.startswith("/api/"):
            return jsonify({"ok": False, "error": exc.description}), exc.code
        return exc

    @app.errorhandler(Exception)
    def handle_exception(exc: Exception):
        app.logger.exception("未处理异常: %s", exc)
        db.session.rollback()
        if request.path.startswith("/api/"):
            return jsonify({"ok": False, "error": "服务器内部错误，请稍后重试"}), 500
        raise exc

    @app.get("/")
    @app.get("/<path:path>")
    def serve_frontend(path: str = ""):
        if path.startswith("api/"):
            return jsonify({"ok": False, "error": "接口不存在"}), 404
        root = Path(app.config["FRONTEND_DIR"])
        candidate = root / path if path else root / "index.html"
        if path and candidate.is_file():
            return send_from_directory(root, path)
        if (root / "index.html").exists():
            return send_from_directory(root, "index.html")
        return jsonify(
            {
                "ok": True,
                "message": "ELEM·库 云端后端运行中，前端尚未部署",
                "frontendDir": str(root),
            }
        )

    with app.app_context():
        db.create_all()
        ensure_schema()
    bootstrap_admin(app)
    ensure_startup_snapshot(app)
    start_snapshot_scheduler(app)
    return app


app = create_app()


if __name__ == "__main__":
    app.run(host="127.0.0.1", port=5004, debug=False, use_reloader=False)
