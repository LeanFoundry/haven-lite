---
layout: default
title: Desktops
---

# Desktops

Remote desktops in the Desktop tab: an RDP client, a VNC viewer, a SPICE client
and a GLKVM / PiKVM out-of-band console client.

## Desktop (RDP)

Remote Desktop Protocol client built on [IronRDP](https://github.com/Devolutions/IronRDP) via UniFFI Kotlin bindings. Connects to Windows Remote Desktop, xrdp (Linux), and GNOME Remote Desktop. **EGFX (MS-RDPEGFX) graphics-pipeline support** — ClearCodec and RemoteFX Progressive decoders, with a slow-path fallback for servers that don't negotiate it. Pinch-to-zoom, pan, keyboard with per-connection layout selection (`en-US`, `en-GB`, `de-DE`, `de-CH`, `fr-FR`, `fr-BE`, `fr-CH`, `es-ES`, `es-419`, `it-IT`, `pt-PT`, `pt-BR`, `sv-SE`, `pl-PL`, or automatic device locale), mouse input, and per-connection audio and device redirection (remote sound routing, microphone input redirection, two-way text clipboard sync, single-folder sharing and location forwarding). SSH tunnel support with auto-connect through saved SSH profiles. Saved connection profiles with optional stored password.

### Key capture

**Capture all keys** sends system keys such as Meta, Alt+Tab and Meta+D to the remote machine instead of Android. Android 16 QPR2 (API 36.1) and newer do this through the platform's keyboard-capture API. Where that is not enough, haven-lite asks you to turn on **haven-lite key capture** in Android's Accessibility settings. The service receives keys only while a session holds the capture and does not read screen content.

## Desktop (VNC)

Remote desktop viewer with RFB 3.8 protocol support. Pinch-to-zoom, two-finger pan and scroll, single-finger drag for window management, configurable touch click gestures (**Settings → Desktop**: bind long-press, two-finger tap, and three-finger tap to right-click, middle-click, left-click, or disabled across VNC, RDP, SPICE, and GLKVM), and soft keyboard with X11 KeySym mapping. Fullscreen mode with a corner hotspot for session controls. Connect directly or tunnel through SSH. Supports Raw, CopyRect, RRE, Hextile, and ZLib encodings. Security types: **None**, classic **VncAuth** (DES), **VeNCrypt** (security type 19) with TLSPlain/X509Plain/TLSVnc/X509Vnc/TLSNone/X509None/Plain sub-types — connects to wayvnc, TigerVNC, libvncserver, x11vnc and other servers that require a username alongside a password — and **Apple Remote Desktop** (security type 30) for macOS Screen Sharing. With a username set, the client logs into that macOS account, so the server shares the user's own desktop; a password-only VncAuth login is tied to no account, and current macOS answers it with a separate login-window session.

## Desktop (SPICE)

[SPICE](https://www.spice-space.org/) client for QEMU/KVM and libvirt virtual machines, built on a vendored Rust SPICE core exposed through UniFFI Kotlin bindings. The display channel decodes the SPICE image codecs — raw bitmap, **LZ**, **GLZ** and **ZLIB-GLZ** dictionary compression, and **QUIC** (SFALIC), plus the image cache — alongside server draw operations, hardware-cursor shape and position, and multiple display surfaces. Input covers the keyboard (with per-connection guest layout selection matching the RDP layout list), an absolute or server-relative pointer, mouse buttons and the scroll wheel. The viewer shares the VNC/RDP gestures. SSH tunnelling is supported: the app opens a local `-L` forward through a saved SSH profile and points the client at `127.0.0.1`.

## Desktop (GLKVM / PiKVM)

Out-of-band hardware KVM client for GL.iNet GLKVM units (a PiKVM `kvmd` fork) over HTTPS. Opens as a desktop tab alongside VNC, RDP, and SPICE: pulls full-resolution HDMI snapshots from `/streamer/snapshot` and sends touches, drags, scroll wheel notches, and keyboard input as USB HID events (`/api/hid/events/*`), so a phone can control a target machine with no software installed on it.

- **Trust-on-first-use TLS** — pins the unit's self-signed TLS certificate on first connect and can go through a per-profile SSH tunnel or SOCKS proxy.
- **Target keyboard layout table** — maps characters to physical key positions + `Shift` for UK or US target layouts, falling back to `hid/print` for non-ASCII characters.
- **Automatic horizontal pillarbox calibration** — detects black side bars on decoded frames and maps the pointer across the active desktop area.

---

[← All features](../FEATURES.md)
