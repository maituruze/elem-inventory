"""数据库模型。"""

from __future__ import annotations

from datetime import datetime

from flask_sqlalchemy import SQLAlchemy

db = SQLAlchemy()


def now() -> datetime:
    return datetime.now()


class User(db.Model):
    __tablename__ = "users"

    id = db.Column(db.Integer, primary_key=True)
    username = db.Column(db.String(64), unique=True, nullable=False, index=True)
    email = db.Column(db.String(128), unique=True, index=True)
    password_hash = db.Column(db.String(255), nullable=False)
    display_name = db.Column(db.String(64), default="")
    role = db.Column(db.String(16), default="user", nullable=False)  # admin / user
    status = db.Column(db.String(16), default="pending", nullable=False)  # pending/active/disabled
    created_at = db.Column(db.DateTime, default=now)
    approved_at = db.Column(db.DateTime)
    approved_by = db.Column(db.String(64), default="")
    last_login_at = db.Column(db.DateTime)

    def to_dict(self) -> dict:
        return {
            "id": self.id,
            "username": self.username,
            "email": self.email or "",
            "displayName": self.display_name or self.username,
            "role": self.role,
            "status": self.status,
            "createdAt": self.created_at.strftime("%Y-%m-%d %H:%M:%S") if self.created_at else "",
            "approvedAt": self.approved_at.strftime("%Y-%m-%d %H:%M:%S") if self.approved_at else "",
            "approvedBy": self.approved_by or "",
            "lastLoginAt": self.last_login_at.strftime("%Y-%m-%d %H:%M:%S") if self.last_login_at else "",
        }


class VerificationCode(db.Model):
    """邮箱验证码：注册与找回密码共用，按 purpose 区分。"""

    __tablename__ = "verification_codes"

    id = db.Column(db.Integer, primary_key=True)
    email = db.Column(db.String(128), nullable=False, index=True)
    code = db.Column(db.String(12), nullable=False)
    purpose = db.Column(db.String(16), default="register", nullable=False, index=True)
    expires_at = db.Column(db.DateTime, nullable=False)
    used = db.Column(db.Boolean, default=False, nullable=False)
    created_at = db.Column(db.DateTime, default=now, index=True)


class Part(db.Model):
    __tablename__ = "parts"

    id = db.Column(db.Integer, primary_key=True)
    part_key = db.Column(db.String(255), unique=True, nullable=False, index=True)
    comment = db.Column(db.String(128), nullable=False, default="")
    name = db.Column(db.String(128), default="")
    footprint = db.Column(db.String(255), default="")
    designator = db.Column(db.Text, default="")
    stock = db.Column(db.Integer, default=0, nullable=False)
    safety_stock = db.Column(db.Integer, default=0, nullable=False)
    unit_price = db.Column(db.Float)
    category = db.Column(db.String(64), default="")
    location = db.Column(db.String(64), default="", index=True)
    supplier = db.Column(db.String(255), default="")
    note = db.Column(db.Text, default="")
    archived = db.Column(db.Boolean, default=False, nullable=False)
    created_at = db.Column(db.DateTime, default=now)
    updated_at = db.Column(db.DateTime, default=now, onupdate=now)


class Transaction(db.Model):
    __tablename__ = "transactions"

    id = db.Column(db.Integer, primary_key=True)
    part_key = db.Column(db.String(255), index=True)
    comment = db.Column(db.String(128), default="")
    footprint = db.Column(db.String(255), default="")
    change_qty = db.Column(db.Integer, default=0)
    balance = db.Column(db.Integer, default=0)
    reason = db.Column(db.String(255), default="")
    source = db.Column(db.String(32), default="manual")
    batch_label = db.Column(db.String(64), default="")
    meta = db.Column(db.Text, default="")
    username = db.Column(db.String(64), default="")
    created_at = db.Column(db.DateTime, default=now, index=True)


