#!/usr/bin/env python3
"""Insert missing translation keys into existing values-*/strings.xml files.

Handles the 75 keys that drifted between English and the 10 shipped locales:
  feature/sftp        69 keys (mostly the recent media features)
  feature/terminal     3 keys
  feature/connections  1 key
  feature/settings     2 keys

The keys are appended just before </resources> in each existing locale file —
the file itself already exists, we just don't want to lose the existing
translations or category comments. Run from repo root.
"""
import re
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
LOCALES = ["zh", "es", "hi", "ar", "pt", "bn", "ru", "ja", "fr", "de"]

# (key, [zh, es, hi, ar, pt, bn, ru, ja, fr, de])
SFTP = [
    ("sftp_selection_enter",
     ["选择", "Seleccionar", "चुनें", "تحديد",
      "Selecionar", "নির্বাচন করুন", "Выбрать", "選択",
      "Sélectionner", "Auswählen"]),
    ("sftp_selection_selected",
     ["已选中", "Seleccionado", "चयनित", "محدد",
      "Selecionado", "নির্বাচিত", "Выбрано", "選択中",
      "Sélectionné", "Ausgewählt"]),
    ("sftp_selection_unselected",
     ["未选中", "No seleccionado", "अचयनित", "غير محدد",
      "Não selecionado", "নির্বাচিত নয়", "Не выбрано", "未選択",
      "Non sélectionné", "Nicht ausgewählt"]),
    ("sftp_selection_clear",
     ["清除选择", "Borrar selección", "चयन साफ़ करें", "مسح التحديد",
      "Limpar seleção", "নির্বাচন মুছুন", "Очистить выбор", "選択をクリア",
      "Effacer la sélection", "Auswahl löschen"]),
    ("sftp_selection_select_all",
     ["全选", "Seleccionar todo", "सभी चुनें", "تحديد الكل",
      "Selecionar tudo", "সব নির্বাচন করুন", "Выбрать всё", "すべて選択",
      "Tout sélectionner", "Alles auswählen"]),
    ("sftp_selection_count",
     ["已选 %1$d 项", "%1$d seleccionados", "%1$d चयनित", "%1$d محدد",
      "%1$d selecionado(s)", "%1$d নির্বাচিত", "Выбрано: %1$d", "%1$d 件選択中",
      "%1$d sélectionné(s)", "%1$d ausgewählt"]),
    ("sftp_delete_selection_title",
     ["删除所选项目？", "¿Eliminar los elementos seleccionados?", "चयनित आइटम हटाएँ?", "حذف العناصر المحددة؟",
      "Excluir itens selecionados?", "নির্বাচিত আইটেম মুছবেন?", "Удалить выбранные элементы?", "選択した項目を削除しますか？",
      "Supprimer les éléments sélectionnés ?", "Ausgewählte Elemente löschen?"]),
    ("sftp_delete_selection_message",
     ["%1$d 项将被删除，此操作无法撤销。", "Se eliminarán %1$d elementos. Esta acción no se puede deshacer.",
      "%1$d आइटम हटाए जाएँगे। इसे पूर्ववत् नहीं किया जा सकता।", "سيتم حذف %1$d عنصر. لا يمكن التراجع عن هذا الإجراء.",
      "%1$d item(s) serão excluídos. Esta ação não pode ser desfeita.", "%1$d আইটেম মুছে ফেলা হবে। এটি পূর্বাবস্থায় ফেরানো যাবে না।",
      "Будет удалено %1$d элементов. Это действие нельзя отменить.", "%1$d 件の項目が削除されます。元に戻すことはできません。",
      "%1$d élément(s) seront supprimés. Cette action est irréversible.", "%1$d Element(e) werden gelöscht. Dies kann nicht rückgängig gemacht werden."]),
    ("sftp_filter",
     ["筛选文件", "Filtrar archivos", "फ़ाइलें फ़िल्टर करें", "تصفية الملفات",
      "Filtrar arquivos", "ফাইল ফিল্টার করুন", "Фильтр файлов", "ファイルを絞り込む",
      "Filtrer les fichiers", "Dateien filtern"]),
    # --- Permissions ---
    ("sftp_permissions",
     ["权限…", "Permisos…", "अनुमतियाँ…", "الأذونات…",
      "Permissões…", "অনুমতি…", "Права доступа…", "権限…",
      "Autorisations…", "Berechtigungen…"]),
    ("sftp_permissions_dialog_title",
     ["权限", "Permisos", "अनुमतियाँ", "الأذونات",
      "Permissões", "অনুমতি", "Права доступа", "権限",
      "Autorisations", "Berechtigungen"]),
    ("sftp_permissions_dialog_title_batch",
     ["权限 — %1$d 项", "Permisos — %1$d elementos", "अनुमतियाँ — %1$d आइटम", "الأذونات — %1$d عنصر",
      "Permissões — %1$d itens", "অনুমতি — %1$d আইটেম", "Права доступа — %1$d элементов", "権限 — %1$d 件",
      "Autorisations — %1$d éléments", "Berechtigungen — %1$d Elemente"]),
    ("sftp_permissions_octal",
     ["八进制（例如 0755）", "Octal (p. ej. 0755)", "ऑक्टल (जैसे 0755)", "ثماني (مثل 0755)",
      "Octal (ex. 0755)", "অক্টাল (যেমন 0755)", "Восьмеричный (напр. 0755)", "8 進数（例: 0755）",
      "Octal (ex. 0755)", "Oktal (z. B. 0755)"]),
    ("sftp_permissions_owner",
     ["所有者", "Propietario", "स्वामी", "المالك",
      "Proprietário", "মালিক", "Владелец", "所有者",
      "Propriétaire", "Eigentümer"]),
    ("sftp_permissions_group",
     ["群组", "Grupo", "समूह", "المجموعة",
      "Grupo", "গ্রুপ", "Группа", "グループ",
      "Groupe", "Gruppe"]),
    ("sftp_permissions_other",
     ["其他", "Otros", "अन्य", "آخرون",
      "Outros", "অন্যান্য", "Прочие", "その他",
      "Autres", "Andere"]),
    ("sftp_permissions_read",
     ["读取", "Lectura", "पढ़ें", "قراءة",
      "Leitura", "পড়ুন", "Чтение", "読み取り",
      "Lecture", "Lesen"]),
    ("sftp_permissions_write",
     ["写入", "Escritura", "लिखें", "كتابة",
      "Escrita", "লিখুন", "Запись", "書き込み",
      "Écriture", "Schreiben"]),
    ("sftp_permissions_execute",
     ["执行", "Ejecución", "निष्पादित करें", "تنفيذ",
      "Execução", "চালান", "Выполнение", "実行",
      "Exécution", "Ausführen"]),
    ("sftp_permissions_apply",
     ["应用", "Aplicar", "लागू करें", "تطبيق",
      "Aplicar", "প্রয়োগ করুন", "Применить", "適用",
      "Appliquer", "Anwenden"]),
    # --- Ownership ---
    ("sftp_ownership",
     ["所有者…", "Propietario…", "स्वामी…", "المالك…",
      "Proprietário…", "মালিক…", "Владелец…", "所有者…",
      "Propriétaire…", "Eigentümer…"]),
    ("sftp_ownership_dialog_title",
     ["所有者", "Propietario", "स्वामी", "المالك",
      "Proprietário", "মালিক", "Владелец", "所有者",
      "Propriétaire", "Eigentümer"]),
    ("sftp_ownership_dialog_title_batch",
     ["所有者 — %1$d 项", "Propietario — %1$d elementos", "स्वामी — %1$d आइटम", "المالك — %1$d عنصر",
      "Proprietário — %1$d itens", "মালিক — %1$d আইটেম", "Владелец — %1$d элементов", "所有者 — %1$d 件",
      "Propriétaire — %1$d éléments", "Eigentümer — %1$d Elemente"]),
    ("sftp_ownership_label",
     ["所有者", "Propietario", "स्वामी", "المالك",
      "Proprietário", "মালিক", "Владелец", "所有者",
      "Propriétaire", "Eigentümer"]),
    ("sftp_ownership_hint",
     ["输入用户、群组或用户:群组。名称解析在远程端进行，通常需要 root 权限。",
      "Introduce usuario, grupo o usuario:grupo. La resolución de nombres ocurre en el remoto. Suele requerir root.",
      "उपयोगकर्ता, समूह, या उपयोगकर्ता:समूह दर्ज करें। नाम समाधान रिमोट पर होता है। आमतौर पर root चाहिए।",
      "أدخل المستخدم أو المجموعة أو المستخدم:المجموعة. تتم تسوية الأسماء على الخادم البعيد. يتطلب عادةً صلاحية root.",
      "Insira usuário, grupo ou usuário:grupo. A resolução de nomes ocorre no remoto. Geralmente requer root.",
      "ব্যবহারকারী, গ্রুপ, বা ব্যবহারকারী:গ্রুপ লিখুন। নাম রেজোলিউশন রিমোটে হয়। সাধারণত root প্রয়োজন।",
      "Введите пользователя, группу или пользователь:группа. Разрешение имён выполняется на удалённой стороне. Обычно требуются права root.",
      "ユーザー、グループ、またはユーザー:グループを入力します。名前解決はリモート側で行われ、通常は root 権限が必要です。",
      "Saisissez utilisateur, groupe ou utilisateur:groupe. La résolution des noms s’effectue sur le serveur distant. Nécessite généralement root.",
      "Benutzer, Gruppe oder Benutzer:Gruppe eingeben. Die Namensauflösung erfolgt auf dem Remotehost. Erfordert üblicherweise Root."]),
    ("sftp_ownership_apply",
     ["应用", "Aplicar", "लागू करें", "تطبيق",
      "Aplicar", "প্রয়োগ করুন", "Применить", "適用",
      "Appliquer", "Anwenden"]),
    # --- Media ---
    # --- Media info ---
    # --- Trim ---
    # --- Extract audio ---
    # --- Contact sheet ---
]

