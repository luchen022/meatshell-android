# MeatShell Android

受 [MeatShell](https://github.com/yituorou/meatshell) 启发的独立 Android SSH 客户端，支持 Android 8.0（API 26）及以上版本。

- 保存、编辑和删除 SSH 会话。密码和私钥口令在连接时输入，私钥由 Android 文件选择器读取。
- 首次连接需要核对 SHA-256 服务器指纹。指纹变化时会停止连接。确认服务器已换密钥后，可在会话菜单中清除已保存的指纹。
- 支持 PTY、ANSI/VT 终端和屏幕尺寸同步，可运行 `vim`、`htop` 等全屏程序。终端工具栏提供 Ctrl、Esc、Tab、方向键和翻页键。

## 构建与发布

推送到 `main` 后，GitHub Actions 会运行 Android Lint 和 Debug 构建。在对应运行的 **Artifacts** 中下载 `meatshell-android-debug`。正式版在推送 `vMAJOR.MINOR.PATCH` 标签时编译，签名验证通过后自动上传 APK 和 `SHA256SUMS.txt` 到 **Releases**。

首次发布前，创建或准备长期使用的 Android 签名密钥。例如用 JDK 的 `keytool` 创建一个 PKCS#12 密钥库，命令会交互式询问密码：

```bash
keytool -genkeypair -keystore meatshell-release.p12 -storetype PKCS12 \
  -alias meatshell -keyalg RSA -keysize 3072 -validity 10000
```

在 GitHub 仓库的 **Settings → Secrets and variables → Actions** 配置以下 Repository secrets。

| Secret | 值 |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | 密钥库文件的 Base64 文本，可用 `base64 -w0 meatshell-release.p12` 生成 |
| `ANDROID_KEYSTORE_PASSWORD` | 密钥库密码 |
| `ANDROID_KEY_ALIAS` | 密钥别名，上例为 `meatshell` |
| `ANDROID_KEY_PASSWORD` | 私钥密码，上例的 PKCS#12 密钥库使用与密钥库相同的密码 |

保留密钥库的安全备份，后续正式版更新需要相同的签名密钥。密钥库和密码应保存在 Git 仓库之外。

```bash
git tag -a v0.1.0 -m "Release v0.1.0"
git push origin v0.1.0
```

## 依赖

Android 界面采用 Kotlin 与 Jetpack Compose。SSH 通过 [JSch](https://github.com/mwiede/jsch) 实现，终端通过 [xterm.js](https://github.com/xtermjs/xterm.js) 渲染。终端脚本随 APK 打包。
