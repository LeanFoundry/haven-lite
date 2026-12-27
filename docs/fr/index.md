---
layout: default
title: haven-lite
---

<p align="center" style="font-size:.9em">
  <a href="../">English</a> · <a href="../zh/">简体中文</a> · <a href="../es/">Español</a> · <b>Français</b> · <a href="../de/">Deutsch</a> · <a href="../pt/">Português</a> · <a href="../ru/">Русский</a> · <a href="../ja/">日本語</a> · <a href="../ko/">한국어</a> · <a href="../ar/">العربية</a> · <a href="../hi/">हिन्दी</a> · <a href="../bn/">বাংলা</a>
</p>

haven-lite est une application Android d’accès à distance : terminaux, bureaux à distance et fichiers. C’est un fork personnel de Haven, de GlassHaven, réduit à l’accès à distance.

[Releases](https://github.com/LeanFoundry/haven-lite/releases)

## Fonctionnalités

- **[Terminal](../features/terminal.md)** — SSH, Mosh et Eternal Terminal, consoles série USB / Bluetooth / BLE, restauration des sessions tmux, barre de clavier configurable.
- **[Bureaux](../features/desktops.md)** — RDP avec capture des touches et redirection de périphériques, VNC, SPICE, GLKVM / PiKVM.
- **[Fichiers](../features/files-and-cloud.md)** — SFTP/SCP, SMB et Google Drive, copie et déplacement entre eux, éditeur, aperçu, archives, synchronisation de dossiers, DLNA.
- **[Connexions](../features/connections.md)** — redirection de ports (-L/-R/-D), hôtes de rebond, proxys SOCKS/HTTP, port knocking et SPA, clés SSH et FIDO2.
- **[Reticulum](../features/reticulum.md)** — shell, transfert de fichiers et redirection sur un réseau maillé.
- **[Redirection USB](../features/usb.md)** — confiez un périphérique USB branché au téléphone à un hôte distant via USB/IP ou usbredir.
- **[Sécurité](../features/security.md)** — verrouillage d’écran, vérification des clés d’hôte, sauvegarde chiffrée, aucune télémétrie.

[Fonctionnalités](../FEATURES.md)

## Non inclus

Par rapport à Haven, haven-lite n’a ni fonctions d’IA ou d’agents, ni e-mail, ni tunnels VPN, ni système Linux local, ni conversion multimédia, ni analyse de texte ou de codes, ni partage de caméra, ni authentificateur intégré. Le stockage cloud se limite à Google Drive et SFTP.

## Variantes

full contient tout ; terminal omet RDP, SPICE et le cloud ; storage ajoute le cloud à terminal.

## Compiler depuis les sources

Les prérequis et les commandes sont dans le README. [README](https://github.com/LeanFoundry/haven-lite#build-from-source)

## Tickets

[GitHub Issues](https://github.com/LeanFoundry/haven-lite/issues)

---

[Politique de confidentialité](../privacy-policy.html) · [Code source](https://github.com/LeanFoundry/haven-lite) · [Aider à traduire](../translate.html)

Open source sous AGPL-3.0. Basé sur Haven, de GlassHaven et ses contributeurs. ([Haven](https://github.com/GlassHaven/Haven), [LICENSE](https://github.com/LeanFoundry/haven-lite/blob/main/LICENSE))
