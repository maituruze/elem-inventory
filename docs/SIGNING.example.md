# APK 签名配置（示例模板）

> 复制为 `docs/SIGNING.local.md` 后填写真实信息。`SIGNING.local.md` 已被 `.gitignore` 忽略，不会提交到仓库。

## 密钥信息

| 项目 | 值 |
|---|---|
| 密钥文件 | `android/release_keystore`（或你的绝对路径） |
| 密钥库密码 | `<填写你的密钥库密码>` |
| 密钥别名 | `key0`（按实际填写） |
| 密钥口令 | `<填写你的密钥口令，通常与密钥库密码相同>` |

## 打包命令

```bash
cd android
export ELEM_STORE_FILE=/绝对路径/release_keystore
export ELEM_STORE_PASSWORD='你的密钥库密码'
export ELEM_KEY_ALIAS=key0
export ELEM_KEY_PASSWORD='你的密钥口令'
./gradlew assembleRelease
```

产物：`android/app/build/outputs/apk/release/app-release.apk`

## 注意

- 不要把 `release_keystore`、`SIGNING.local.md` 或任何密码提交到 Git；
- 开源用户请使用自己生成的 keystore，不要复用他人密钥；
- 更换 keystore 后，已安装的旧版本将无法直接覆盖升级，需要先卸载或使用相同签名。