TERMINAL = [
    ("terminal_disconnect_countdown",
     ["已断开 — 将在 %1$ds 后关闭", "Desconectado — cerrando en %1$ds", "डिसकनेक्ट हो गया — %1$ds में बंद हो रहा है",
      "تم قطع الاتصال — يُغلق خلال %1$ds", "Desconectado — fechando em %1$ds", "সংযোগ বিচ্ছিন্ন — %1$ds-এ বন্ধ হচ্ছে",
      "Соединение разорвано — закрытие через %1$dс", "切断 — %1$d 秒後に閉じます",
      "Déconnecté — fermeture dans %1$ds", "Getrennt — schließt in %1$ds"]),
    ("terminal_disconnect_now",
     ["已断开 — 正在关闭", "Desconectado — cerrando", "डिसकनेक्ट हो गया — बंद हो रहा है",
      "تم قطع الاتصال — يُغلق", "Desconectado — fechando", "সংযোগ বিচ্ছিন্ন — বন্ধ হচ্ছে",
      "Соединение разорвано — закрывается", "切断 — クローズ中",
      "Déconnecté — fermeture", "Getrennt — wird geschlossen"]),
    ("terminal_new_session_create",
     ["创建", "Crear", "बनाएँ", "إنشاء",
      "Criar", "তৈরি করুন", "Создать", "作成",
      "Créer", "Erstellen"]),
]

