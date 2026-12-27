---
layout: default
title: haven-lite
---

<p align="center" style="font-size:.9em">
  <a href="../">English</a> · <b>简体中文</b> · <a href="../es/">Español</a> · <a href="../fr/">Français</a> · <a href="../de/">Deutsch</a> · <a href="../pt/">Português</a> · <a href="../ru/">Русский</a> · <a href="../ja/">日本語</a> · <a href="../ko/">한국어</a> · <a href="../ar/">العربية</a> · <a href="../hi/">हिन्दी</a> · <a href="../bn/">বাংলা</a>
</p>

haven-lite 是一款 Android 远程访问应用：终端、远程桌面和文件。它是 GlassHaven 的 Haven 的个人分支，精简为只做远程访问。

[Releases](https://github.com/LeanFoundry/haven-lite/releases)

## 功能

- **[终端](../features/terminal.md)** — SSH、Mosh 和 Eternal Terminal，USB / 蓝牙 / BLE 串口控制台，tmux 会话恢复，可配置的键盘工具栏。
- **[桌面](../features/desktops.md)** — 支持按键捕获和设备重定向的 RDP、VNC、SPICE、GLKVM / PiKVM。
- **[文件](../features/files-and-cloud.md)** — SFTP/SCP、SMB 和 Google Drive，相互复制和移动，编辑器、预览、压缩包、文件夹同步、DLNA。
- **[连接](../features/connections.md)** — 端口转发（-L/-R/-D）、跳板机、SOCKS/HTTP 代理、端口敲门和 SPA、SSH 密钥和 FIDO2。
- **[Reticulum](../features/reticulum.md)** — 在网状网络上使用 shell、传输文件和转发端口。
- **[USB 转发](../features/usb.md)** — 通过 USB/IP 或 usbredir 把手机上的 USB 设备交给远程主机。
- **[安全](../features/security.md)** — 屏幕锁、主机密钥验证、加密备份、无遥测。

[功能](../FEATURES.md)

## 不包含的功能

与 Haven 相比，haven-lite 没有 AI 或智能体功能、电子邮件、VPN 隧道、本地 Linux 系统、媒体转换、文字或条码扫描、摄像头共享和内置验证器。云存储仅限 Google Drive 和 SFTP。

## 版本类型

full 包含全部功能；terminal 不含 RDP、SPICE 和云存储；storage 是 terminal 加云存储。

## 从源码构建

构建要求和命令见 README。 [README](https://github.com/LeanFoundry/haven-lite#build-from-source)

## 问题反馈

[GitHub Issues](https://github.com/LeanFoundry/haven-lite/issues)

---

[隐私政策](../privacy-policy.html) · [源代码](https://github.com/LeanFoundry/haven-lite) · [帮助翻译](../translate.html)

以 AGPL-3.0 开源。基于 GlassHaven 及其贡献者的 Haven。 ([Haven](https://github.com/GlassHaven/Haven), [LICENSE](https://github.com/LeanFoundry/haven-lite/blob/main/LICENSE))
