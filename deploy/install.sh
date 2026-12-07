#!/usr/bin/env bash
# ELEM·库 云端一键安装 / 部署脚本（Debian / Ubuntu 优先，兼容 RHEL 系）
#
# 用法：
#   sudo bash deploy/install.sh                # 仅后端 + Nginx（80 端口，server_name _）
#   sudo bash deploy/install.sh example.com    # 指定域名
#
# 可选环境变量：
#   SERVICE_USER=www-data   # 运行服务的系统用户，默认当前 sudo 用户
#   SKIP_NGINX=1            # 只装后端，不配置 Nginx
set -euo pipefail

APP_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BACK_DIR="$APP_DIR/cloud/back_end"
VENV_DIR="$APP_DIR/.venv"
ENV_FILE="$BACK_DIR/.env"
SERVICE_USER="${SERVICE_USER:-${SUDO_USER:-root}}"
DOMAIN="${1:-}"
SKIP_NGINX="${SKIP_NGINX:-0}"

info() { printf '\033[36m[ELEM]\033[0m %s\n' "$*"; }
warn() { printf '\033[33m[ELEM]\033[0m %s\n' "$*"; }
fail() { printf '\033[31m[ELEM]\033[0m %s\n' "$*" >&2; exit 1; }

have() { command -v "$1" >/dev/null 2>&1; }

if [[ "$(id -u)" -ne 0 ]]; then
  fail "请使用 root 或 sudo 运行：sudo bash deploy/install.sh"
fi

# ---------- 1. 依赖检查与自动安装 ----------
info "[1/8] 检查系统依赖..."
MISSING=()
for bin in python3 curl git nginx; do
  have "$bin" || MISSING+=("$bin")
done
have python3 || true
if have python3; then
  python3 -c "import venv" >/dev/null 2>&1 || MISSING+=("python3-venv")
  python3 -m pip --version >/dev/null 2>&1 || MISSING+=("python3-pip")
fi

if [[ ${#MISSING[@]} -gt 0 ]]; then
  warn "缺少依赖：${MISSING[*]}"
  if have apt-get; then
    info "使用 apt-get 安装缺失依赖..."
    apt-get update -y
    # 把命令名映射为包名
    PKGS=()
    for item in "${MISSING[@]}"; do
      case "$item" in
        nginx) PKGS+=("nginx") ;;
        python3) PKGS+=("python3") ;;
        curl) PKGS+=("curl") ;;
        git) PKGS+=("git") ;;
        python3-venv) PKGS+=("python3-venv") ;;
        python3-pip) PKGS+=("python3-pip") ;;
      esac
    done
    apt-get install -y --no-install-recommends "${PKGS[@]}"
  elif have dnf; then
    info "使用 dnf 安装缺失依赖..."
    dnf install -y python3 python3-pip curl git nginx
  elif have yum; then
    info "使用 yum 安装缺失依赖..."
    yum install -y python3 python3-pip curl git nginx
  else
    fail "未识别的包管理器，请手动安装：${MISSING[*]}"
  fi
else
  info "系统依赖已满足"
fi

# ---------- 2. Python 虚拟环境 ----------
info "[2/8] 准备 Python 虚拟环境..."
[[ -x "$VENV_DIR/bin/python" ]] || python3 -m venv "$VENV_DIR"
"$VENV_DIR/bin/python" -m pip install --upgrade pip >/dev/null
"$VENV_DIR/bin/pip" install -r "$BACK_DIR/requirements.txt"

# ---------- 3. 生成 .env（首次） ----------
info "[3/8] 检查环境变量配置..."
NEW_ADMIN_PASSWORD=""
if [[ ! -f "$ENV_FILE" ]]; then
  cp "$BACK_DIR/.env.example" "$ENV_FILE"
  NEW_ADMIN_PASSWORD="$("$VENV_DIR/bin/python" - "$ENV_FILE" <<'PY'
import secrets
import string
import sys
from pathlib import Path

path = Path(sys.argv[1])
text = path.read_text(encoding="utf-8")
secret_key = secrets.token_hex(32)
jwt_secret = secrets.token_hex(32)
admin_password = "".join(secrets.choice(string.ascii_letters + string.digits) for _ in range(14))
text = text.replace("SECRET_KEY=change-me-to-a-random-32-byte-string", f"SECRET_KEY={secret_key}")
text = text.replace("JWT_SECRET=change-me-to-another-random-32-byte-string", f"JWT_SECRET={jwt_secret}")
text = text.replace("ADMIN_PASSWORD=admin123", f"ADMIN_PASSWORD={admin_password}")
path.write_text(text, encoding="utf-8")
print(admin_password)
PY
)"
  chmod 600 "$ENV_FILE"
  info "已生成 $ENV_FILE（含随机密钥与管理员密码）"
