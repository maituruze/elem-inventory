#!/usr/bin/env bash
# 本地开发启动脚本：自动检查依赖、创建虚拟环境、准备 .env 并启动 Flask
#
# 用法：
#   bash scripts/dev.sh            # 启动开发服务 http://127.0.0.1:5004
#   bash scripts/dev.sh --seed     # 先写入演示数据再启动
set -euo pipefail

APP_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BACK_DIR="$APP_DIR/cloud/back_end"
VENV_DIR="$APP_DIR/.venv"
info() { printf '\033[36m[ELEM]\033[0m %s\n' "$*"; }
fail() { printf '\033[31m[ELEM]\033[0m %s\n' "$*" >&2; exit 1; }

need() { command -v "$1" >/dev/null 2>&1 || fail "缺少 $1，请先安装（例如：sudo apt-get install -y $2）"; }
need python3 python3
python3 -c "import venv" >/dev/null 2>&1 || fail "缺少 venv 模块，请安装 python3-venv"

if [[ ! -x "$VENV_DIR/bin/python" ]]; then
  info "创建虚拟环境 .venv ..."
  python3 -m venv "$VENV_DIR"
fi

info "安装/校验 Python 依赖..."
"$VENV_DIR/bin/pip" install -q --upgrade pip
"$VENV_DIR/bin/pip" install -q -r "$BACK_DIR/requirements.txt"

if [[ ! -f "$BACK_DIR/.env" ]]; then
  info "生成 cloud/back_end/.env（开发默认值，生产请修改密钥）"
  cp "$BACK_DIR/.env.example" "$BACK_DIR/.env"
  "$VENV_DIR/bin/python" - "$BACK_DIR/.env" <<'PY'
import secrets
import sys
from pathlib import Path
path = Path(sys.argv[1])
text = path.read_text(encoding="utf-8")
text = text.replace("SECRET_KEY=change-me-to-a-random-32-byte-string", f"SECRET_KEY={secrets.token_hex(32)}")
text = text.replace("JWT_SECRET=change-me-to-another-random-32-byte-string", f"JWT_SECRET={secrets.token_hex(32)}")
path.write_text(text, encoding="utf-8")
PY
fi

if [[ "${1:-}" == "--seed" ]]; then
  info "写入演示数据..."
  "$VENV_DIR/bin/python" "$APP_DIR/scripts/seed_demo.py"
fi

info "启动开发服务：http://127.0.0.1:5004 （Ctrl+C 停止）"
cd "$BACK_DIR"
exec "$VENV_DIR/bin/python" app.py
