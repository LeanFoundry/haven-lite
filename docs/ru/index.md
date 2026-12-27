---
layout: default
title: haven-lite
---

<p align="center" style="font-size:.9em">
  <a href="../">English</a> · <a href="../zh/">简体中文</a> · <a href="../es/">Español</a> · <a href="../fr/">Français</a> · <a href="../de/">Deutsch</a> · <a href="../pt/">Português</a> · <b>Русский</b> · <a href="../ja/">日本語</a> · <a href="../ko/">한국어</a> · <a href="../ar/">العربية</a> · <a href="../hi/">हिन्दी</a> · <a href="../bn/">বাংলা</a>
</p>

haven-lite — приложение для Android для удалённого доступа: терминалы, удалённые рабочие столы и файлы. Это личный форк Haven от GlassHaven, оставляющий только удалённый доступ.

[Releases](https://github.com/LeanFoundry/haven-lite/releases)

## Возможности

- **[Терминал](../features/terminal.md)** — SSH, Mosh и Eternal Terminal, последовательные консоли USB / Bluetooth / BLE, восстановление сессий tmux, настраиваемая панель клавиш.
- **[Рабочие столы](../features/desktops.md)** — RDP с перехватом клавиш и перенаправлением устройств, VNC, SPICE, GLKVM / PiKVM.
- **[Файлы](../features/files-and-cloud.md)** — SFTP/SCP, SMB и Google Drive, копирование и перемещение между ними, редактор, предпросмотр, архивы, синхронизация папок, DLNA.
- **[Подключения](../features/connections.md)** — проброс портов (-L/-R/-D), промежуточные хосты, прокси SOCKS/HTTP, port knocking и SPA, ключи SSH и FIDO2.
- **[Reticulum](../features/reticulum.md)** — оболочка, передача файлов и проброс портов через mesh-сеть.
- **[Проброс USB](../features/usb.md)** — передайте подключённое к телефону USB-устройство удалённому хосту по USB/IP или usbredir.
- **[Безопасность](../features/security.md)** — блокировка экрана, проверка ключей хоста, шифрованные резервные копии, без телеметрии.

[Возможности](../FEATURES.md)

## Чего нет

В отличие от Haven, в haven-lite нет функций ИИ и агентов, электронной почты, VPN-туннелей, локальной системы Linux, конвертации медиа, распознавания текста и кодов, общего доступа к камере и встроенного аутентификатора. Облачное хранилище ограничено Google Drive и SFTP.

## Варианты сборки

full содержит всё; terminal без RDP, SPICE и облака; storage — это terminal плюс облако.

## Сборка из исходников

Требования и команды приведены в README. [README](https://github.com/LeanFoundry/haven-lite#build-from-source)

## Сообщить о проблеме

[GitHub Issues](https://github.com/LeanFoundry/haven-lite/issues)

---

[Политика конфиденциальности](../privacy-policy.html) · [Исходный код](https://github.com/LeanFoundry/haven-lite) · [Помочь с переводом](../translate.html)

Открытый код по лицензии AGPL-3.0. Основано на Haven от GlassHaven и его участников. ([Haven](https://github.com/GlassHaven/Haven), [LICENSE](https://github.com/LeanFoundry/haven-lite/blob/main/LICENSE))
