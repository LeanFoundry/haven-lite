<p align="center">
  <img src="fastlane/metadata/android/en-US/images/icon.png" width="80" alt="haven-lite icon" />
</p>

<h1 align="center">haven-lite</h1>

haven-lite is an Android remote access app: terminals, remote desktops and files. It is a personal fork of [Haven](https://github.com/GlassHaven/Haven) by GlassHaven, trimmed to remote access.

[Releases](https://github.com/LeanFoundry/haven-lite/releases) · [Site](https://leanfoundry.github.io/haven-lite/) · [Issues](https://github.com/LeanFoundry/haven-lite/issues)

## How it differs from Haven

haven-lite has its own application id, `io.github.leanfoundry.havenlite`, so it installs beside Haven. It removes:

- AI chat, the MCP server and agent features
- email
- VPN tunnels and the TLS (stunnel) connection type
- the local Linux system (PRoot, chroot, UML, QEMU, Wayland, local desktops and apps, USB drive VM)
- FFmpeg (HLS streaming, media conversion, image tools)
- OCR and QR/barcode scanning
- RDP camera sharing and the camera permission
- the built-in authenticator (you type one-time codes yourself)
- rclone backends other than Google Drive, SFTP and local folders

## Install

Download `haven-lite-<version>-arm64-release.apk` from [Releases](https://github.com/LeanFoundry/haven-lite/releases) and open it on the phone. Android asks you to allow installs from that source.

Every release is signed with the same key. Its certificate SHA-256 fingerprint:

```
C4:81:87:4A:22:D9:E5:35:31:30:D5:7A:DE:C4:0E:00:5D:7A:98:F3:AF:17:83:4B:B4:E5:ED:48:28:E5:33:CD
```

To move from Haven, export a backup in Haven and restore it in haven-lite. The two apps don't share data.

## Features

- **[Terminal](docs/features/terminal.md):** SSH, Mosh and Eternal Terminal, USB, Bluetooth and BLE serial consoles, telnet, Android and Shizuku shells, tmux-aware session restore, configurable keyboard toolbar.
- **[Desktops](docs/features/desktops.md):** RDP with key capture, sound, microphone, location, clipboard and a shared folder; VNC; SPICE; GLKVM / PiKVM.
- **[Files](docs/features/files-and-cloud.md):** SFTP/SCP, SMB and Google Drive, copy and move between them, editor, preview, archives, folder sync, DLNA sharing.
- **[Connections](docs/features/connections.md):** port forwarding (-L/-R/-D), jump hosts, SOCKS and HTTP proxies, port knocking and SPA, SSH keys, FIDO2 hardware keys, step-ca.
- **[Reticulum](docs/features/reticulum.md):** shell, file transfer and forwarding over a mesh network.
- **[USB](docs/features/usb.md):** forward a phone-attached USB device to a remote host with USB/IP or usbredir.
- **[Security](docs/features/security.md):** screen lock, host key verification, encrypted backup, no telemetry.

The [feature index](docs/FEATURES.md) has the details. The UI is translated; see [Languages](docs/features/i18n.md).

## Flavours

| Flavour | Contents |
|---|---|
| `full` | Everything |
| `terminal` | No RDP, SPICE or cloud storage |
| `storage` | `terminal` plus Google Drive / rclone storage |

Each is built for `arm64`, `armv7` and `x64`. All three use the same application id and version code. Android 8.0 (API 26) or newer.

## Build from source

You need:

- JDK 21
- Android SDK and NDK r29 (`29.0.14206865`)
- [Rust](https://rustup.rs/) 1.94.1 with Android targets, and `cargo-ndk`
- [Go](https://go.dev/dl/) 1.27, `gomobile` and `gobind`

```bash
git clone --recurse-submodules https://github.com/LeanFoundry/haven-lite.git
cd haven-lite
./gradlew :app:assembleArm64FullDebug -PtargetAbi=arm64
```

The APK lands in `app/build/outputs/apk/arm64Full/debug/`. Replace `Full` with `Terminal` or `Storage` for the other flavours.

## Documentation

- [Features](docs/FEATURES.md)
- [Backup file format](docs/backup-format.md)
- [Privacy policy](PRIVACY_POLICY.md)
- [Security reports](SECURITY.md)
- [Release process](RELEASE.md)

## Licence and credit

[AGPL-3.0](LICENSE), the same licence as upstream. haven-lite is built on [Haven](https://github.com/GlassHaven/Haven) by GlassHaven and its contributors; most of the code is theirs. It also builds on [IronRDP](https://github.com/Devolutions/IronRDP), [rclone](https://rclone.org), [JSch](https://github.com/mwiede/jsch), [smbj](https://github.com/hierynomus/smbj), [ConnectBot termlib](https://github.com/connectbot/termlib), [reticulum-kt](https://github.com/GlassOnTin/reticulum-kt), [rnsh-kt](https://github.com/GlassOnTin/rnsh-kt) and [Jetpack Compose](https://developer.android.com/jetpack/compose).
