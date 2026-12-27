---
layout: default
title: haven-lite
---

<p align="center" style="font-size:.9em">
  <a href="../">English</a> · <a href="../zh/">简体中文</a> · <a href="../es/">Español</a> · <a href="../fr/">Français</a> · <b>Deutsch</b> · <a href="../pt/">Português</a> · <a href="../ru/">Русский</a> · <a href="../ja/">日本語</a> · <a href="../ko/">한국어</a> · <a href="../ar/">العربية</a> · <a href="../hi/">हिन्दी</a> · <a href="../bn/">বাংলা</a>
</p>

haven-lite ist eine Android-App für den Fernzugriff: Terminals, entfernte Desktops und Dateien. Sie ist ein persönlicher Fork von Haven (GlassHaven), auf den Fernzugriff reduziert.

[Releases](https://github.com/LeanFoundry/haven-lite/releases)

## Funktionen

- **[Terminal](../features/terminal.md)** — SSH, Mosh und Eternal Terminal, serielle Konsolen über USB / Bluetooth / BLE, Wiederherstellung von tmux-Sitzungen, anpassbare Tastaturleiste.
- **[Desktops](../features/desktops.md)** — RDP mit Tastenerfassung und Geräteumleitung, VNC, SPICE, GLKVM / PiKVM.
- **[Dateien](../features/files-and-cloud.md)** — SFTP/SCP, SMB und Google Drive, Kopieren und Verschieben dazwischen, Editor, Vorschau, Archive, Ordnersynchronisation, DLNA.
- **[Verbindungen](../features/connections.md)** — Portweiterleitung (-L/-R/-D), Sprunghosts, SOCKS/HTTP-Proxys, Port-Knocking und SPA, SSH-Schlüssel und FIDO2.
- **[Reticulum](../features/reticulum.md)** — Shell, Dateiübertragung und Weiterleitung über ein Mesh-Netzwerk.
- **[USB-Weiterleitung](../features/usb.md)** — ein am Telefon angeschlossenes USB-Gerät per USB/IP oder usbredir an einen entfernten Rechner übergeben.
- **[Sicherheit](../features/security.md)** — Bildschirmsperre, Prüfung der Host-Schlüssel, verschlüsselte Sicherung, keine Telemetrie.

[Funktionen](../FEATURES.md)

## Nicht enthalten

Anders als Haven hat haven-lite keine KI- oder Agentenfunktionen, keine E-Mail, keine VPN-Tunnel, kein lokales Linux, keine Medienkonvertierung, keine Text- oder Code-Erkennung, keine Kamerafreigabe und keinen eingebauten Authenticator. Cloud-Speicher ist auf Google Drive und SFTP beschränkt.

## Varianten

full enthält alles; terminal ohne RDP, SPICE und Cloud-Speicher; storage ist terminal mit Cloud-Speicher.

## Aus dem Quellcode bauen

Voraussetzungen und Befehle stehen in der README. [README](https://github.com/LeanFoundry/haven-lite#build-from-source)

## Probleme melden

[GitHub Issues](https://github.com/LeanFoundry/haven-lite/issues)

---

[Datenschutzerklärung](../privacy-policy.html) · [Quellcode](https://github.com/LeanFoundry/haven-lite) · [Beim Übersetzen helfen](../translate.html)

Open Source unter AGPL-3.0. Basiert auf Haven von GlassHaven und dessen Mitwirkenden. ([Haven](https://github.com/GlassHaven/Haven), [LICENSE](https://github.com/LeanFoundry/haven-lite/blob/main/LICENSE))
