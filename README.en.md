# ELEM·库 · Component Inventory Management

> An inventory / bin / BOM collaboration system for electronics engineers and small R&D teams: cloud web app + Android app sharing one backend.

[English](README.en.md) | [简体中文](README.md)

[![License](https://img.shields.io/badge/license-MIT-22d3c8.svg)](LICENSE)
[![Python](https://img.shields.io/badge/Python-3.10%2B-3776AB.svg?logo=python&logoColor=white)](https://www.python.org/)
[![Flask](https://img.shields.io/badge/Flask-3.x-000000.svg?logo=flask&logoColor=white)](https://flask.palletsprojects.com/)
[![SQLite](https://img.shields.io/badge/SQLite-ready-003B57.svg?logo=sqlite&logoColor=white)](https://www.sqlite.org/)
[![MariaDB](https://img.shields.io/badge/MariaDB-supported-003545.svg?logo=mariadb&logoColor=white)](https://mariadb.org/)
[![Android](https://img.shields.io/badge/Android-7.0%2B-3DDC84.svg?logo=android&logoColor=white)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-1.9%2B-7F52FF.svg?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Docker](https://img.shields.io/badge/Docker-ready-2496ED.svg?logo=docker&logoColor=white)](https://www.docker.com/)
[![Release](https://img.shields.io/github/v/release/maituruze/elem-inventory?color=22d3c8&label=release)](https://github.com/maituruze/elem-inventory/releases)

> GitHub: `https://github.com/maituruze/elem-inventory` | Gitee: `https://gitee.com/Mai_Tu/elem-inventory`

---

## Table of contents

- [Features](#features)
- [Screenshots](#screenshots)
- [Architecture](#architecture)
- [Project layout](#structure)
- [Quick start](#quickstart)
  - [Option 1: Docker](#quickstart-docker)
  - [Option 2: Local development](#quickstart-local)
  - [Option 3: One-command deployment](#quickstart-server)
  - [Android app](#quickstart-android)
- [APK release signing](#signing)
- [First-time configuration](#config)
- [Demo data](#demo-data)
- [AI open API](#ai-api)
- [Documentation](#docs)
- [Security](#security)
- [Contributing](#contributing)
- [License](#license)

---

<a id="features"></a>

## Features

**Inventory & bins**
- Component records: model, footprint, designator, category, stock, safety stock, unit price, location, supplier, notes
- Bin management: group by location, view components inside, bulk put-in / remove, QR labels (A4 batch printing)
- Scan or type a bin code to locate it; full stock movement history filterable by user
- Low-stock / out-of-stock alerts, category distribution and inventory value

**BOM & purchasing**
- Import PCB BOM / purchase lists (Excel), automatically detect Test-Points
- BOM ↔ inventory comparison, BOM ↔ purchase comparison, purchase list export
- Model aliasing for different naming conventions; confirm deduction and purchase stock-in

**Suppliers**
- Supplier directory: name, main product types, clickable purchase link, notes
- Search and filter by product type; admins can edit, archive and restore

**Account & system**
- Email-code registration, admin approval, roles (admin / user)
- Email rebinding, password reset, dark / light theme
- Admin inventory snapshots: daily 00:00 auto snapshot, manual snapshot, one-click restore
- APK online updates: admins upload versions, the app checks and installs
- AI open API: users create/delete access codes for third-party AI read and restricted write access

---

<a id="screenshots"></a>

## Screenshots

| Dashboard | Components |
|---|---|
| ![Dashboard](docs/images/en/dashboard.jpg) | ![Components](docs/images/en/inventory.jpg) |

| Bins | BOM |
|---|---|
| ![Bins](docs/images/en/boxes.jpg) | ![BOM](docs/images/en/bom.jpg) |

| Suppliers | Settings / AI codes |
|---|---|
| ![Suppliers](docs/images/en/suppliers.jpg) | ![Settings](docs/images/en/settings.jpg) |

| Sign-in | Light theme |
|---|---|
| ![Sign-in](docs/images/en/login.jpg) | ![Light theme](docs/images/en/light-theme.jpg) |

---

<a id="architecture"></a>

## Architecture

```mermaid
flowchart LR
    A[Browser] -->|HTTPS /api| C[Nginx]
    B[Android App] -->|HTTPS /api| C
    C --> D[Flask + Gunicorn]
    D --> E[(SQLite / MariaDB)]
    D --> F[QR / Excel / Snapshots]
    D --> G[SMTP email codes]
```

| Module | Stack |
|---|---|
| Backend | Python 3.10+, Flask 3, SQLAlchemy, PyJWT, openpyxl, qrcode |
| Web frontend | Vanilla HTML / CSS / JavaScript (no build step) |
| Android | Kotlin, AndroidX, Material Components, OkHttp, ZXing |
| Deployment | Gunicorn + Nginx / systemd / Docker Compose |

---

<a id="structure"></a>

## Project layout

```
elem-inventory/
├── cloud/
│   ├── back_end/            # Flask backend (API, models, snapshots, AI API)
│   └── front_end/           # Vanilla frontend (index.html / css / js)
├── android/                 # Android project (Gradle)
├── deploy/
│   ├── install.sh           # one-command install (deps + venv + systemd + Nginx)
│   ├── update.sh            # pull and restart
│   ├── gunicorn.conf.py
│   ├── elem-inventory.service
│   └── nginx.conf
├── scripts/
│   ├── dev.sh               # local development server
│   ├── build_apk.sh         # Android build (checks JDK / SDK)
│   └── seed_demo.py         # demo data
├── docs/
│   ├── API.md               # API reference
│   ├── DEPLOY.md            # deployment guide
│   ├── ANDROID.md           # Android build guide
│   └── images/              # screenshots
├── Dockerfile
├── docker-compose.yml
├── LICENSE
└── README.md
```

---

<a id="quickstart"></a>

## Quick start

<a id="quickstart-docker"></a>

### Option 1: Docker (fastest)

```bash
git clone https://github.com/maituruze/elem-inventory.git
cd elem-inventory

cp cloud/back_end/.env.example cloud/back_end/.env
# edit SECRET_KEY / JWT_SECRET / ADMIN_PASSWORD

docker compose up -d --build
```

Open `http://127.0.0.1:5004/` and sign in with the admin account from `.env`.

<a id="quickstart-local"></a>

### Option 2: Local development

```bash
cd elem-inventory
bash scripts/dev.sh --seed      # creates venv, installs deps, generates .env, seeds demo data
```

Visit `http://127.0.0.1:5004/`.

<a id="quickstart-server"></a>

### Option 3: One-command server deployment

```bash
sudo bash deploy/install.sh your-domain.com
```

The script checks and installs missing dependencies (Python / venv / Nginx / curl / git), generates random keys and an admin password, initializes the database and configures systemd + Nginx. See [deployment guide](docs/DEPLOY.md).

<a id="quickstart-android"></a>

### Android app

```bash
API_BASE_URL=https://your-domain.com/api/ bash scripts/build_apk.sh
```

Output: `android/app/build/outputs/apk/debug/app-debug.apk`. See [Android guide](docs/ANDROID.md).

You can also download the signed APK from [Releases](https://github.com/maituruze/elem-inventory/releases). After installing, tap “Server: …” at the bottom of the sign-in screen, enter your own backend URL (e.g. `https://example.com/api/`), save, and sign in with the admin account. In-app updates are available under “Settings → Check updates”.

---

<a id="signing"></a>

## APK release signing (important)

| Item | Value |
|---|---|
| Keystore | `android/release_keystore` (git-ignored) |
| Key alias | `key0` |
| Keystore/key passwords | Not stored in this public README; keep them in `docs/SIGNING.local.md` (git-ignored) |

Copy [docs/SIGNING.example.md](docs/SIGNING.example.md) to `docs/SIGNING.local.md`, fill in your own values, then:

```bash
cd android
export ELEM_STORE_FILE=/absolute/path/release_keystore
export ELEM_STORE_PASSWORD='your-store-password'
export ELEM_KEY_ALIAS=key0
export ELEM_KEY_PASSWORD='your-key-password'
./gradlew assembleRelease
```

Output: `android/app/build/outputs/apk/release/app-release.apk`

> Never commit the keystore or passwords. Open-source users should generate their own keystore.

---

<a id="config"></a>

## First-time configuration

Backend config lives in `cloud/back_end/.env` (copy from `.env.example`):

| Variable | Required | Description |
|---|---|---|
| `SECRET_KEY` | Yes | Flask secret, e.g. `openssl rand -hex 32` |
| `JWT_SECRET` | Yes | JWT signing secret, 32+ random bytes |
| `ADMIN_USERNAME` / `ADMIN_PASSWORD` | Yes | Admin created on first start when the users table is empty; change the password after signing in |
| `DATABASE_URL` | No | Defaults to SQLite; set `mysql+pymysql://...` for MariaDB/MySQL |
| `EMAIL_SENDER` / `EMAIL_PASSWORD` | No | SMTP account for email codes; without it registration and password reset are unavailable |
| `EMAIL_SMTP_HOST` / `EMAIL_SMTP_PORT` | No | Defaults to `smtp.qq.com:465` |
| `FRONTEND_DIR` | No | Defaults to `../front_end` |

Android build parameters:

| Parameter | Description |
|---|---|
| `API_BASE_URL` | Backend base URL, must end with `/api/`, e.g. `https://example.com/api/` |

> Security: never commit `.env`, database files or signing keys; enable HTTPS in production and change the default admin password.

---

<a id="demo-data"></a>

## Demo data

```bash
python scripts/seed_demo.py        # idempotent demo components / bins / suppliers
```

Writes to `cloud/back_end/data/element.db` by default; override with `DATA_DIR`.

---

<a id="ai-api"></a>

## AI open API

### Purpose (reserved module)

- **Design goal:** reserved as an extensible integration layer for future AI capabilities without touching core inventory logic.
- **Current use:** access-code management, capability manifest, and controlled read/write endpoints for third-party AI connectivity tests and data queries.
- **Roadmap:** integration and testing with AI drawing boards and similar features (AI reads components, bins and stock to assist with layout, annotation or drawing tasks).
- **Guardrails:** anything not listed in `capabilities` is denied by default; codes can be revoked at any time; writes are logged under the code owner's account.

Create or delete codes under “Settings → AI access codes”. Authenticate with either:

```bash
curl -H "X-AI-Code: ai_xxx" https://your-domain.com/api/ai/capabilities

# or as a query parameter (for tools that can only open URLs)
https://your-domain.com/api/ai/capabilities?code=ai_xxx
```

`/api/ai/capabilities` returns `read`, `write`, `forbidden` and `notes`. See [API reference](docs/API.md).

---

<a id="docs"></a>

## Documentation

- [API reference](docs/API.md)
- [Deployment guide](docs/DEPLOY.md)
- [Android build guide](docs/ANDROID.md)
- [Signing template](docs/SIGNING.example.md)

---

<a id="security"></a>

## Security

- This repository contains no real domain, mailbox password, signing file or production data;
- `android/release_keystore` and `docs/SIGNING.local.md` are git-ignored — do not remove or commit them;
- Replace keys and admin password before deploying, and enable HTTPS;
- Treat access codes as account credentials; delete them when unused;
- Back up the database regularly and keep snapshots enabled.

---

<a id="contributing"></a>

## Contributing

Issues and PRs are welcome. Describe the use case and reproduction steps, keep commit messages clear, and update `docs/API.md` for API changes.

---

<a id="license"></a>

## License

[MIT](LICENSE) © 2026 ELEM·库 Contributors
