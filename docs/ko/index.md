---
layout: default
title: haven-lite
---

<p align="center" style="font-size:.9em">
  <a href="../">English</a> · <a href="../zh/">简体中文</a> · <a href="../es/">Español</a> · <a href="../fr/">Français</a> · <a href="../de/">Deutsch</a> · <a href="../pt/">Português</a> · <a href="../ru/">Русский</a> · <a href="../ja/">日本語</a> · <b>한국어</b> · <a href="../ar/">العربية</a> · <a href="../hi/">हिन्दी</a> · <a href="../bn/">বাংলা</a>
</p>

haven-lite는 Android 원격 접속 앱입니다. 터미널, 원격 데스크톱, 파일을 다룹니다. GlassHaven의 Haven을 개인적으로 포크해 원격 접속만 남겼습니다.

[Releases](https://github.com/LeanFoundry/haven-lite/releases)

## 기능

- **[터미널](../features/terminal.md)** — SSH, Mosh, Eternal Terminal, USB / Bluetooth / BLE 시리얼 콘솔, tmux 세션 복원, 설정 가능한 키보드 툴바.
- **[데스크톱](../features/desktops.md)** — 키 캡처와 장치 리디렉션을 지원하는 RDP, VNC, SPICE, GLKVM / PiKVM.
- **[파일](../features/files-and-cloud.md)** — SFTP/SCP, SMB, Google Drive, 서로 간의 복사와 이동, 편집기, 미리보기, 압축 파일, 폴더 동기화, DLNA.
- **[연결](../features/connections.md)** — 포트 포워딩(-L/-R/-D), 점프 호스트, SOCKS/HTTP 프록시, 포트 노킹과 SPA, SSH 키와 FIDO2.
- **[Reticulum](../features/reticulum.md)** — 메시 네트워크를 통한 셸, 파일 전송, 포워딩.
- **[USB 포워딩](../features/usb.md)** — 휴대전화에 연결한 USB 장치를 USB/IP 또는 usbredir로 원격 호스트에 넘깁니다.
- **[보안](../features/security.md)** — 화면 잠금, 호스트 키 확인, 암호화 백업, 원격 측정 없음.

[기능](../FEATURES.md)

## 포함되지 않는 기능

Haven과 달리 haven-lite에는 AI 및 에이전트 기능, 이메일, VPN 터널, 로컬 Linux 시스템, 미디어 변환, 문자·코드 스캔, 카메라 공유, 내장 인증기가 없습니다. 클라우드 저장소는 Google Drive와 SFTP만 지원합니다.

## 빌드 종류

full은 모든 기능 포함, terminal은 RDP·SPICE·클라우드 저장소 제외, storage는 terminal에 클라우드 저장소 추가.

## 소스에서 빌드

필요한 도구와 명령은 README에 있습니다. [README](https://github.com/LeanFoundry/haven-lite#build-from-source)

## 문제 보고

[GitHub Issues](https://github.com/LeanFoundry/haven-lite/issues)

---

[개인정보 처리방침](../privacy-policy.html) · [소스 코드](https://github.com/LeanFoundry/haven-lite) · [번역 돕기](../translate.html)

AGPL-3.0 오픈 소스입니다. GlassHaven과 기여자들의 Haven을 기반으로 합니다. ([Haven](https://github.com/GlassHaven/Haven), [LICENSE](https://github.com/LeanFoundry/haven-lite/blob/main/LICENSE))
