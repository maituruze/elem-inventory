# 安卓端构建说明

## 1. 环境要求

| 项目 | 版本 |
|---|---|
| JDK | 17（推荐 Temurin） |
| Android Studio | 2023.1+（或仅 cmdline-tools） |
| Android SDK | API 34+，需安装 Build-Tools |
| Gradle | 使用仓库自带 `gradlew`，无需单独安装 |

`local.properties` 不要提交（已在 `.gitignore` 中忽略），Android Studio 会自动生成 `sdk.dir`。

---

## 2. 配置后端地址

后端地址在构建时注入，代码中不写死：

```bash
cd android
./gradlew assembleDebug -PAPI_BASE_URL=https://your-domain.com/api/
```

或使用环境变量：

```bash
export API_BASE_URL=https://your-domain.com/api/
./gradlew assembleDebug
```

未指定时使用占位地址 `https://your-domain.com/api/`（可在 App 内调整，或重新构建）。

也可用脚本（自动检查 JDK/SDK）：

```bash
API_BASE_URL=https://your-domain.com/api/ bash scripts/build_apk.sh
```

产物：`android/app/build/outputs/apk/debug/app-debug.apk`

---

## 3. 发布版签名

密钥信息、别名与打包命令见 [APK 签名配置模板](SIGNING.example.md)；本机真实密码请写入 `docs/SIGNING.local.md`（已被 `.gitignore` 忽略）。

1. 生成签名文件（不要提交到仓库）：

```bash
keytool -genkey -v -keystore release.jks -alias elem -keyalg RSA -keysize 2048 -validity 36500
```

2. 通过 `-P` 参数或环境变量传入（也可写在用户级 `~/.gradle/gradle.properties`，不要提交到仓库）：

```bash
export ELEM_STORE_FILE=/绝对路径/release.jks
export ELEM_STORE_PASSWORD=******
export ELEM_KEY_ALIAS=elem
export ELEM_KEY_PASSWORD=******
./gradlew assembleRelease
```

或：

```bash
./gradlew assembleRelease \
  -PELEM_STORE_FILE=/绝对路径/release.jks \
  -PELEM_STORE_PASSWORD=****** \
  -PELEM_KEY_ALIAS=elem \
  -PELEM_KEY_PASSWORD=******
```

> 仓库默认不包含任何签名文件与密码。

---

## 4. 功能说明

- 登录后可查看仪表盘、元器件库、料盒布局、库存预警、BOM 对比、出入库记录、供应商、设置；
- 料盒支持扫码（二维码内容即料盒码）与批量放入/移出；
- 管理员可新增/编辑元器件、审批用户、管理 APK 版本；
- 设置页支持深色/亮色主题切换、换绑邮箱、AI 授权码管理；
- App 启动后会检查 `/app/latest`，有新版本时提示在线升级。

---

## 5. 常见问题

| 现象 | 处理 |
|---|---|
| 构建报 Kotlin daemon / 中文路径错误 | 仓库 `gradle.properties` 已设置 `kotlin.compiler.execution.strategy=in-process`；仍失败时把项目放到纯英文路径 |
| 登录提示 `请求失败 (HTTP 404)` | 后端地址需以 `/api/` 结尾 |
| 扫码无反应 | 检查相机权限；二维码内容应为料盒码（如 `A-01-01`） |
| 下载 APK 后无法安装 | 需允许「安装未知来源应用」，并确认 APK 签名一致 |
| 主题切换后回到仪表盘 | 切换主题会重建界面，属正常现象 |
