---
layout: default
title: haven-lite
---

<p align="center" style="font-size:.9em">
  <a href="../">English</a> · <a href="../zh/">简体中文</a> · <a href="../es/">Español</a> · <a href="../fr/">Français</a> · <a href="../de/">Deutsch</a> · <a href="../pt/">Português</a> · <a href="../ru/">Русский</a> · <a href="../ja/">日本語</a> · <a href="../ko/">한국어</a> · <b>العربية</b> · <a href="../hi/">हिन्दी</a> · <a href="../bn/">বাংলা</a>
</p>

haven-lite تطبيق Android للوصول عن بُعد: الطرفيات وأسطح المكتب البعيدة والملفات. وهو تفرّع شخصي من Haven من GlassHaven، مقتصر على الوصول عن بُعد.

[Releases](https://github.com/LeanFoundry/haven-lite/releases)

## الميزات

- **[الطرفية](../features/terminal.md)** — SSH وMosh وEternal Terminal، ووحدات تحكم تسلسلية عبر USB وBluetooth وBLE، واستعادة جلسات tmux، وشريط مفاتيح قابل للتخصيص.
- **[أسطح المكتب](../features/desktops.md)** — RDP مع التقاط المفاتيح وإعادة توجيه الأجهزة، وVNC وSPICE وGLKVM / PiKVM.
- **[الملفات](../features/files-and-cloud.md)** — SFTP/SCP وSMB وGoogle Drive، والنسخ والنقل بينها، ومحرر ومعاينة وأرشيفات ومزامنة المجلدات وDLNA.
- **[الاتصالات](../features/connections.md)** — إعادة توجيه المنافذ (-L/-R/-D)، ومضيفو القفز، ووكلاء SOCKS/HTTP، وطرق المنافذ وSPA، ومفاتيح SSH وFIDO2.
- **[Reticulum](../features/reticulum.md)** — صدفة ونقل ملفات وإعادة توجيه عبر شبكة متداخلة.
- **[توجيه USB](../features/usb.md)** — سلّم جهاز USB موصولًا بالهاتف إلى مضيف بعيد عبر USB/IP أو usbredir.
- **[الأمان](../features/security.md)** — قفل الشاشة، والتحقق من مفاتيح المضيف، ونسخ احتياطي مشفّر، بلا تتبّع.

[الميزات](../FEATURES.md)

## غير المتضمَّن

خلافًا لـ Haven، لا يحتوي haven-lite على ميزات الذكاء الاصطناعي أو الوكلاء، ولا البريد الإلكتروني، ولا أنفاق VPN، ولا نظام Linux محلي، ولا تحويل الوسائط، ولا مسح النصوص أو الرموز، ولا مشاركة الكاميرا، ولا أداة مصادقة مدمجة. التخزين السحابي مقتصر على Google Drive وSFTP.

## الإصدارات

full يضم كل شيء؛ terminal بلا RDP وSPICE والتخزين السحابي؛ storage هو terminal مع التخزين السحابي.

## البناء من المصدر

المتطلبات والأوامر موجودة في README. [README](https://github.com/LeanFoundry/haven-lite#build-from-source)

## المشكلات

[GitHub Issues](https://github.com/LeanFoundry/haven-lite/issues)

---

[سياسة الخصوصية](../privacy-policy.html) · [الشيفرة المصدرية](https://github.com/LeanFoundry/haven-lite) · [ساعد في الترجمة](../translate.html)

مفتوح المصدر برخصة AGPL-3.0. مبني على Haven من GlassHaven ومساهميه. ([Haven](https://github.com/GlassHaven/Haven), [LICENSE](https://github.com/LeanFoundry/haven-lite/blob/main/LICENSE))
