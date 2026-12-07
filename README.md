# ELEM·库 · 元器件库存管理系统

> 面向电子工程师与小型研发团队的元器件库存 / 料盒 / BOM 协同管理系统：云端 Web + 安卓 App，一套后端，多端协同。

[简体中文](README.md) | [English](README.en.md)

[![License](https://img.shields.io/badge/license-MIT-22d3c8.svg)](LICENSE)
[![Python](https://img.shields.io/badge/Python-3.10%2B-3776AB.svg?logo=python&logoColor=white)](https://www.python.org/)
[![Flask](https://img.shields.io/badge/Flask-3.x-000000.svg?logo=flask&logoColor=white)](https://flask.palletsprojects.com/)
[![SQLite](https://img.shields.io/badge/SQLite-ready-003B57.svg?logo=sqlite&logoColor=white)](https://www.sqlite.org/)
[![MariaDB](https://img.shields.io/badge/MariaDB-supported-003545.svg?logo=mariadb&logoColor=white)](https://mariadb.org/)
[![Android](https://img.shields.io/badge/Android-7.0%2B-3DDC84.svg?logo=android&logoColor=white)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-1.9%2B-7F52FF.svg?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Docker](https://img.shields.io/badge/Docker-ready-2496ED.svg?logo=docker&logoColor=white)](https://www.docker.com/)
[![Release](https://img.shields.io/github/v/release/maituruze/elem-inventory?color=22d3c8&label=release)](https://github.com/maituruze/elem-inventory/releases)

> GitHub：`https://github.com/maituruze/elem-inventory` ｜ Gitee：`https://gitee.com/Mai_Tu/elem-inventory`

---

## 目录

- [功能特性](#features)
- [界面预览](#screenshots)
- [技术架构](#architecture)
- [目录结构](#structure)
- [快速开始](#quickstart)
  - [方式一：Docker（推荐体验）](#quickstart-docker)
  - [方式二：本地开发](#quickstart-local)
  - [方式三：服务器一键部署](#quickstart-server)
  - [安卓 App](#quickstart-android)
- [APK 发布签名（重要）](#signing)
- [首次使用需配置](#config)
- [演示数据](#demo-data)
- [AI 开放接口](#ai-api)
- [文档](#docs)
- [安全说明](#security)
- [参与贡献](#contributing)
- [许可证](#license)

---

<a id="features"></a>

## 功能特性

**库存与料盒**
- 元器件档案：型号、封装、位号、分类、库存、安全库存、单价、库位、供应商、备注
- 料盒管理：按库位归集、盒内元件查看、批量放入/移出、二维码标签（A4 批量打印）
- 扫码/手输料盒码快速定位；出入库流水完整留痕，支持按用户筛选
- 库存预警：低库存 / 缺货一目了然；分类库存分布与价值统计

**BOM 与采购**
- 导入 PCB BOM / 商家采购表（Excel），自动识别 Test-Point
- BOM ↔ 库存对比、BOM ↔ 采购表核对、需采购清单导出
- 型号配对（别名）机制，兼容不同命名习惯；支持确认扣库与采购入库

**供应商**
- 供应商名录：名称、主要商品类型、采购链接（可点击）、备注
- 搜索 / 按商品类型筛选；管理员可编辑、归档、恢复

**账号与系统**
- 邮箱验证码注册、管理员审批、角色权限（admin / user）
- 邮箱换绑、密码重置；深色 / 亮色主题切换
- 管理员库存回溯：每日 00:00 自动快照、手动快照、一键恢复
- APK 在线升级：管理员上传版本，App 内检查和下载安装
- AI 开放接口：用户可创建/删除授权码，供第三方 AI 调用只读与受限写接口

---

<a id="screenshots"></a>

## 界面预览

| 仪表盘 | 元器件库 |
|---|---|
| ![仪表盘](docs/images/dashboard.jpg) | ![元器件库](docs/images/inventory.jpg) |

| 料盒布局 | BOM 管理 |
|---|---|
| ![料盒布局](docs/images/boxes.jpg) | ![BOM 管理](docs/images/bom.jpg) |

| 供应商管理 | 设置 / AI 授权码 |
|---|---|
| ![供应商](docs/images/suppliers.jpg) | ![设置](docs/images/settings.jpg) |

| 登录页 | 亮色主题 |
|---|---|
| ![登录](docs/images/login.jpg) | ![亮色主题](docs/images/light-theme.jpg) |

---

<a id="architecture"></a>

## 技术架构

```mermaid
flowchart LR
    A[浏览器 Web] -->|HTTPS /api| C[Nginx]
    B[安卓 App] -->|HTTPS /api| C
    C --> D[Flask + Gunicorn]
    D --> E[(SQLite / MariaDB)]
    D --> F[二维码 / Excel / 快照]
    D --> G[SMTP 邮箱验证码]
```

| 模块 | 技术栈 |
|---|---|
| 云端后端 | Python 3.10+、Flask 3、SQLAlchemy、PyJWT、openpyxl、qrcode |
| 云端前端 | 原生 HTML / CSS / JavaScript（无前端构建步骤） |
| 安卓端 | Kotlin、AndroidX、Material Components、OkHttp、ZXing |
| 部署 | Gunicorn + Nginx / systemd / Docker Compose |

---

<a id="structure"></a>

## 目录结构

```
elem-inventory/
├── cloud/
│   ├── back_end/            # Flask 后端（API、模型、定时快照、AI 接口）
│   └── front_end/           # 原生前端（index.html / css / js）
├── android/                 # 安卓工程（Gradle）
├── deploy/
│   ├── install.sh           # 一键安装（依赖检查 + venv + systemd + Nginx）
│   ├── update.sh            # 更新并重启
│   ├── gunicorn.conf.py
│   ├── elem-inventory.service
│   └── nginx.conf
├── scripts/
│   ├── dev.sh               # 本地开发启动
│   ├── build_apk.sh         # 安卓构建（检查 JDK / SDK）
│   └── seed_demo.py         # 演示数据
├── docs/
│   ├── API.md               # 接口文档
│   ├── DEPLOY.md            # 部署指南
│   ├── ANDROID.md           # 安卓构建说明
│   └── images/              # 截图
├── Dockerfile
├── docker-compose.yml
├── LICENSE
└── README.md
```

---

<a id="quickstart"></a>

## 快速开始

<a id="quickstart-docker"></a>

### 方式一：Docker（推荐体验）

```bash
git clone https://github.com/maituruze/elem-inventory.git
cd elem-inventory

cp cloud/back_end/.env.example cloud/back_end/.env
# 按需修改 SECRET_KEY / JWT_SECRET / ADMIN_PASSWORD

docker compose up -d --build
```

打开 `http://127.0.0.1:5004/`，使用 `.env` 中的管理员账号登录。

<a id="quickstart-local"></a>

### 方式二：本地开发

```bash
cd elem-inventory
bash scripts/dev.sh --seed      # 自动建 venv、装依赖、生成 .env、写入演示数据
```

访问 `http://127.0.0.1:5004/`。

<a id="quickstart-server"></a>

### 方式三：服务器一键部署

```bash
sudo bash deploy/install.sh 你的域名.com
```

脚本会自动检查并安装缺失依赖（Python / venv / Nginx / curl / git）、生成随机密钥与管理员密码、初始化数据库、配置 systemd 与 Nginx。详见 [部署指南](docs/DEPLOY.md)。

<a id="quickstart-android"></a>

### 安卓 App

```bash
API_BASE_URL=https://your-domain.com/api/ bash scripts/build_apk.sh
```

产物：`android/app/build/outputs/apk/debug/app-debug.apk`。详见 [安卓构建说明](docs/ANDROID.md)。

也可以直接下载 [Releases](https://github.com/maituruze/elem-inventory/releases) 中已签名的 APK：安装后先在登录页底部点击「服务器：…」，填入自己的后端地址（如 `https://example.com/api/`），保存后即可用管理员账号登录。App 内同样支持「设置 → 检查更新」在线升级。

---

<a id="signing"></a>

## APK 发布签名（重要）

正式版 APK 打包所需的密钥信息如下，请按本地实际情况填写，**不要提交到公开仓库**：

| 项目 | 说明 |
|---|---|
| 密钥文件 | `android/release_keystore`（项目内相对路径，已加入 `.gitignore`） |
| 密钥别名 | `key0` |
| 密钥库密码 / 密钥口令 | 不写入公开 README；本机实际值见本地私有文档 `docs/SIGNING.local.md`（该文件已被忽略） |
| 本机绝对路径 | `d:/Company_Code_Development/元器件库存管理项目/开源版/android/release_keystore`（见本地私有文档） |

新环境打包时，复制 [docs/SIGNING.example.md](docs/SIGNING.example.md) 为 `docs/SIGNING.local.md` 并填入自己的密钥信息，然后执行：

```bash
cd android
export ELEM_STORE_FILE=/绝对路径/release_keystore
export ELEM_STORE_PASSWORD='你的密钥库密码'
export ELEM_KEY_ALIAS=key0
export ELEM_KEY_PASSWORD='你的密钥口令'
./gradlew assembleRelease
```

产物：`android/app/build/outputs/apk/release/app-release.apk`

> 安全提示：`release_keystore`、`SIGNING.local.md`、任何密码都不得提交或公开；开源使用者请使用自己生成的 keystore，不要复用作者的签名密钥。

---

<a id="config"></a>

## 首次使用需配置

后端配置位于 `cloud/back_end/.env`（由 `.env.example` 复制）：

| 配置项 | 是否必填 | 说明 |
|---|---|---|
| `SECRET_KEY` | ✅ | Flask 密钥，建议 `openssl rand -hex 32` |
| `JWT_SECRET` | ✅ | JWT 签名密钥，建议随机 32 字节以上 |
| `ADMIN_USERNAME` / `ADMIN_PASSWORD` | ✅ | 首次启动自动创建的管理员（仅 users 表为空时生效），登录后请立即修改 |
| `DATABASE_URL` | 可选 | 默认 SQLite；使用 MariaDB/MySQL 时填写连接串 |
| `EMAIL_SENDER` / `EMAIL_PASSWORD` | 可选 | 邮箱验证码发件账号；不配置则注册/找回密码不可用（仍可用管理员创建账号） |
| `EMAIL_SMTP_HOST` / `EMAIL_SMTP_PORT` | 可选 | 默认 `smtp.qq.com:465` |
| `FRONTEND_DIR` | 可选 | 默认 `../front_end` |

安卓端构建参数：

| 参数 | 说明 |
|---|---|
| `API_BASE_URL` | 后端地址，必须以 `/api/` 结尾，如 `https://example.com/api/` |

> 安全提示：不要提交 `.env`、数据库文件、签名密钥；生产环境务必配置 HTTPS，并修改默认管理员密码。

---

<a id="demo-data"></a>

## 演示数据

```bash
python scripts/seed_demo.py        # 写入演示元器件 / 料盒 / 供应商（幂等）
```

默认写入 `cloud/back_end/data/element.db`；也可用 `DATA_DIR=/path/to/data` 指定目录。

---

<a id="ai-api"></a>

## AI 开放接口

### 模块定位与用途（预留）

- **设计目的**：该模块为适配未来技术趋势预留，作为可扩展的开放接口层，便于在不改动核心库存逻辑的前提下接入外部智能应用。
- **当前用途**：提供授权码管理、能力清单与受控读写接口，供第三方 AI 完成连通性测试、数据查询与有限操作。
- **后续规划**：可用于对接 AI 绘图板等相关功能的测试与集成，例如由 AI 读取元器件、料盒与库存数据，辅助完成布局规划、标注或绘图类任务。
- **安全边界**：未在 `capabilities` 中列出的能力默认禁止；授权码可随时删除；所有写操作按授权码所属账号记入流水。

用户可在「设置与权限 → AI 授权码」创建或删除授权码，第三方 AI 使用以下任一方式鉴权：

```bash
# 方式一：请求头
curl -H "X-AI-Code: ai_xxx" https://your-domain.com/api/ai/capabilities

# 方式二：查询参数（适合只能直接访问 URL 的工具）
https://your-domain.com/api/ai/capabilities?code=ai_xxx
```

`/api/ai/capabilities` 会返回：

- `read`：可查询的接口（统计、元器件、料盒、供应商、流水）
- `write`：受限写接口（出入库、料盒放入/移出、新增料盒/供应商、管理员新增/编辑元器件）
- `forbidden`：明确禁止的操作（用户管理、APK 管理、快照回溯、删除归档等）
- `notes`：调用约定与安全提示

完整接口见 [API 文档](docs/API.md)。

---

<a id="docs"></a>

## 文档

- [API 接口文档](docs/API.md)
- [云端部署指南](docs/DEPLOY.md)
- [安卓端构建说明](docs/ANDROID.md)
- [APK 签名配置模板](docs/SIGNING.example.md)

---

<a id="security"></a>

## 安全说明

- 本仓库不包含任何真实域名、邮箱密码、签名文件或生产数据；
- `android/release_keystore` 与 `docs/SIGNING.local.md` 已在 `.gitignore` 中忽略，请勿取消忽略或提交；
- 首次部署请更换随机密钥与管理员密码，并开启 HTTPS；
- 授权码等同账号身份，请勿公开；不再使用时请及时删除；
- 建议定期备份数据库，并开启管理员库存快照。

---

<a id="contributing"></a>

## 参与贡献

欢迎 Issue / PR：请先说明使用场景与复现步骤，保持提交信息清晰；涉及接口变更时同步更新 `docs/API.md`。

---

<a id="license"></a>

## 许可证

[MIT](LICENSE) © 2026 ELEM·库 Contributors
