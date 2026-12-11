# MeatShell Android

受 [MeatShell](https://github.com/yituorou/meatshell) 启发的独立 Android SSH 客户端，支持 Android 8.0（API 26）及以上版本。

- 在每个 SSH 会话的配置中填写密码，或选择文件、粘贴文本来导入私钥，并填写可选口令。认证信息在设备上加密保存，配置好后点按会话即可连接。
- 首次连接需要核对 SHA-256 服务器指纹。指纹变化时会停止连接。确认服务器已换密钥后，可在会话菜单中清除已保存的指纹。
- 支持 PTY、ANSI/VT 终端和屏幕尺寸同步，可运行 `vim`、`htop` 等全屏程序。终端宽度贴合屏幕，普通输出自动折行。双指捏合可调整并记住字号。常用按键固定在底部，翻页键在顶部的更多菜单中。
- 在底部的命令输入框本地编辑整行，按回车或点「发送」提交。全屏程序可使用顶部的「终端键盘」实时输入。

旧版已保存的会话首次连接时会打开编辑页。补填认证信息并保存后，即可直接连接。

安装包可在 [GitHub Releases](https://github.com/luchen022/meatshell-android/releases) 下载。

## 依赖

Android 界面采用 Kotlin 与 Jetpack Compose。SSH 通过 [JSch](https://github.com/mwiede/jsch) 实现，终端通过 [xterm.js](https://github.com/xtermjs/xterm.js) 渲染。终端脚本随 APK 打包。
