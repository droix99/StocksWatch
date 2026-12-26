"""Makes the iOS texts out of the Android ones, so each translation is kept in one place. Run it before xcodegen."""
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

root = Path(__file__).resolve().parent
res = root.parent / "android/app/src/main/res"

# Where iOS works differently, or has a text of its own.
own = {
    "alert_info": {
        "en": "iOS decides when prices are checked in the background, so an alert can be hours late. A target price fires once, a daily move at most once a day.",
        "sl": "iOS sam odloči, kdaj se cene preverijo v ozadju, zato lahko alarm zamudi tudi več ur. Ciljna cena se sproži enkrat, dnevni premik največ enkrat na dan.",
        "hr": "iOS sam odlučuje kada se cijene provjeravaju u pozadini, pa alarm može kasniti i nekoliko sati. Ciljna cijena javlja se jednom, dnevni pomak najviše jednom na dan.",
        "de": "iOS entscheidet, wann Kurse im Hintergrund geprüft werden, daher kann ein Alarm Stunden später kommen. Ein Zielkurs löst einmal aus, eine Tagesbewegung höchstens einmal am Tag.",
        "it": "iOS decide quando controllare i prezzi in background, quindi un avviso può arrivare con ore di ritardo. Un prezzo obiettivo scatta una volta, una variazione al massimo una volta al giorno.",
        "es": "iOS decide cuándo se comprueban los precios en segundo plano, así que una alerta puede llegar con horas de retraso. Un precio objetivo salta una vez, una variación diaria como máximo una vez al día.",
    },
    "refresh_info": {
        "en": "iOS decides how often the widget and alerts refresh in the background. The arrow on the widget refreshes at once.",
        "sl": "Kako pogosto se v ozadju osvežijo widget in alarmi, odloči iOS. Puščica na widgetu osveži takoj.",
        "hr": "Koliko se često widget i alarmi osvježavaju u pozadini, odlučuje iOS. Strelica na widgetu osvježava odmah.",
        "de": "Wie oft Widget und Alarme im Hintergrund aktualisiert werden, entscheidet iOS. Der Pfeil im Widget aktualisiert sofort.",
        "it": "È iOS a decidere quanto spesso widget e avvisi si aggiornano in background. La freccia sul widget aggiorna subito.",
        "es": "iOS decide con qué frecuencia se actualizan el widget y las alertas en segundo plano. La flecha del widget actualiza al instante.",
    },
    "widget_no_group": {
        "en": "The widget cannot see your list, because the app was installed without App Groups. The app itself works normally.",
        "sl": "Widget ne vidi tvojega seznama, ker je aplikacija nameščena brez dovoljenja App Groups. Sama aplikacija deluje normalno.",
        "hr": "Widget ne vidi tvoj popis jer je aplikacija instalirana bez dozvole App Groups. Sama aplikacija radi normalno.",
        "de": "Das Widget sieht deine Liste nicht, weil die App ohne App Groups installiert wurde. Die App selbst funktioniert normal.",
        "it": "Il widget non vede la tua lista perché l’app è stata installata senza App Groups. L’app funziona normalmente.",
        "es": "El widget no ve tu lista porque la app se instaló sin App Groups. La app funciona con normalidad.",
    },
}
backup = [(" Android backup", " backup"), ("kopiji Android.", "kopiji."), ("Android sigurnosnoj", "sigurnosnoj"), ("Android-Backup", "Backup"), ("backup Android", "backup"), ("seguridad de Android", "seguridad")]


def ios(text: str) -> str:
    text = text.replace("\\'", "'").replace('\\"', '"')
    for a, b in backup:
        text = text.replace(a, b)
    text = re.sub(r"%(\d)\$s", r"%\1$@", text)
    text = re.sub(r"%(\d)\$d", r"%\1$ld", text)
    return text.replace('"', '\\"')


tables = {}
for lang in own["alert_info"]:
    folder = res / ("values" if lang == "en" else f"values-{lang}")
    tables[lang] = {e.get("name"): ios(e.text or "") for e in ET.parse(folder / "strings.xml").getroot() if e.tag == "string" and e.get("translatable") != "false"}
    tables[lang].update({key: texts[lang] for key, texts in own.items()})

used = set()
for file in root.rglob("*.swift"):
    source = file.read_text(encoding="utf-8")
    for call in re.findall(r'(?<![\w.])(?:t|button)\(([^)]*)', source):
        head = call.split('", ')[0] + '"' if '", ' in call else call
        used |= set(re.findall(r'"([a-z][a-z_0-9]+)"', head))
used |= {"range_hours", "range_day", "range_week", "range_month", "range_quarter", "range_ytd", "range_year", "range_years", "range_all", "price_open", "price_high", "price_low", "price_close"}

for lang, table in tables.items():
    missing = used - table.keys()
    leftover = [key for key in used - {"share_text"} if "Android" in table.get(key, "")]
    if missing or leftover:
        sys.exit(f"{lang}: missing {sorted(missing)}, still about Android {leftover}")
    folder = root / "Strings" / f"{lang}.lproj"
    folder.mkdir(parents=True, exist_ok=True)
    (folder / "Localizable.strings").write_text("".join(f'"{k}" = "{v}";\n' for k, v in sorted(table.items())), encoding="utf-8", newline="\n")
print(f"{len(tables)} languages, {len(used)} texts used")