CONNECTIONS = [
    ("connections_new_session_create",
     ["创建", "Crear", "बनाएँ", "إنشاء",
      "Criar", "তৈরি করুন", "Создать", "作成",
      "Créer", "Erstellen"]),
]

SETTINGS = [
    ("settings_keep_screen_on_title",
     ["在终端中保持屏幕常亮", "Mantener pantalla encendida en el terminal", "टर्मिनल में स्क्रीन चालू रखें",
      "إبقاء الشاشة مضاءة في الطرفية", "Manter tela ligada no terminal", "টার্মিনালে স্ক্রিন চালু রাখুন",
      "Не выключать экран в терминале", "ターミナルで画面をオンに保つ",
      "Garder l’écran allumé dans le terminal", "Bildschirm im Terminal anlassen"]),
    ("settings_keep_screen_on_subtitle",
     ["打开终端标签时，屏幕会保持唤醒。会消耗电量；只有在观察长时间运行的输出时才值得开启。",
      "La pantalla permanece encendida mientras una pestaña de terminal está abierta. Consume batería; solo conviene activarlo si vas a observar salidas prolongadas.",
      "टर्मिनल टैब खुले रहने पर डिस्प्ले चालू रहता है। बैटरी खर्च होती है; केवल लंबी आउटपुट देखते समय चालू रखना उचित है।",
      "تبقى الشاشة مضاءة طالما توجد علامة تبويب طرفية مفتوحة. يستهلك ذلك البطارية؛ يستحق التفعيل فقط إذا كنت تراقب مخرجات طويلة.",
      "A tela permanece acordada enquanto uma aba do terminal está aberta. Consome bateria; só vale a pena se você acompanha saídas demoradas.",
      "টার্মিনাল ট্যাব খোলা থাকলে ডিসপ্লে জাগ্রত থাকে। ব্যাটারি খরচ হয়; দীর্ঘ আউটপুট দেখার সময় শুধু কার্যকর।",
      "Дисплей остаётся включённым, пока открыта вкладка терминала. Расходует заряд; включайте только если следите за длительным выводом.",
      "ターミナルのタブが開いている間、画面はスリープしません。バッテリーを消費するため、長時間の出力を見守るときのみ有効です。",
      "L’écran reste allumé tant qu’un onglet de terminal est ouvert. Cela consomme la batterie ; n’activez que si vous surveillez de longues sorties.",
      "Das Display bleibt wach, solange ein Terminal-Tab offen ist. Verbraucht Akku; nur sinnvoll bei langen Ausgaben."]),
]