class Bin(db.Model):
    __tablename__ = "bins"

    id = db.Column(db.Integer, primary_key=True)
    code = db.Column(db.String(64), unique=True, nullable=False, index=True)
    name = db.Column(db.String(128), default="")
    note = db.Column(db.Text, default="")
    created_at = db.Column(db.DateTime, default=now)

    def to_dict(self) -> dict:
        return {
            "id": self.id,
            "code": self.code,
            "name": self.name or f"料盒 {self.code}",
            "note": self.note or "",
            "createdAt": self.created_at.strftime("%Y-%m-%d %H:%M:%S") if self.created_at else "",
        }


class ImportBatch(db.Model):
    __tablename__ = "import_batches"

    id = db.Column(db.Integer, primary_key=True)
    kind = db.Column(db.String(32), default="csv")
    filename = db.Column(db.String(255), default="")
    item_count = db.Column(db.Integer, default=0)
    username = db.Column(db.String(64), default="")
    created_at = db.Column(db.DateTime, default=now)


class MaterialBatch(db.Model):
    """BOM / 商家采购表导入批次。"""

    __tablename__ = "material_batches"

    id = db.Column(db.Integer, primary_key=True)
    kind = db.Column(db.String(16), nullable=False, index=True)  # bom / purchase
    filename = db.Column(db.String(255), default="")
    project_name = db.Column(db.String(128), default="")
    item_count = db.Column(db.Integer, default=0)
    file_hash = db.Column(db.String(64), default="", index=True)
    username = db.Column(db.String(64), default="")
    created_at = db.Column(db.DateTime, default=now, index=True)


class MaterialItem(db.Model):
    __tablename__ = "material_items"

    id = db.Column(db.Integer, primary_key=True)
    batch_id = db.Column(db.Integer, nullable=False, index=True)
    part_key = db.Column(db.String(255), default="", index=True)
    comment = db.Column(db.String(128), default="")
    footprint = db.Column(db.String(255), default="")
    designator = db.Column(db.Text, default="")
    bom_qty = db.Column(db.Integer, default=0)
    purchase_qty = db.Column(db.Integer, default=0)
    unit_price = db.Column(db.Float)
    total_price = db.Column(db.Float)
    note = db.Column(db.Text, default="")


class PartAlias(db.Model):
    """BOM 型号 → 库存器件 的配对关系。"""

    __tablename__ = "part_aliases"

    id = db.Column(db.Integer, primary_key=True)
    bom_key = db.Column(db.String(255), unique=True, nullable=False, index=True)
    bom_comment = db.Column(db.String(128), default="")
    bom_footprint = db.Column(db.String(255), default="")
    stock_key = db.Column(db.String(255), nullable=False, index=True)
    created_at = db.Column(db.DateTime, default=now)
    updated_at = db.Column(db.DateTime, default=now, onupdate=now)


class ApkVersion(db.Model):
    """安卓 APK 版本（在线升级）。"""

    __tablename__ = "apk_versions"

    id = db.Column(db.Integer, primary_key=True)
    version_name = db.Column(db.String(32), nullable=False, index=True)
    version_code = db.Column(db.Integer, nullable=False, index=True)
    filename = db.Column(db.String(255), nullable=False)
    file_size = db.Column(db.Integer, default=0)
    sha256 = db.Column(db.String(64), default="")
    changelog = db.Column(db.Text, default="")
    force_update = db.Column(db.Boolean, default=False, nullable=False)
    is_active = db.Column(db.Boolean, default=False, nullable=False, index=True)
    uploaded_by = db.Column(db.String(64), default="")
    created_at = db.Column(db.DateTime, default=now, index=True)

    def to_dict(self) -> dict:
        return {
            "id": self.id,
            "versionName": self.version_name,
            "versionCode": self.version_code,
            "filename": self.filename,
            "fileSize": self.file_size or 0,
            "sha256": self.sha256 or "",
            "changelog": self.changelog or "",
            "force": bool(self.force_update),
            "active": bool(self.is_active),
            "uploadedBy": self.uploaded_by or "",
            "createdAt": self.created_at.strftime("%Y-%m-%d %H:%M:%S") if self.created_at else "",
            "downloadPath": f"app/download/{self.id}",
        }


