---
layout: default
title: haven-lite
---

<p align="center" style="font-size:.9em">
  <a href="../">English</a> · <a href="../zh/">简体中文</a> · <a href="../es/">Español</a> · <a href="../fr/">Français</a> · <a href="../de/">Deutsch</a> · <b>Português</b> · <a href="../ru/">Русский</a> · <a href="../ja/">日本語</a> · <a href="../ko/">한국어</a> · <a href="../ar/">العربية</a> · <a href="../hi/">हिन्दी</a> · <a href="../bn/">বাংলা</a>
</p>

haven-lite é um aplicativo Android de acesso remoto: terminais, desktops remotos e arquivos. É um fork pessoal do Haven, da GlassHaven, reduzido ao acesso remoto.

[Releases](https://github.com/LeanFoundry/haven-lite/releases)

## Recursos

- **[Terminal](../features/terminal.md)** — SSH, Mosh e Eternal Terminal, consoles seriais USB / Bluetooth / BLE, restauração de sessões tmux, barra de teclado configurável.
- **[Desktops](../features/desktops.md)** — RDP com captura de teclas e redirecionamento de dispositivos, VNC, SPICE, GLKVM / PiKVM.
- **[Arquivos](../features/files-and-cloud.md)** — SFTP/SCP, SMB e Google Drive, copiar e mover entre eles, editor, pré-visualização, arquivos compactados, sincronização de pastas, DLNA.
- **[Conexões](../features/connections.md)** — encaminhamento de portas (-L/-R/-D), hosts de salto, proxies SOCKS/HTTP, port knocking e SPA, chaves SSH e FIDO2.
- **[Reticulum](../features/reticulum.md)** — shell, transferência de arquivos e encaminhamento por uma rede mesh.
- **[Encaminhamento USB](../features/usb.md)** — entregue um dispositivo USB ligado ao telefone a um host remoto via USB/IP ou usbredir.
- **[Segurança](../features/security.md)** — bloqueio de tela, verificação de chaves de host, backup criptografado, sem telemetria.

[Recursos](../FEATURES.md)

## Não incluído

Diferente do Haven, o haven-lite não tem recursos de IA ou de agentes, e-mail, túneis VPN, sistema Linux local, conversão de mídia, leitura de texto ou códigos, compartilhamento de câmera nem autenticador embutido. O armazenamento em nuvem se limita a Google Drive e SFTP.

## Variantes

full tem tudo; terminal omite RDP, SPICE e nuvem; storage é terminal mais nuvem.

## Compilar a partir do código

Os requisitos e comandos estão no README. [README](https://github.com/LeanFoundry/haven-lite#build-from-source)

## Problemas

[GitHub Issues](https://github.com/LeanFoundry/haven-lite/issues)

---

[Política de privacidade](../privacy-policy.html) · [Código-fonte](https://github.com/LeanFoundry/haven-lite) · [Ajude a traduzir](../translate.html)

Código aberto sob AGPL-3.0. Baseado no Haven, da GlassHaven e seus colaboradores. ([Haven](https://github.com/GlassHaven/Haven), [LICENSE](https://github.com/LeanFoundry/haven-lite/blob/main/LICENSE))
