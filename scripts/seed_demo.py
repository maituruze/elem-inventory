"""写入演示数据：元器件、料盒、供应商（幂等，可重复执行）。

用法：
    python scripts/seed_demo.py
    # 或指定数据目录（默认 cloud/back_end/data）
    DATA_DIR=/tmp/elem-demo python scripts/seed_demo.py
"""

from __future__ import annotations

import os
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BACK_DIR = ROOT / "cloud" / "back_end"
sys.path.insert(0, str(BACK_DIR))
os.environ.setdefault("DATA_DIR", str(BACK_DIR / "data"))

from app import app  # noqa: E402
from models import Bin, Part, Supplier, db  # noqa: E402
from services import build_part_key  # noqa: E402

BINS = [
    ("A-01-01", "电阻收纳盒"),
    ("A-02-01", "电容收纳盒"),
    ("B-01-01", "芯片收纳盒"),
    ("B-02-01", "连接器与模块"),
]

SUPPLIERS = [
    ("芯联电子", "电阻, 电容, 连接器", "https://example.com/xinlian", "常用国产料，交期 3 天"),
    ("华中元件", "芯片, 电源管理", "https://example.com/huazhong", "进口料为主，支持小批量"),
    ("捷配科技", "PCB, 传感器", "https://example.com/jiepei", "打样与元器件一站式"),
]

PARTS = [
    # comment, footprint, category, stock, safety, price, location, supplier, note
    ("10K", "0603", "电阻", 120, 50, 0.01, "A-01-01", "芯联电子", "上拉/下拉常用"),
    ("4.7K", "0603", "电阻", 30, 50, 0.01, "A-01-01", "芯联电子", "I2C 上拉"),
    ("100R", "0402", "电阻", 0, 100, 0.01, "A-01-01", "芯联电子", "限流电阻"),
    ("1M", "0805", "电阻", 80, 20, 0.02, "A-01-01", "芯联电子", ""),
    ("100nF", "0603", "电容", 200, 100, 0.02, "A-02-01", "芯联电子", "去耦电容"),
    ("10uF", "0805", "电容", 45, 50, 0.06, "A-02-01", "芯联电子", "电源滤波"),
    ("22uF", "1206", "电容", 0, 30, 0.12, "A-02-01", "芯联电子", ""),
    ("1nF", "0603", "电容", 60, 30, 0.02, "A-02-01", "芯联电子", ""),
    ("STM32F103C8T6", "LQFP48", "芯片", 5, 2, 9.8, "B-01-01", "华中元件", "主控 MCU"),
    ("AMS1117-3.3", "SOT-223", "芯片", 18, 10, 0.45, "B-01-01", "华中元件", "3.3V LDO"),
    ("NE555", "SOP-8", "芯片", 0, 5, 0.35, "B-01-01", "华中元件", "定时器"),
    ("CH340C", "SOP-16", "芯片", 6, 3, 1.6, "B-01-01", "华中元件", "USB 转串口"),
    ("XH2.54-4P", "插件", "连接器", 40, 20, 0.15, "B-02-01", "芯联电子", "电源接口"),
    ("TYPE-C-16P", "SMD", "连接器", 12, 10, 0.5, "B-02-01", "芯联电子", ""),
    ("MPU6050", "QFN24", "传感器", 3, 2, 6.5, "B-02-01", "捷配科技", "六轴姿态"),
    ("DHT11", "插件", "传感器", 0, 2, 4.2, "B-02-01", "捷配科技", "温湿度"),
    ("LM2596", "TO-263", "电源管理", 7, 5, 1.2, "B-02-01", "华中元件", "降压模块"),
    ("TP4056", "SOP-8", "电源管理", 25, 10, 0.6, "B-02-01", "华中元件", "锂电池充电"),
    ("LED-RED", "0805", "光电器件", 150, 50, 0.03, "B-02-01", "芯联电子", "指示"),
    ("LED-GREEN", "0805", "光电器件", 90, 50, 0.03, "B-02-01", "芯联电子", "指示"),
]


def main() -> None:
    with app.app_context():
        created_bins = 0
        for code, name in BINS:
            if Bin.query.filter_by(code=code).first() is None:
                db.session.add(Bin(code=code, name=name, note="演示数据"))
                created_bins += 1

        created_suppliers = 0
        for name, types, link, note in SUPPLIERS:
            if Supplier.query.filter_by(name=name).first() is None:
                db.session.add(
                    Supplier(
                        name=name,
                        product_types=types,
                        link=link,
                        note=note,
                        created_by="demo",
                        updated_by="demo",
                    )
                )
                created_suppliers += 1

        created_parts = 0
        for comment, footprint, category, stock, safety, price, location, supplier, note in PARTS:
            part_key = build_part_key(comment, footprint)
            if Part.query.filter_by(part_key=part_key).first() is not None:
                continue
            db.session.add(
                Part(
                    part_key=part_key,
                    comment=comment,
                    footprint=footprint,
                    category=category,
                    stock=stock,
                    safety_stock=safety,
                    unit_price=price,
                    location=location,
                    supplier=supplier,
                    note=note,
                )
            )
            created_parts += 1

        db.session.commit()
        print(
            f"演示数据已写入：料盒 +{created_bins}，供应商 +{created_suppliers}，元器件 +{created_parts}"
        )


if __name__ == "__main__":
    main()
