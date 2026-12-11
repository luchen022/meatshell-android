# MeatShell Android

受 [MeatShell](https://github.com/yituorou/meatshell) 启发的独立 Android SSH 客户端，支持 Android 8.0（API 26）及以上版本。

- 在每个 SSH 会话的配置中填写密码，或选择文件、粘贴文本来导入私钥，并填写可选口令。认证信息在设备上加密保存，配置好后点按会话即可连接。
- 首次连接需要核对 SHA-256 服务器指纹。指纹变化时会停止连接。确认服务器已换密钥后，可在会话菜单中清除已保存的指纹。
- 支持 PTY、ANSI/VT 终端和屏幕尺寸同步，可运行 `vim`、`htop` 等全屏程序。终端宽度贴合屏幕，普通输出自动折行。双指捏合可调整并记住字号。常用按键固定在底部，翻页键在顶部的更多菜单中。

旧版已保存的会话首次连接时会打开编辑页。补填认证信息并保存后，即可直接连接。

## 构建与发布

推送 `vMAJOR.MINOR.PATCH` 标签后，GitHub Actions 会运行 Android Lint、构建并签名 APK。签名验证通过后，工作流将 APK 和 `SHA256SUMS.txt` 发布到仓库的 **Releases**，安装包统一从这里下载。

新版沿用已有的固定签名和递增的 Android `versionCode`，可以覆盖安装此前使用同一密钥签名的版本。若手机装的是此前使用临时密钥的 Debug APK，第一次切换到固定密钥时需要重装，并重新添加会话。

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
git push origin main
git tag -a v0.1.2 -m "Release v0.1.2"
git push origin v0.1.2
```

## 依赖

Android 界面采用 Kotlin 与 Jetpack Compose。SSH 通过 [JSch](https://github.com/mwiede/jsch) 实现，终端通过 [xterm.js](https://github.com/xtermjs/xterm.js) 渲染。终端脚本随 APK 打包。
