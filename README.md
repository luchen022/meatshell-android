# MeatShell Android

受 [MeatShell](https://github.com/yituorou/meatshell) 启发的独立 Android SSH 客户端，支持 Android 8.0（API 26）及以上版本。

- 保存、编辑和删除 SSH 会话。密码和私钥口令在连接时输入，私钥由 Android 文件选择器读取。
- 首次连接需要核对 SHA-256 服务器指纹。指纹变化时会停止连接。确认服务器已换密钥后，可在会话菜单中清除已保存的指纹。
- 支持 PTY、ANSI/VT 终端和屏幕尺寸同步，可运行 `vim`、`htop` 等全屏程序。终端工具栏提供 Ctrl、Esc、Tab、方向键和翻页键。

## 构建与发布

推送到 `main` 后，GitHub Actions 会运行 Android Lint，并生成带固定签名的 APK。可在对应运行的 **Artifacts** 中下载 `meatshell-android-preview.<构建编号>`。推送 `vMAJOR.MINOR.PATCH` 标签后，工作流还会将签名 APK 和 `SHA256SUMS.txt` 上传到 **Releases**。

测试包和正式包共用应用包名、签名密钥和递增的 Android `versionCode`，因此后续构建可以覆盖安装并保留会话。若手机装的是此前使用临时密钥的 Debug APK，第一次切换到固定密钥时需要重装，并重新添加会话。

### 配置签名

如果已有用于本应用的固定签名密钥，请继续使用原密钥。首次签名可以用 JDK 的 `keytool` 创建密钥库，密码由终端交互式提示。

```bash
(
  umask 077
  signing_dir="$HOME/.local/share/meatshell-android/signing"
  mkdir -p "$signing_dir"
  keytool -genkeypair -keystore "$signing_dir/meatshell-release.p12" -storetype PKCS12 \
    -alias meatshell -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=MeatShell Android"
)
```

在仓库的 **Settings → Secrets and variables → Actions** 配置以下 Repository secrets。

| Secret | 值 |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | 签名密钥库文件的 Base64 文本。上例可用 `base64 -w0 "$HOME/.local/share/meatshell-android/signing/meatshell-release.p12"` 生成 |
| `ANDROID_KEYSTORE_PASSWORD` | 密钥库密码 |
| `ANDROID_KEY_ALIAS` | 密钥别名，上例为 `meatshell` |
| `ANDROID_KEY_PASSWORD` | 私钥密码，上例的 PKCS#12 密钥库使用与密钥库相同的密码 |

备份密钥库并妥善保存密码。Actions 的 `Sign and verify APK` 步骤会显示用于核对的签名证书 SHA-256 指纹。

### 发布标签

```bash
git tag -a v0.1.0 -m "Release v0.1.0"
git push origin v0.1.0
```

## 依赖

Android 界面采用 Kotlin 与 Jetpack Compose。SSH 通过 [JSch](https://github.com/mwiede/jsch) 实现，终端通过 [xterm.js](https://github.com/xtermjs/xterm.js) 渲染。终端脚本随 APK 打包。
