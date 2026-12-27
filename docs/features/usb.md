---
layout: default
title: USB device forwarding
---

# USB device forwarding

On an unrooted Android phone, only the app holding the runtime USB permission can
open a device. haven-lite holds that permission and re-exports an attached
USB/OTG device to a remote host, with no root.

A typical use is a **YubiKey**: plug it into the phone and use it for SSH/FIDO on
a machine that has no key of its own, with the **touch happening on the phone**.

> **Just want a serial terminal?** For a USB-serial adapter you don't need
> forwarding: add a **USB-serial console** connection (see
> [Serial consoles](terminal.md#serial-consoles-bluetooth-ble-usb)).

## Two protocols

- **USB/IP** — a userspace server on the phone, so a stock `usbip attach` on a
  Linux host imports the device as a real local device node. Every program there
  (`ssh`, `libfido2`, browsers) sees an ordinary USB device.
- **usbredir** — for a QEMU/KVM guest (`-device usb-redir`), without root on the
  host. It also carries isochronous devices such as webcams and USB audio.

## Auto-forward on connect (per profile)

In an SSH connection's editor there's a **"USB device forwarding"** picker
(below *Post-login command*). Pick the device — it's pinned by VID:PID, so it
survives a replug — and haven-lite, every time that profile connects:

1. resolves the VID:PID to the live device and opens it (USB permission prompt
   the first time),
2. starts the USB/IP server on the phone's loopback,
3. binds a remote `-R 3240` port-forward so the host reaches the phone's server
   at its own `127.0.0.1:3240` (and a `usbredir` export at `127.0.0.1:4000`), and
4. best-effort runs `usbip attach` on the host so the device comes up as a real
   node (e.g. `/dev/hidraw14`).

On disconnect it tears the forward down (which detaches the remote device as the
socket closes), stops the server, and closes the device.

## Use case — a phone-hosted YubiKey for a remote host

Forward the phone's YubiKey to a server and mint a hardware-backed SSH key there:

```bash
# on the remote host, with the key forwarded and attached:
ssh-keygen -t ed25519-sk -O device=/dev/hidraw14 -O application=ssh:example
```

The `makeCredential` and assertion run on the phone's key; you press the gold
contact on the phone to authorise.

## Hands-off attach (host sudoers)

Step 4 runs `sudo usbip attach` on the host, so for a fully automatic attach the
host needs passwordless sudo for just those commands. Drop this in
`/etc/sudoers.d/haven-usbip` (replace `ian` with your user; validate with
`sudo visudo -cf <file>` before installing):

```
Cmnd_Alias HAVEN_USBIP = /usr/sbin/modprobe vhci_hcd, \
                         /usr/bin/usbip attach *, \
                         /usr/bin/usbip detach *, \
                         /usr/bin/usbip port

ian ALL=(root) NOPASSWD: HAVEN_USBIP
```

It grants passwordless sudo for **only** those four commands — not general root.
`usbip` and `modprobe vhci_hcd` have a small blast radius (attach a remote USB
device / load one fixed module). Paths may differ on your distro (`command -v
usbip modprobe`).

## Without the sudoers — manual attach

If the host has no passwordless sudo for `usbip`, the connect still brings the
export and the tunnel up; it just can't attach for you. haven-lite logs the exact
command to run on the host:

```bash
sudo bash -c 'modprobe vhci_hcd; usbip attach -r 127.0.0.1 -b <busid>'
```

(`<busid>` is shown in the log, e.g. `1-2`.) Detach again with `sudo usbip detach
-p <port>`, or just disconnect the profile.

## Caveats

- **`ssh-keygen` needs `-O device=/dev/hidrawN`.** OpenSSH's `sk-helper` does a
  multi-device "touch to select" probe when no device is named, and that probe
  stalls over the bridge. Naming the device skips it. `fido2-cred -M
  /dev/hidrawN` and `fido2-token` work without the flag.
- **Verified for FIDO/CTAPHID (YubiKey) and CDC serial (ESP32-S3
  USB-Serial/JTAG).** A composite FIDO key exports interface 0 only — its CCID
  interface would starve FIDO on Android's serialized connection — but every
  other device exports all its interfaces, so a USB-serial adapter binds
  `cdc_acm` on the host and `esptool flash_id` connects, uploads the stub, and
  reads flash over the bridge. Other device classes are still untested.
- **USB/IP needs the host's `vhci-hcd` kernel module.** `usbredir` does not.

## Security

Every device-open is consent-gated, and the sudoers grant is narrowly scoped to
the attach/detach/port/modprobe commands — never general root. Nothing in the
USB/IP path bypasses Android's USB-permission model.

---

[← All features](../FEATURES.md)