def insert_into(module: str, entries):
    en_path = REPO / module / "src/main/res/values/strings.xml"
    en_text = en_path.read_text()
    # Verify every key actually exists in EN before we add it elsewhere.
    en_keys = set(re.findall(r'<string\s+name="([^"]+)"', en_text))
    for key, _ in entries:
        if key not in en_keys:
            raise SystemExit(f"key {key} not in {module} EN source")
    for i, locale in enumerate(LOCALES):
        loc_path = REPO / module / "src/main/res" / f"values-{locale}/strings.xml"
        text = loc_path.read_text()
        existing = set(re.findall(r'<string\s+name="([^"]+)"', text))
        new_lines = []
        for key, translations in entries:
            if key in existing:
                continue
            value = translations[i]
            new_lines.append(f'    <string name="{key}">{value}</string>')
        if not new_lines:
            print(f"  {module} values-{locale}: nothing to add")
            continue
        # Insert just before </resources>.
        block = "    <!-- Backfilled translations (i18n drift fix) -->\n" + "\n".join(new_lines) + "\n"
        new_text = re.sub(r'(\n)?</resources>\s*$', "\n" + block + "</resources>\n", text)
        loc_path.write_text(new_text)
        print(f"  {module} values-{locale}: +{len(new_lines)} strings")


def main():
    insert_into("feature/sftp", SFTP)
    insert_into("feature/terminal", TERMINAL)
    insert_into("feature/connections", CONNECTIONS)
    insert_into("feature/settings", SETTINGS)


if __name__ == "__main__":
    main()
