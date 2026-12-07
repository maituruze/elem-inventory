# ELEM·库 API 文档

Base URL 示例：`http://127.0.0.1:5004/api/`（部署后替换为你的域名）

- 认证：除注册、登录、健康检查、料盒二维码、AI 开放接口外，均需请求头 `Authorization: Bearer <JWT>`
- 返回：成功 `{"ok": true, ...}`；失败 `{"ok": false, "error": "说明"}` + 4xx/5xx

---

## 1. 认证

### POST `/auth/send-code`

```json
{ "email": "name@example.com", "purpose": "register" }
```

`purpose`：`register`（注册）、`reset`（找回密码）、`bind`（换绑邮箱）。

限制：同邮箱同用途 60 秒一次（429）；注册时邮箱已存在 409；找回密码时未注册 404；换绑时邮箱已被占用 409；SMTP 未配置或失败 502。

### POST `/auth/register`

```json
{ "email": "name@example.com", "code": "123456", "password": "******", "displayName": "昵称" }
```

首个账号自动成为管理员并激活；之后注册为 `pending`，需管理员审批。

### POST `/auth/login`

```json
{ "account": "name@example.com 或用户名", "password": "******" }
```

返回 `token` 与 `user`。

### POST `/auth/forgot-password` / POST `/auth/reset-password`

```json
{ "email": "name@example.com" }
{ "email": "name@example.com", "code": "123456", "newPassword": "******" }
```

### GET `/auth/me`

返回当前登录用户。

### POST `/auth/password`

```json
{ "oldPassword": "******", "newPassword": "******" }
```

### POST `/auth/change-email`

```json
{ "email": "new@example.com", "code": "123456" }
```

验证码通过 `purpose=bind` 发送；换绑成功后可用新邮箱登录。

---

## 2. 用户管理（仅 admin）

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/users` | 全部用户，附待审批数量 |
| POST | `/users/{id}/approve` | 通过注册审批 |
| POST | `/users/{id}/role` | `{"role":"admin"或"user"}` |
| POST | `/users/{id}/status` | `{"status":"active"或"disabled"或"pending"}` |
| POST | `/users/{id}/reset-password` | `{"password":"新密码"}` |

限制：至少保留一个可用管理员；不能停用当前登录账号。

---

## 3. 元器件与库存

### GET `/parts`

| 参数 | 说明 |
|---|---|
| `q` | 型号/名称/封装/位号/库位/分类/供应商/备注 模糊搜索 |
| `sort` | `comment`（默认）、`footprint`、`stock_asc`、`stock_desc`、`updated` |
| `status` | `good` / `warn` / `bad` |
| `archived` | `1` 时包含已归档 |

### GET `/parts/{id}`、GET `/parts/suggest?q=&field=comment|location`

`suggest` 用于新增元器件时的型号/库位联想。

### POST `/parts`（admin）

```json
{
  "comment": "10K", "name": "贴片电阻 10K", "footprint": "0603",
  "designator": "R1,R2", "stock": 100, "safety": 20, "price": 0.01,
  "category": "电阻", "location": "A-01-01", "supplier": "示例供应商", "note": ""
}
```

同 `型号+封装` 已存在返回 409。

### PUT `/parts/{id}`（admin）、DELETE `/parts/{id}`（admin，软删除）、POST `/parts/{id}/restore`

### POST `/parts/{id}/adjust`（登录用户）

```json
{ "delta": -5, "reason": "领料" }
```

默认不允许扣成负数；管理员可加 `"allowNegative": true`。

### GET `/transactions?limit=300&partKey=&username=`

### GET `/transactions/users`

### GET `/stats`

返回 `stats`（types/stock/warn/bad/value/bins）、`categories`、`alerts`、`recent`、`bins`。

---

## 4. 料盒与二维码

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/bins` | 登录 | 料盒概览（含器件库位自动汇总） |
| POST | `/bins` | 登录 | `{"code":"A-01-01","name":"电阻盒","note":""}` |
| PUT | `/bins/{id}` | admin | 修改 code/name/note |
| DELETE | `/bins/{id}` | admin | 盒内无器件时才可删 |
| GET | `/bins/{code}` | 登录 | 料盒详情 + 器件列表 |
| GET | `/bins/{code}/qr.png` | 公开 | 二维码 PNG，内容为料盒码 |
| POST | `/bins/assign` | 登录 | `{"code":"A-01-01","partIds":[1,2]}` 批量放入 |
| POST | `/bins/remove` | 登录 | `{"code":"A-01-01","partIds":[1]}` 批量移出 |

