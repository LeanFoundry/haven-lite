---
layout: default
title: Files & cloud storage
---

# Files & cloud storage

A file browser across local storage, SFTP/SCP, SMB, Google Drive and Reticulum.

## Files

Browse remote directories, upload files or entire folders, download, delete, rename, create directories, copy path, toggle hidden files, sort by name/size/date. **Multi-select** — long-press or tap **Select** to enter selection mode with a contextual action bar (copy, cut, permissions, delete). **Permissions editor** — octal field plus a 3×3 rwx checkbox grid, supported on SFTP/SCP/local (not SMB or cloud). **Built-in text editor** with syntax highlighting, find/replace, and terminal-matched theme. **Markdown preview** — tapping a `.md` file renders it (GitHub-flavoured: tables, task lists, alerts, strikethrough, autolinks) with an outline, copyable code blocks, and images that sit beside the document on the same backend. Relative links to other Markdown files open in place; network images are not fetched. **Archives** — open and extract archive files. **Cross-filesystem copy/move** — long-press → Copy/Cut, switch tab, Paste, with skip/replace for existing files.

## SMB

Browse Windows/Samba file shares, optionally through an SSH tunnel.

## Cloud storage

Google Drive through [rclone](https://rclone.org), with OAuth sign-in in the browser. SFTP and local folders are the other rclone backends. **Share link** — create a public URL for a Drive file. **Folder size** — recursive size calculation. **Folder sync** — copy, mirror, or move with include/exclude filters, size limits, bandwidth throttling, and dry-run preview. **Media streaming** — stream audio/video to another player through a local HTTP server. **DLNA server** — share cloud media with TVs on the local network.

---

[← All features](../FEATURES.md)
