---
layout: default
title: haven-lite
---

<p align="center" style="font-size:.9em">
  <a href="../">English</a> · <a href="../zh/">简体中文</a> · <b>Español</b> · <a href="../fr/">Français</a> · <a href="../de/">Deutsch</a> · <a href="../pt/">Português</a> · <a href="../ru/">Русский</a> · <a href="../ja/">日本語</a> · <a href="../ko/">한국어</a> · <a href="../ar/">العربية</a> · <a href="../hi/">हिन्दी</a> · <a href="../bn/">বাংলা</a>
</p>

haven-lite es una aplicación Android de acceso remoto: terminales, escritorios remotos y archivos. Es un fork personal de Haven, de GlassHaven, reducido al acceso remoto.

[Releases](https://github.com/LeanFoundry/haven-lite/releases)

## Funciones

- **[Terminal](../features/terminal.md)** — SSH, Mosh y Eternal Terminal, consolas serie USB / Bluetooth / BLE, restauración de sesiones tmux, barra de teclado configurable.
- **[Escritorios](../features/desktops.md)** — RDP con captura de teclas y redirección de dispositivos, VNC, SPICE, GLKVM / PiKVM.
- **[Archivos](../features/files-and-cloud.md)** — SFTP/SCP, SMB y Google Drive, copiar y mover entre ellos, editor, vista previa, archivos comprimidos, sincronización de carpetas, DLNA.
- **[Conexiones](../features/connections.md)** — reenvío de puertos (-L/-R/-D), hosts de salto, proxies SOCKS/HTTP, port knocking y SPA, claves SSH y FIDO2.
- **[Reticulum](../features/reticulum.md)** — shell, transferencia de archivos y reenvío sobre una red mesh.
- **[Reenvío USB](../features/usb.md)** — entrega un dispositivo USB conectado al teléfono a un host remoto mediante USB/IP o usbredir.
- **[Seguridad](../features/security.md)** — bloqueo de pantalla, verificación de claves de host, copia de seguridad cifrada, sin telemetría.

[Funciones](../FEATURES.md)

## No incluido

A diferencia de Haven, haven-lite no tiene funciones de IA ni de agentes, correo, túneles VPN, sistema Linux local, conversión multimedia, escaneo de texto o códigos, uso compartido de cámara ni autenticador integrado. El almacenamiento en la nube se limita a Google Drive y SFTP.

## Variantes

full lo incluye todo; terminal omite RDP, SPICE y la nube; storage es terminal más la nube.

## Compilar desde el código

Los requisitos y los comandos están en el README. [README](https://github.com/LeanFoundry/haven-lite#build-from-source)

## Incidencias

[GitHub Issues](https://github.com/LeanFoundry/haven-lite/issues)

---

[Política de privacidad](../privacy-policy.html) · [Código fuente](https://github.com/LeanFoundry/haven-lite) · [Ayuda a traducir](../translate.html)

Código abierto bajo AGPL-3.0. Basado en Haven, de GlassHaven y sus colaboradores. ([Haven](https://github.com/GlassHaven/Haven), [LICENSE](https://github.com/LeanFoundry/haven-lite/blob/main/LICENSE))