---

## 5. 导入 / 导出

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/export/parts.csv` | 登录 | UTF-8 BOM CSV |
| GET | `/export/parts.xlsx` | 登录 | 彩色 XLSX |
| GET | `/import/template.csv` | 公开 | 导入模板 |
| POST | `/import/csv` | admin | `file` + `mode=merge|replace` |
| GET | `/import/batches` | admin | 最近导入记录 |

---

## 6. BOM / 采购表

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/bom/inspect` | 上传 BOM 预览（Test-Point 数量等） |
| POST | `/bom/upload` | `file`、`project_name`、`exclude_test_points`、`force` |
| POST | `/purchase/upload` | `file`、`project_name`、`add_to_stock`、`force` |
| POST | `/compare/bom-stock` | `boards`，可选 `file` |
| GET | `/compare/bom-purchase?boards=1` | BOM ↔ 采购表核对 |
| GET | `/export/purchase.csv?boards=1` | 导出采购清单 |
| GET/POST/DELETE | `/aliases` | BOM 型号与库存器件配对 |
| GET | `/bom/batches` | 最近批次 |

---

## 7. 供应商

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/suppliers?archived=0&q=&type=` | 登录 | 供应商名录 + 商品类型池 |
| POST | `/suppliers` | 登录 | `name`、`productTypes`、`link` 必填，`note` 选填 |
| PUT | `/suppliers/{id}` | admin | 编辑 |
| DELETE | `/suppliers/{id}` | admin | 归档 |
| POST | `/suppliers/{id}/restore` | admin | 恢复 |

链接保存时会自动补全 `https://`，仅允许 http/https。

---

## 8. APK 在线升级

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/app/latest` | 公开 | 当前激活版本 |
| GET | `/app/versions` | 登录 | 版本列表 |
| POST | `/app/apk` | admin | 上传 APK（`file`、`versionName`、`changelog`、`force`、`activate`） |
| POST | `/app/versions/{id}/activate` | admin | 激活版本 |
| DELETE | `/app/versions/{id}` | admin | 删除版本 |
| GET | `/app/download/{id}` | 公开 | 下载 APK |

---

## 9. 库存快照与回溯（admin）

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/snapshots` | 快照列表 |
| POST | `/snapshots` | 立即快照（可覆盖当天） |
| GET | `/snapshots/{id}` | 快照详情（含条目） |
| POST | `/snapshots/{id}/restore` | 按快照回溯库存 |

后台每日 00:00 自动快照，启动时自动补齐当天快照。

---

## 10. AI 开放接口

鉴权：请求头 `X-AI-Code: ai_xxx`，或查询参数 `?code=ai_xxx`（便于只支持直接访问 URL 的工具）。

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/ai/capabilities` | 能力清单（read/write/forbidden/notes） |
| GET | `/ai/stats`、`/ai/parts`、`/ai/bins`、`/ai/bins/{code}`、`/ai/suppliers`、`/ai/transactions` | 只读查询 |
| POST | `/ai/parts/{id}/adjust` | 出入库调整 |
| POST | `/ai/bins`、`/ai/bins/assign`、`/ai/bins/remove` | 料盒操作 |
| POST | `/ai/suppliers` | 新增供应商 |
| POST/PUT | `/ai/parts`、`/ai/parts/{id}` | 新增/编辑元器件（仅管理员授权码） |

授权码由用户在「设置与权限 → AI 授权码」中新增/删除；账号被停用或授权码删除后立即失效。写操作按授权码所属账号记入流水（来源 `ai`）。

---

## 11. 健康检查

### GET `/health`（公开）

```json
{ "ok": true, "service": "elem-inventory", "version": "1.0.0", "database": "sqlite" }
```

---

## 12. 错误码

| HTTP | 含义 |
|---|---|
| 400 | 参数错误 / 库存不足 / 导入格式问题 |
| 401 | 缺少或无效凭证 |
| 403 | 未审批/已停用，或角色无权限 |
| 404 | 资源不存在 / 邮箱未注册 |
| 409 | 冲突（邮箱/用户名/料盒码/型号+封装重复） |
| 429 | 验证码发送过于频繁 |
| 502 | 邮件服务发送失败 |
| 500 | 服务器内部错误（查看后端日志） |
