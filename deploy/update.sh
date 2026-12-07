#!/usr/bin/env bash
# 更新已部署的 ELEM·库（git pull + 依赖 + 重启）
set -euo pipefail

APP_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
info() { printf '\033[36m[ELEM]\033[0m %s\n' "$*"; }
fail() { printf '\033[31m[ELEM]\033[0m %s\n' "$*" >&2; exit 1; }

[[ "$(id -u)" -eq 0 ]] || fail "请使用 sudo 运行"

if [[ -d "$APP_DIR/.git" ]]; then
  info "拉取最新代码..."
  cd "$APP_DIR"
  git pull --ff-only
fi

info "更新 Python 依赖..."
"$APP_DIR/.venv/bin/pip" install -r "$APP_DIR/cloud/back_end/requirements.txt"

info "重启服务..."
systemctl restart elem-inventory
sleep 2
systemctl is-active --quiet elem-inventory || fail "服务启动失败，请查看 journalctl -u elem-inventory -n 80"

curl -fsS http://127.0.0.1:5004/api/health >/dev/null && info "更新完成，健康检查通过" || fail "健康检查失败"