class InventorySnapshot(db.Model):
    """每日库存快照，用于管理员回溯。"""

    __tablename__ = "inventory_snapshots"

    id = db.Column(db.Integer, primary_key=True)
    snapshot_date = db.Column(db.Date, unique=True, nullable=False, index=True)
    label = db.Column(db.String(64), default="")
    item_count = db.Column(db.Integer, default=0)
    total_stock = db.Column(db.Integer, default=0)
    payload = db.Column(db.Text, nullable=False)
    note = db.Column(db.String(255), default="")
    created_by = db.Column(db.String(64), default="system")
    created_at = db.Column(db.DateTime, default=now, index=True)

    def to_dict(self, with_items: bool = False) -> dict:
        data = {
            "id": self.id,
            "date": self.snapshot_date.strftime("%Y-%m-%d") if self.snapshot_date else "",
            "label": self.label or "",
            "itemCount": self.item_count or 0,
            "totalStock": self.total_stock or 0,
            "note": self.note or "",
            "createdBy": self.created_by or "",
            "createdAt": self.created_at.strftime("%Y-%m-%d %H:%M:%S") if self.created_at else "",
        }
        if with_items:
            import json

            try:
                data["items"] = json.loads(self.payload or "{}").get("items", [])
            except Exception:  # noqa: BLE001
                data["items"] = []
        return data


class Supplier(db.Model):
    """供应商名录：名称、主要商品类型、采购链接、备注。"""

    __tablename__ = "suppliers"

    id = db.Column(db.Integer, primary_key=True)
    name = db.Column(db.String(128), nullable=False, index=True)
    product_types = db.Column(db.String(255), default="")
    link = db.Column(db.String(512), default="")
    note = db.Column(db.Text, default="")
    archived = db.Column(db.Boolean, default=False, nullable=False)
    created_by = db.Column(db.String(64), default="")
    updated_by = db.Column(db.String(64), default="")
    created_at = db.Column(db.DateTime, default=now, index=True)
    updated_at = db.Column(db.DateTime, default=now, onupdate=now)

    def type_list(self) -> list[str]:
        raw = (self.product_types or "").replace("，", ",").replace("、", ",")
        return [item.strip() for item in raw.split(",") if item.strip()]

    def to_dict(self) -> dict:
        return {
            "id": self.id,
            "name": self.name or "",
            "productTypes": self.product_types or "",
            "types": self.type_list(),
            "link": self.link or "",
            "note": self.note or "",
            "archived": bool(self.archived),
            "createdBy": self.created_by or "",
            "updatedBy": self.updated_by or "",
            "createdAt": self.created_at.strftime("%Y-%m-%d %H:%M:%S") if self.created_at else "",
            "updatedAt": self.updated_at.strftime("%Y-%m-%d %H:%M:%S") if self.updated_at else "",
        }


class AiAccessCode(db.Model):
    """第三方 AI 调用授权码（归属于某个用户，可新增 / 删除）。"""

    __tablename__ = "ai_access_codes"

    id = db.Column(db.Integer, primary_key=True)
    user_id = db.Column(db.Integer, nullable=False, index=True)
    label = db.Column(db.String(64), default="")
    code = db.Column(db.String(64), unique=True, nullable=False, index=True)
    created_at = db.Column(db.DateTime, default=now, index=True)
    last_used_at = db.Column(db.DateTime)

    def to_dict(self) -> dict:
        return {
            "id": self.id,
            "label": self.label or "未命名授权码",
            "code": self.code,
            "createdAt": self.created_at.strftime("%Y-%m-%d %H:%M:%S") if self.created_at else "",
            "lastUsedAt": self.last_used_at.strftime("%Y-%m-%d %H:%M:%S") if self.last_used_at else "",
        }
