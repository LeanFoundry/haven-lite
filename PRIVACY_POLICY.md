# Privacy Policy

**haven-lite, an Android remote access app**

Last updated: 27 December 2026

## Data collection

haven-lite has no analytics, crash reporting or advertising SDKs, and no account or server run by this project. The project receives no data from the app.

## What haven-lite stores on your device

- Connection profiles: host names, ports, user names and any passwords you save.
- SSH keys and age identities you generate or import.
- Accepted SSH host keys and TLS certificates.
- Settings, workspaces and sync configurations.
- A connection log. With verbose logging it can include host names and user names.

The data stays in the app's private storage. Android cloud backup is off for this app. A backup file leaves the device only when you export it and move it.

## Network activity

haven-lite connects to the servers you configure, and to these services when you use the matching feature:

- Network scan: probes your local network, or a jump host's network, for SSH and SMB servers.
- Google Drive: signs in with Google and exchanges your files with Google's servers through rclone.
- step-ca certificates: contacts your CA and its OpenID Connect identity provider.
- Reticulum: connects to the gateways you configure.
- SPA with "Resolve public IP": asks api.ipify.org for your public IP address.
- Extra terminal fonts: downloads them from cdn.jsdelivr.net when you pick one.
- Update check (off by default, also available as a manual check): asks the GitHub API for the latest haven-lite release and downloads the APK from GitHub if you accept.
- Media streaming, DLNA sharing and USB forwarding: open a server on the phone that other devices or your remote host can reach while the feature runs.

Those services see your IP address and handle it under their own policies. Protocols without encryption that you choose, such as telnet, or VNC without TLS or an SSH tunnel, send data in the clear.

## Permissions

- Internet and network state: connect to servers.
- Foreground service, notifications, wake lock and battery optimisation exemption: keep sessions running in the background.
- Run at startup: resumes scheduled backup checks after a restart, if you turned them on.
- Biometric: app lock and security-chip keys.
- NFC and USB: hardware security keys and USB devices.
- Bluetooth: serial consoles.
- Location: forwarding your location to an RDP session, and Bluetooth LE scanning on Android 11 and older.
- Microphone: sending audio to an RDP session.
- Keyboard capture, and the optional "haven-lite key capture" accessibility service: send system keys to a remote desktop. The service receives keys only while a session holds the capture and cannot read screen content.
- Write secure settings: only if you grant it over adb; turns the key capture service back on.
- All files access and storage: browse and transfer local files.
- Install packages: install an update you downloaded in the app.
- Wi-Fi multicast: local network discovery.

Other apps can reach haven-lite through its documents provider, share sheet, links, Tasker-compatible plugin and Shizuku integration. Voice input hands speech to the speech recognition app installed on your device.

## Source and contact

haven-lite is open source under AGPL-3.0: https://github.com/LeanFoundry/haven-lite. Questions go to https://github.com/LeanFoundry/haven-lite/issues.