else
  warn "已存在 $ENV_FILE，保持原配置不变"
fi

# ---------- 4. 初始化数据库 ----------
info "[4/8] 初始化数据库（SQLite 默认，零额外依赖）..."
(cd "$BACK_DIR" && "$VENV_DIR/bin/python" -c "from app import app; print('数据库已就绪')")

mkdir -p "$BACK_DIR/data" "$APP_DIR/logs"
chown -R "$SERVICE_USER":"$SERVICE_USER" "$BACK_DIR/data" "$APP_DIR/logs" 2>/dev/null || true
chmod 600 "$ENV_FILE" 2>/dev/null || true

# ---------- 5. systemd ----------
info "[5/8] 写入 systemd 服务..."
SERVICE_FILE=/etc/systemd/system/elem-inventory.service
"$VENV_DIR/bin/python" - "$APP_DIR/deploy/elem-inventory.service" "$SERVICE_FILE" "$APP_DIR" "$SERVICE_USER" <<'PY'
import sys
from pathlib import Path

src, dst, app_dir, service_user = sys.argv[1:5]
text = Path(src).read_text(encoding="utf-8")
text = text.replace("__APP_DIR__", app_dir).replace("__SERVICE_USER__", service_user)
Path(dst).write_text(text, encoding="utf-8")
PY
systemctl daemon-reload
systemctl enable elem-inventory >/dev/null
systemctl restart elem-inventory
sleep 2
systemctl is-active --quiet elem-inventory || fail "服务启动失败，请查看：journalctl -u elem-inventory -n 80"
info "后端已启动：127.0.0.1:5004"

# ---------- 6. Nginx ----------
if [[ "$SKIP_NGINX" != "1" ]]; then
  info "[6/8] 配置 Nginx..."
  NGINX_CONF=/etc/nginx/conf.d/elem-inventory.conf
  [[ -f "$NGINX_CONF" ]] && cp "$NGINX_CONF" "$NGINX_CONF.bak.$(date +%s)"
  SERVER_NAME="${DOMAIN:-_}"
  "$VENV_DIR/bin/python" - "$APP_DIR/deploy/nginx.conf" "$NGINX_CONF" "$APP_DIR" "$SERVER_NAME" <<'PY'
import sys
from pathlib import Path

src, dst, app_dir, server_name = sys.argv[1:5]
text = Path(src).read_text(encoding="utf-8")
text = text.replace("__APP_DIR__", app_dir).replace("__DOMAIN__", server_name)
Path(dst).write_text(text, encoding="utf-8")
PY
  nginx -t
  systemctl reload nginx
  info "Nginx 已加载配置（server_name: $SERVER_NAME）"
  if [[ -n "$DOMAIN" ]]; then
    warn "如需 HTTPS：sudo apt-get install -y certbot python3-certbot-nginx && sudo certbot --nginx -d $DOMAIN"
  fi
else
  info "[6/8] 已跳过 Nginx 配置（SKIP_NGINX=1）"
fi

# ---------- 7. 健康检查 ----------
info "[7/8] 健康检查..."
for _ in $(seq 1 20); do
  if curl -fsS "http://127.0.0.1:5004/api/health" >/dev/null 2>&1; then
    info "后端健康检查通过"
    break
  fi
  sleep 1
done
curl -fsS "http://127.0.0.1:5004/api/health" >/dev/null 2>&1 || warn "健康检查未通过，请查看日志：journalctl -u elem-inventory -n 80"

# ---------- 8. 完成提示 ----------
info "[8/8] 安装完成"
echo
echo "==================== 部署信息 ===================="
if [[ -n "$DOMAIN" ]]; then
  echo "访问地址：http://$DOMAIN/"
else
  echo "访问地址：http://<服务器IP>/ （Nginx 80 端口）"
fi
echo "管理员账号：$(grep -E '^ADMIN_USERNAME=' "$ENV_FILE" | cut -d= -f2)"
if [[ -n "$NEW_ADMIN_PASSWORD" ]]; then
  echo "管理员密码：$NEW_ADMIN_PASSWORD"
else
  echo "管理员密码：见 $ENV_FILE 中 ADMIN_PASSWORD（如曾修改请使用修改后的密码）"
fi
echo "接口健康检查：http://127.0.0.1:5004/api/health"
echo "环境变量文件：$ENV_FILE"
echo "服务管理：systemctl status|restart elem-inventory"
echo "日志查看：journalctl -u elem-inventory -f  或  $APP_DIR/logs/"
echo "================================================="
echo
warn "请登录后立即修改管理员密码，并在 .env 中配置 EMAIL_SENDER / EMAIL_PASSWORD 以启用邮箱验证码。"
