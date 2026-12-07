# 部署指南（云端）

支持三种方式：一键脚本、手动部署、Docker。

---

## 1. 环境要求

| 项目 | 建议版本 |
|---|---|
| Linux | Debian 11+ / Ubuntu 20.04+（RHEL 系亦可） |
| Python | 3.10+ |
| Nginx | 1.18+（可选，用于静态资源与 HTTPS） |
| 数据库 | SQLite（默认，零配置）或 MariaDB/MySQL 8 |
| 系统内存 | ≥ 512 MB |

---

## 2. 一键安装（推荐）

```bash
git clone <你的仓库地址> elem-inventory
cd elem-inventory
sudo bash deploy/install.sh            # Nginx 80 端口，server_name _
# 或指定域名：
sudo bash deploy/install.sh example.com
```

脚本会：

1. 检查 `python3 / venv / pip / nginx / curl / git`，缺失时通过 `apt-get`（或 `dnf/yum`）自动安装；
2. 创建 `.venv` 并安装 `cloud/back_end/requirements.txt`；
3. 首次生成 `cloud/back_end/.env`，自动写入随机 `SECRET_KEY`、`JWT_SECRET` 和随机管理员密码（结束时会打印）；
4. 初始化数据库（默认 SQLite：`cloud/back_end/data/element.db`）；
5. 写入并启动 `systemd` 服务 `elem-inventory`；
6. 生成 Nginx 配置并 reload；
7. 健康检查 `/api/health`。

常用环境变量：

```bash
SERVICE_USER=www-data sudo bash deploy/install.sh   # 指定运行用户
SKIP_NGINX=1 sudo bash deploy/install.sh            # 只装后端
```

> 如果使用非 root 用户运行，请确保该用户对 `cloud/back_end/data`、`logs/` 有写权限。

---

## 3. 手动部署

```bash
# 1) 虚拟环境
python3 -m venv .venv
.venv/bin/pip install -r cloud/back_end/requirements.txt

# 2) 配置
cp cloud/back_end/.env.example cloud/back_end/.env
vi cloud/back_end/.env

# 3) 初始化数据库
cd cloud/back_end && ../../.venv/bin/python -c "from app import app"

# 4) 启动（开发）
../../.venv/bin/python app.py

# 5) 生产（gunicorn）
../../.venv/bin/gunicorn -c ../../deploy/gunicorn.conf.py wsgi:app
```

systemd 单元模板见 `deploy/elem-inventory.service`（把 `__APP_DIR__`、`__SERVICE_USER__` 替换为实际值），Nginx 模板见 `deploy/nginx.conf`。

---

## 4. Docker（一条命令）

```bash
cp cloud/back_end/.env.example cloud/back_end/.env
# 编辑 .env，至少修改 SECRET_KEY / JWT_SECRET / ADMIN_PASSWORD
docker compose up -d --build
```

- 访问：`http://服务器IP:5004/`
- 数据持久化：`./data` 挂载到容器 `/data`
- 查看日志：`docker compose logs -f`
- 升级：`git pull && docker compose up -d --build`

> 生产环境建议在 Docker 前置 Nginx 反向代理并配置 HTTPS。

---

## 5. 首次使用必须配置

编辑 `cloud/back_end/.env`：

| 变量 | 必填 | 说明 |
|---|---|---|
| `SECRET_KEY` | 是 | Flask 会话密钥，≥32 位随机串 |
| `JWT_SECRET` | 是 | JWT 签名密钥，≥32 位随机串 |
| `ADMIN_USERNAME` | 是 | 首个管理员用户名（仅 users 表为空时生效） |
| `ADMIN_PASSWORD` | 是 | 首个管理员密码，登录后请立即修改 |
| `DATABASE_URL` | 否 | 默认 SQLite；用 MariaDB 时填写 `mysql+pymysql://...` |
| `EMAIL_SENDER` / `EMAIL_PASSWORD` | 否 | 邮箱验证码发件账号；不配置则无法注册/找回密码 |
| `EMAIL_SMTP_HOST` / `EMAIL_SMTP_PORT` | 否 | 默认 `smtp.qq.com:465` |
| `FRONTEND_DIR` | 否 | 默认 `../front_end`，Nginx 托管时可不管 |

生成随机密钥：

```bash
openssl rand -hex 32
```

---

## 6. HTTPS

```bash
sudo apt-get install -y certbot python3-certbot-nginx
sudo certbot --nginx -d example.com
sudo systemctl reload nginx
```

证书自动续期由 `certbot.timer` 负责，可用 `sudo certbot renew --dry-run` 验证。

---

## 7. 升级与备份

```bash
# 升级
cd elem-inventory
sudo bash deploy/update.sh

# 备份（SQLite）
cp cloud/back_end/data/element.db backup-$(date +%F).db

# 备份（MariaDB）
mysqldump -u root -p elem_inventory > backup-$(date +%F).sql
```

签到/回溯：管理员可在「设置与权限 → 库存回溯」查看每日快照并恢复。

---

## 8. 排错

| 现象 | 排查 |
|---|---|
| 502 / 页面打不开 | `systemctl status elem-inventory`、`journalctl -u elem-inventory -n 100` |
| 前端 404 | 确认 Nginx 的 `root` 指向 `cloud/front_end`，并已 `nginx -t && systemctl reload nginx` |
| 登录 500 | 查看 `logs/error.log`，确认 `.env` 中密钥已配置 |
| 验证码发不出 | 检查 `EMAIL_SENDER / EMAIL_PASSWORD`；QQ 邮箱需使用「授权码」而非登录密码 |
| 安卓连不上 | 手机能访问 `https://你的域名/api/health`；Android 构建时 `API_BASE_URL` 需以 `/api/` 结尾 |
