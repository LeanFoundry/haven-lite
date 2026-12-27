---
layout: default
title: haven-lite
---

<p align="center" style="font-size:.9em">
  <b>English</b> · <a href="zh/">简体中文</a> · <a href="es/">Español</a> · <a href="fr/">Français</a> · <a href="de/">Deutsch</a> · <a href="pt/">Português</a> · <a href="ru/">Русский</a> · <a href="ja/">日本語</a> · <a href="ko/">한국어</a> · <a href="ar/">العربية</a> · <a href="hi/">हिन्दी</a> · <a href="bn/">বাংলা</a>
</p>

haven-lite is an Android remote access app: terminals, remote desktops and files. It is a personal fork of Haven by GlassHaven, trimmed to remote access.

[Releases](https://github.com/LeanFoundry/haven-lite/releases)

## Features

- **[Terminal](features/terminal.md)** — SSH, Mosh and Eternal Terminal, USB / Bluetooth / BLE serial consoles, tmux session restore, configurable keyboard toolbar.
- **[Desktops](features/desktops.md)** — RDP with key capture and device redirection, VNC, SPICE, GLKVM / PiKVM.
- **[Files](features/files-and-cloud.md)** — SFTP/SCP, SMB and Google Drive, copy and move between them, editor, preview, archives, folder sync, DLNA.
- **[Connections](features/connections.md)** — port forwarding (-L/-R/-D), jump hosts, SOCKS/HTTP proxies, port knocking and SPA, SSH keys and FIDO2.
- **[Reticulum](features/reticulum.md)** — shell, file transfer and forwarding over a mesh network.
- **[USB forwarding](features/usb.md)** — hand a phone-attached USB device to a remote host over USB/IP or usbredir.
- **[Security](features/security.md)** — screen lock, host key verification, encrypted backup, no telemetry.

[Features](FEATURES.md)

## Not included

Compared with Haven, haven-lite has no AI or agent features, email, VPN tunnels, local Linux system, media conversion, text or code scanning, camera sharing or built-in authenticator. Cloud storage is limited to Google Drive and SFTP.

## Flavours

full has everything; terminal omits RDP, SPICE and cloud storage; storage is terminal plus cloud storage.

## Build from source

Requirements and commands are in the README. [README](https://github.com/LeanFoundry/haven-lite#build-from-source)

## Issues

[GitHub Issues](https://github.com/LeanFoundry/haven-lite/issues)

---

[Privacy policy](privacy-policy.html) · [Source code](https://github.com/LeanFoundry/haven-lite) · [Help translate](translate.html)

Open source under AGPL-3.0. Built on Haven by GlassHaven and its contributors. ([Haven](https://github.com/GlassHaven/Haven), [LICENSE](https://github.com/LeanFoundry/haven-lite/blob/main/LICENSE))
