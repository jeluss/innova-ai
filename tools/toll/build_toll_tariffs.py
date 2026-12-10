#!/usr/bin/env python3
"""
Builds data/toll/src/main/assets/toll_tariffs.json from the OFFICIAL toll tariff documents.

Sources (verified 2026-12-10, see docs/API_RESEARCH.md §13):
  * KGM "Otoyol ve Köprü Geçiş Ücretleri" index:
      https://www.kgm.gov.tr/Sayfalar/KGM/SiteTr/Otoyollar/UcretlerYeni.aspx
    which links one PDF per bridge / motorway under
      https://www.kgm.gov.tr/SiteCollectionDocuments/KGMdocuments/Otoyollar/OtoyolKopruUcret/2026Gecis_Ucret/
  * Avrasya Tüneli (operator site, not on the KGM list): JSON used by https://www.avrasyatuneli.com/ucretlendirme/
      GET https://www.avrasyatuneli.com/api/toll/priceHtml   (header X-Bone-Language: TR)

Only vehicle class 1 (otomobil: two axles, wheelbase < 3.20 m) is extracted. Nothing is estimated or interpolated:
every price in the output is a cell printed in the source document. Cells are skipped (never invented) when the
document does not give them (U-turn / same-station cells are skipped on purpose).

Usage (needs Python 3.10+, pdfplumber):
  python3 -I tools/toll/build_toll_tariffs.py --download --pdf-dir /tmp/kgm-pdf \
      --avrasya-json /tmp/avrasya.json --out data/toll/src/main/assets/toll_tariffs.json
  --download       fetch the PDFs listed below into --pdf-dir (else they must already be there)
  --fetch-avrasya  fetch the Avrasya JSON into --avrasya-json
  --check-kgm N    cross-check N random pairs per KGM motorway against https://vatandas.kgm.gov.tr/Toll
                   (KGM's own fare query form; slow on purpose, 1 request/s)

The script fails loudly when a document's layout no longer matches (row/column counts, effective date), so a new
tariff year cannot silently produce a wrong table.
"""
from __future__ import annotations

import argparse
import datetime as dt
import hashlib
import html
import json
import os
import random
import re
import sys
import time
import urllib.parse
import urllib.request
from pathlib import Path

import pdfplumber

USER_AGENT = "INNOVA-Drive/1.0 (Android; personal car media app)"
INDEX_URL = "https://www.kgm.gov.tr/Sayfalar/KGM/SiteTr/Otoyollar/UcretlerYeni.aspx"
PDF_BASE = "https://www.kgm.gov.tr/SiteCollectionDocuments/KGMdocuments/Otoyollar/OtoyolKopruUcret/2026Gecis_Ucret/"
AVRASYA_PAGE = "https://www.avrasyatuneli.com/ucretlendirme/"
AVRASYA_API = "https://www.avrasyatuneli.com/api/toll/priceHtml"

PRICE_RE = re.compile(r"^(?:\d{1,3}(?:\.\d{3})+|\d+),\d{2}$")
DATE_RE = re.compile(r"(\d{2})[/.](\d{2})[/.](\d{4})\s*[Ss]aat\s*00:00")
STOP_DEFAULT = r"A[CÇ]IKLAMA|Notlar|^Not\s*[:1]|Ücretlere KDV|^\*\s*KDV|^SGS\b|Serbest Geçiş"
LABEL_STOPWORDS = {"İSTASYON", "SINIF", "ARAÇ", "SINIFI", "Giriş", "/", "Çıkış", "Sınıf", "İstasyon", "GİRİŞ",
                   "GİŞELERİ", "ÇIKIŞ", "km"}
KEEP_UPPER = {"OSB", "SGS", "TEM", "KMO", "D100"}

EUROPE_YSS = {"Fenertepe", "Işıklar", "Ağaçlı", "Odayeri", "Uskumruköy"}  # European side of the YSS bridge

# ------------------------------------------------------------------------------------------------ sources
CROSSINGS = [
    # (pdf, id, name, kind, operator)
    ("1-15Temmuz-FSM.pdf", "15temmuz", "15 Temmuz Şehitler Köprüsü", "BRIDGE", "KGM"),
    ("1-15Temmuz-FSM.pdf", "fsm", "Fatih Sultan Mehmet Köprüsü", "BRIDGE", "KGM"),
    ("2-Osmangazi.pdf", "osmangazi", "Osmangazi Köprüsü", "BRIDGE", "BOT"),
    ("3-YSSKoprusu.pdf", "yss", "Yavuz Sultan Selim Köprüsü", "BRIDGE", "BOT"),
    ("4-1915Canakkale.pdf", "canakkale1915", "1915 Çanakkale Köprüsü", "BRIDGE", "BOT"),
]


def _osmangazi_rules(entry: str, exit_: str) -> dict:
    # Source note (12-Gebze-Orhangazi-Izmir.pdf): İstanbul→İzmir: bridge fee at the bridge gate, motorway part at the
    # exit gate; İzmir→İstanbul: the bridge gate charges bridge + motorway together.
    if entry == "Osmangazi Köprüsü (İzmir Yönü)":
        return {"requires": ["osmangazi"]}
    if exit_ == "Osmangazi Köprüsü (İstanbul Yönü)":
        return {"includes": ["osmangazi"]}
    return {}


def _yss_rules(entry: str, exit_: str) -> dict:
    # Source note (13-YSSKuzeyCevreYolu.pdf): "Köprü Geçiş Ücreti İçermektedir." Only trips between the two shores cross.
    return {"includes": ["yss"]} if (entry in EUROPE_YSS) != (exit_ in EUROPE_YSS) else {}


def _canakkale_rules(entry: str, exit_: str) -> dict:
    # G-5 is the bridge plaza; G-4 → G-5 equals the bridge tariff in every class (2.635 / 2.925 / 5.560 ...).
    g5 = "1915 Çanakkale Köprüsü G-5"
    return {"includes": ["canakkale1915"]} if g5 in (entry, exit_) else {}


MOTORWAYS = [
    dict(pdf="5-AnadoluOtoyoluCamlica-Akinci.pdf", id="anadolu", name="Anadolu Otoyolu (Çamlıca–Akıncı)",
         operator="KGM", layout="triangular",
         cols=["ANADOLU (ÇAMLICA)", "SAMANDIRA", "SULTANBEYLİ", "MECİDİYE", "KURTKÖY", "ORHANLI", "Ş.PINAR", "GEBZE",
               "MUALLİMKÖY", "LİMAN", "DİL İSKELESİ", "DOĞU HEREKE", "KÖRFEZ", "KANDIRA", "KARTEPE", "DOĞU İZMİT",
               "SAPANCA", "ADAPAZARI", "BEKİRPAŞA", "AKYAZI", "TOPAĞAÇ", "HENDEK", "DÜZCE (GÖLYAKA)",
               "DÜZCE ORGANİZE SAN.", "KAYNAŞLI", "ABANT", "BOLU BATI", "ÇAYDURT", "YENİÇAĞA", "DÖRTDİVAN", "GEREDE",
               "PELİTÇİK (ÇAMLIDERE)", "ÇELTİKÇİ (KIZILCAHAMAM)", "AKINCI"]),
    dict(pdf="6-Izmir-Cesme.pdf", id="izmir-cesme", name="İzmir–Çeşme Otoyolu", operator="KGM", layout="triangular"),
    dict(pdf="7-Izmir-Aydin.pdf", id="izmir-aydin", name="İzmir–Aydın Otoyolu (Işıkkent–Aydın Batı)", operator="KGM",
         layout="triangular"),
    dict(pdf="8-CukurovaOtoyoluAdana-Gaziantep.pdf", id="cukurova-adana-gaziantep",
         name="Çukurova Otoyolu (Adana Doğu–Gaziantep Batı)", operator="KGM", layout="triangular",
         rename={"YUMURTALIK SERBEST B.": "YUMURTALIK SERBEST BÖLGE"}),  # name as in KGM's fare query form
    dict(pdf="9-CukurovaOtoyoluGaziantep-Sanliurfa.pdf", id="cukurova-gaziantep-sanliurfa",
         name="Çukurova Otoyolu (Gaziantep Doğu–Şanlıurfa)", operator="KGM", layout="triangular"),
    dict(pdf="10-CukurovaOtoyoluNigde-Mersin-Adana.pdf", id="cukurova-nigde-adana",
         name="Çukurova Otoyolu (Niğde–Mersin–Adana Batı)", operator="KGM", layout="triangular",
         cols=["NİĞDE GÜNEY", "NİĞDE KUZEY", "GÖLCÜK ALIN", "KEMERHİSAR", "EMİNLİK ALIN", "POZANTI (KUZEY)",
               "POZANTI (GÜNEY)", "TEKİR", "ÇAMALAN", "YENİCE", "ADANA BATI ALIN", "ÇAMTEPE", "TARSUS", "TARSUS OSB",
               "MERSİN ALIN"]),
    dict(pdf="11-AvrupaOtoyoluMahmutbey-Edirne.pdf", id="avrupa", name="Avrupa Otoyolu (Mahmutbey–Edirne)",
         operator="KGM", layout="triangular",
         rename={"KÜÇÜKILIÇLI": "KÜÇÜKKILIÇLI"}),  # row label typo; column header and KGM form: KÜÇÜKKILIÇLI
    dict(pdf="12-Gebze-Orhangazi-Izmir.pdf", id="gebze-bursa", name="Gebze–Orhangazi–İzmir Otoyolu (Gebze–Bursa)",
         operator="BOT", layout="matrix", xmax=300, label_x=(0, 120),
         rows=["Osmangazi Köprüsü (İzmir Yönü)", "Altınova", "Kılıç", "Orhangazi", "Gemlik", "Bursa Serbest Bölge",
               "Bursa Kuzey"],
         cols=["Osmangazi Köprüsü (İzmir Yönü)", "Osmangazi Köprüsü (İstanbul Yönü)", "Altınova", "Kılıç", "Orhangazi",
               "Gemlik", "Bursa Serbest Bölge", "Bursa Kuzey"],
         # bridge-only cell and the U-turn cell of the bridge plaza
         skip_pairs=[("Osmangazi Köprüsü (İzmir Yönü)", "Osmangazi Köprüsü (İstanbul Yönü)")],
         rules=_osmangazi_rules, stop=r"^Notlar", allow_missing=True),
    dict(pdf="12-Gebze-Orhangazi-Izmir.pdf", id="bursa-izmir", name="Gebze–Orhangazi–İzmir Otoyolu (Bursa–İzmir)",
         operator="BOT", layout="matrix", xmin=300,
         rows=["Bursa Batı", "Teknosab", "Karacabey - Mustafakemalpaşa - 1", "Karacabey - Mustafakemalpaşa - 2",
               "Susurluk", "Balıkesir Kuzey", "Balıkesir Batı", "Savaştepe", "Soma", "Kırkağaç", "Akhisar",
               "Saruhanlı", "Turgutlu", "İzmir"], stop=None),
    dict(pdf="13-YSSKuzeyCevreYolu.pdf", id="yss-kuzey-cevre", name="Yavuz Sultan Selim Köprüsü ve Kuzey Çevre Otoyolu",
         operator="BOT", layout="matrix", rules=_yss_rules),
    dict(pdf="14-KMOAvrupaKinali-Odayeri.pdf", id="kmo-avrupa", name="Kuzey Marmara Otoyolu (Kınalı–Odayeri)",
         operator="BOT", layout="matrix", x_tolerance=6),
    dict(pdf="15-KMOAnadoluKurtkoy-Akyazi.pdf", id="kmo-anadolu", name="Kuzey Marmara Otoyolu (Kurtköy–Akyazı)",
         operator="BOT", layout="matrix", rename={"MERMECİLER": "MERMERCİLER", "KURNAKÖY": "KURNAKÖY 2"}),
    dict(pdf="16-Menemen-Aliaga-Candarli.pdf", id="menemen-candarli", name="Menemen–Aliağa–Çandarlı Otoyolu",
         operator="BOT", layout="matrix"),
    dict(pdf="17-Ankara-Nigde.pdf", id="ankara-nigde", name="Ankara–Niğde Otoyolu", operator="BOT", layout="matrix"),
    dict(pdf="18-Malkara-Canakkale.pdf", id="malkara-canakkale", name="Malkara–Çanakkale Otoyolu", operator="BOT",
         layout="matrix", x_tolerance=6, rules=_canakkale_rules),
    dict(pdf="19-Aydin-Denizli.pdf", id="aydin-denizli", name="Aydın–Denizli Otoyolu", operator="BOT", layout="matrix"),
    dict(pdf="20-Cesmeli-KizkalesiTR.pdf", id="cesmeli-kizkalesi", name="Çeşmeli–Kızkalesi Otoyolu", operator="BOT",
         layout="matrix"),
]

# KGM fare-query form ids (https://vatandas.kgm.gov.tr/Toll) for --check-kgm
KGM_FORM_IDS = {"anadolu": 10, "avrupa": 20, "cukurova-nigde-adana": 40, "izmir-aydin": 50, "izmir-cesme": 60,
                "cukurova-adana-gaziantep": 31, "cukurova-gaziantep-sanliurfa": 36}


# ------------------------------------------------------------------------------------------------ helpers
def http_get(url: str, headers: dict | None = None, data: bytes | None = None) -> bytes:
    req = urllib.request.Request(url, data=data, headers={"User-Agent": USER_AGENT, **(headers or {})})
    last = None
    for attempt in range(4):
        try:
            with urllib.request.urlopen(req, timeout=60) as r:
                return r.read()
        except Exception as e:  # noqa: BLE001 - retried, then re-raised
            last = e
            time.sleep(2 ** attempt)
    raise last


def tr_title(s: str) -> str:
    """'GEBZE ORG. SAN. BÖLGELERİ' → 'Gebze Org. San. Bölgeleri' (Turkish casing; acronyms kept)."""
    if any(c.islower() for c in s):
        return s
    lower = {"I": "ı", "İ": "i"}

    def word(w: str) -> str:
        if w in KEEP_UPPER or re.fullmatch(r"G-\d+|\d+|[A-Z]-?\d*", w):
            return w
        out, first = [], True
        for ch in w:
            if ch.isalpha():
                out.append(ch if first else lower.get(ch, ch.lower()))
                first = False
            else:
                out.append(ch)
                if ch in "(.-":
                    first = True
        return "".join(out)

    return " ".join(word(w) for w in s.split())


def price_to_kurus(text: str) -> int:
    whole, frac = text.replace(".", "").split(",")
    return int(whole) * 100 + int(frac)


def horizontal_only(page):
    return page.filter(lambda o: o.get("object_type") != "char" or (abs(o["matrix"][1]) < 0.01 and abs(o["matrix"][2]) < 0.01))


def words_of(page, x_tolerance: float = 3.0) -> list[dict]:
    """
    Horizontal words built directly from the glyphs (pdfplumber's extract_words splits some of these documents'
    numbers into single characters). Glyphs on the same baseline join while the gap is ≤ [x_tolerance].
    """
    chars = [c for c in page.chars if abs(c["matrix"][1]) < 0.01 and abs(c["matrix"][2]) < 0.01]
    rows: list[list[dict]] = []
    for c in sorted(chars, key=lambda c: (round(c["top"], 1), c["x0"])):
        for r in rows:
            if abs(r[0]["top"] - c["top"]) < 1.5:
                r.append(c)
                break
        else:
            rows.append([c])

    def blank(c) -> bool:
        return not c["text"].strip() or c["text"] in (chr(0x200B), chr(0xFEFF))  # zero-width space, BOM

    words = []
    for r in rows:
        glyphs = [c for c in r if not blank(c)]
        # Some documents carry a second layer of filler spaces drawn over the digits; such spaces are not separators.
        r = glyphs + [c for c in r if blank(c)
                      and not any(g["x0"] < (c["x0"] + c["x1"]) / 2 < g["x1"] for g in glyphs)]
        cur = None
        for c in sorted(r, key=lambda c: c["x0"]):
            sep = blank(c)
            if sep or cur is None or c["x0"] - cur["x1"] > x_tolerance:
                if cur is not None:
                    words.append(cur)
                cur = None if sep else {"text": c["text"], "x0": c["x0"], "x1": c["x1"], "top": c["top"]}
            else:
                cur["text"] += c["text"]
                cur["x1"] = max(cur["x1"], c["x1"])
        if cur is not None:
            words.append(cur)
    return words


def lines_of(words, tol=2.5):
    lines = []
    for w in sorted(words, key=lambda w: (w["top"], w["x0"])):
        for ln in lines:
            if abs(ln["top"] - w["top"]) < tol:
                ln["words"].append(w)
                break
        else:
            lines.append({"top": w["top"], "words": [w]})
    for ln in lines:
        ln["words"].sort(key=lambda w: w["x0"])
    return sorted(lines, key=lambda l: l["top"])


def clusters(values, gap=6.0):
    values = sorted(values)
    out = [[values[0]]]
    for v in values[1:]:
        if v - out[-1][-1] > gap:
            out.append([v])
        else:
            out[-1].append(v)
    return [(min(c), max(c)) for c in out]


def is_price(w) -> bool:
    return bool(PRICE_RE.match(w["text"].replace("₺", "")))


def effective_date(text: str, pdf: str) -> str:
    dates = {dt.date(int(y), int(m), int(d)) for d, m, y in DATE_RE.findall(text)}
    if len(dates) != 1:
        raise SystemExit(f"{pdf}: expected exactly one effective date, found {sorted(dates)}")
    return dates.pop().isoformat()


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


# ------------------------------------------------------------------------------------------------ parsing
def parse_crossing_price(path: Path) -> tuple[int, str]:
    """Class-1 price of a single-price bridge document: the first price on the line whose first token is '1'."""
    with pdfplumber.open(path) as pdf:
        page = horizontal_only(pdf.pages[0])
        text = page.extract_text() or ""
        for ln in lines_of(words_of(pdf.pages[0])):
            toks = [w["text"].replace("₺", "") for w in ln["words"] if w["text"] != "₺"]
            if toks and toks[0] == "1":
                prices = [t for t in toks[1:] if PRICE_RE.match(t)]
                if prices:
                    return price_to_kurus(prices[0]), effective_date(text, path.name)
    raise SystemExit(f"{path.name}: class 1 row not found")


def parse_motorway(path: Path, cfg: dict) -> dict:
    xmin, xmax = cfg.get("xmin", 0), cfg.get("xmax", 1e9)
    stop_pattern = cfg.get("stop", STOP_DEFAULT)
    stop_re = re.compile(stop_pattern) if stop_pattern else None
    rename = cfg.get("rename", {})
    with pdfplumber.open(path) as pdf:
        full_text = "\n".join((horizontal_only(p).extract_text() or "") for p in pdf.pages)
        words = words_of(pdf.pages[0], cfg.get("x_tolerance", 3))
    words = [w for w in words if xmin <= w["x0"] < xmax]
    lines = lines_of(words)
    first_price = next((l["top"] for l in lines if any(is_price(w) for w in l["words"])), None)
    if first_price is None:
        raise SystemExit(f"{cfg['id']}: no prices found")
    if stop_re:
        # the first notes / free-flow (SGS) section after the matrix ends it
        cut = next((l["top"] for l in lines
                    if l["top"] > first_price and stop_re.search(" ".join(w["text"] for w in l["words"]).strip())
                    and not any(is_price(w) for w in l["words"])), None)
        if cut is not None:
            lines = [l for l in lines if l["top"] < cut - 0.5]
    price_lines = [l for l in lines if any(is_price(w) for w in l["words"])]
    if len(price_lines) % 6:
        raise SystemExit(f"{cfg['id']}: {len(price_lines)} price lines, not a multiple of 6 classes")
    blocks = [price_lines[i:i + 6] for i in range(0, len(price_lines), 6)]

    # Column positions: price cells are right-aligned or centred depending on the document; use the tighter one.
    tokens = [w for l in price_lines for w in l["words"] if is_price(w)]
    best = None
    for key in (lambda w: w["x1"], lambda w: (w["x0"] + w["x1"]) / 2):
        cl = clusters([key(w) for w in tokens])
        spread = max(hi - lo for lo, hi in cl)
        if best is None or spread < best[0]:
            best = (spread, cl, key)
    _, col_ranges, col_key = best
    min_price_x0 = min(w["x0"] for w in tokens)

    # Row labels: text left of the first price column, between the previous block and the end of this one.
    lx0, lx1 = cfg.get("label_x", (xmin, min_price_x0 - 2))
    rows = cfg.get("rows")
    if rows is None:
        # start below the table header ("İSTASYON SINIF ..."), never in the document title
        header = [l["top"] for l in lines if l["top"] < blocks[0][0]["top"]
                  and any(w["text"] in ("İSTASYON", "İstasyon", "Giriş") for w in l["words"])]
        rows, prev = [], (header[-1] + 1 if header else -1e9)
        for b in blocks:
            end = b[-1]["top"] + 2
            parts = []
            for l in lines:
                if prev < l["top"] <= end:
                    parts += [w["text"] for w in l["words"]
                              if lx0 <= w["x0"] and w["x1"] <= lx1 and w["text"] not in LABEL_STOPWORDS
                              and not re.fullmatch(r"\d{1,3}(?:[.,]\d+)*|₺", w["text"])]
            rows.append(" ".join(parts).strip())
            prev = end
    rows = [rename.get(r, r) for r in rows]
    if os.environ.get("TOLL_DEBUG"):
        print(f"{cfg['id']} rows: {rows}", file=sys.stderr)
    if len(rows) != len(blocks) or any(not r for r in rows):
        raise SystemExit(f"{cfg['id']}: rows {rows} do not match {len(blocks)} blocks")

    def col_of(w) -> int:
        x = col_key(w)
        for i, (lo, hi) in enumerate(col_ranges):
            if lo - 0.5 <= x <= hi + 0.5:
                return i
        raise SystemExit(f"{cfg['id']}: token {w['text']} outside every column")

    if cfg["layout"] == "triangular":
        cols = cfg.get("cols") or rows
    else:
        cols = cfg.get("cols") or rows
    cols = [rename.get(c, c) for c in cols]
    if len(cols) != len(col_ranges):
        raise SystemExit(f"{cfg['id']}: {len(col_ranges)} price columns but {len(cols)} column names")

    skip = {tuple(p) for p in cfg.get("skip_pairs", [])}
    fares = []  # (entry, exit, kurus)
    for row, block in zip(rows, blocks):
        cells = sorted((w for w in block[0]["words"] if is_price(w)), key=lambda w: w["x0"])
        if cfg["layout"] == "triangular":
            # Each row lists the fares to the columns before it, then its own U-turn cell (last value).
            *pairs, diagonal = cells
            diag_col = col_of(diagonal)
            if row in cols and cols[diag_col] != row:
                raise SystemExit(f"{cfg['id']}: U-turn cell of {row} is under column {cols[diag_col]}")
            for w in pairs:
                c = col_of(w)
                if c >= diag_col:
                    raise SystemExit(f"{cfg['id']}: {row} has a value right of its U-turn cell")
                fares.append((row, cols[c], price_to_kurus(w["text"].replace("₺", ""))))
        else:
            used = [col_of(w) for w in cells]
            if len(set(used)) != len(used) or (len(cells) != len(cols) and not cfg.get("allow_missing")):
                raise SystemExit(f"{cfg['id']}: row {row} has {len(cells)} values for {len(cols)} exits")
            for w in cells:
                exit_ = cols[col_of(w)]
                if exit_ == row or (row, exit_) in skip:
                    continue  # U-turn / bridge-plaza-only cell
                fares.append((row, exit_, price_to_kurus(w["text"].replace("₺", ""))))

    names = {}
    for n in rows + cols:
        names.setdefault(n, tr_title(n))
    stations = list(dict.fromkeys(names[n] for n in cols + rows))
    index = {s: i for i, s in enumerate(stations)}
    rules = cfg.get("rules")
    out_fares = []
    for a, b, k in fares:
        ea, eb = names[a], names[b]
        rec = [index[ea], index[eb], k]
        extra = rules(ea, eb) if rules else {}
        if extra:
            rec.append(extra)
        out_fares.append(rec)
    return {
        "id": cfg["id"],
        "name": cfg["name"],
        "operator": cfg["operator"],
        "symmetric": cfg["layout"] == "triangular",
        "effectiveDate": effective_date(full_text, path.name),
        "sourceUrl": PDF_BASE + cfg["pdf"],
        "sourceSha256": sha256(path),
        "stations": stations,
        "fares": out_fares,
        "_raw": {v: k for k, v in names.items()},  # display name → name as printed (stripped before writing)
    }


def parse_avrasya(raw: str) -> dict:
    """Otomobil column of the operator's tariff table: day (05:00–23:59) and night (00:00–04:59) rows."""
    data = json.loads(raw)
    table = data["EuropeToAsia"]
    rows = re.findall(r"(?s)<tr[^>]*>(.*?)</tr>", table)
    cells = [[re.sub(r"\s+", " ", html.unescape(re.sub(r"<[^>]+>", " ", c))).strip()
              for c in re.findall(r"(?s)<td[^>]*>(.*?)</td>", r)] for r in rows]
    header = cells[0]
    car = next(i for i, h in enumerate(header) if h.lower() in ("otomobil", "car"))
    bands = []
    for r in cells[1:]:
        m = re.search(r"(\d{2}:\d{2})\s*-\s*(\d{2}:\d{2})", r[0])
        p = re.search(r"(\d{1,3}(?:\.\d{3})*,\d{2})", r[car])
        if not (m and p):
            raise SystemExit(f"Avrasya: unexpected row {r}")
        bands.append({"from": m.group(1), "to": m.group(2), "price": price_to_kurus(p.group(1))})
    if len(bands) < 1:
        raise SystemExit("Avrasya: no price rows")
    return {"bands": bands}


# ------------------------------------------------------------------------------------------------ KGM cross-check
def kgm_query(form_id: int, entry: str, exit_: str) -> int | None:
    for attempt in range(4):
        try:
            return _kgm_query_once(form_id, entry, exit_)
        except OSError:
            time.sleep(2 ** attempt)
    raise SystemExit(f"KGM form unreachable for {entry} → {exit_}")


def _kgm_query_once(form_id: int, entry: str, exit_: str) -> int | None:
    opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor())
    opener.addheaders = [("User-Agent", USER_AGENT)]
    page = opener.open("https://vatandas.kgm.gov.tr/Toll", timeout=60).read().decode()
    token = re.search(r'__RequestVerificationToken" type="hidden" value="([^"]+)', page).group(1)
    body = urllib.parse.urlencode({"HighwayId": form_id, "EntranceTollId": entry, "ExitTollId": exit_, "SinifId": 1,
                                   "__RequestVerificationToken": token}).encode()
    res = opener.open("https://vatandas.kgm.gov.tr/", data=body, timeout=60).read().decode()
    m = re.search(r"1\. sınıf araçlar için ([\d.]+(?:,\d+)?) TL", res)
    return None if not m else int(round(float(m.group(1).replace(".", "").replace(",", ".")) * 100))


def check_kgm(motorways: list[dict], per: int, seed: int = 7) -> list[str]:
    rnd = random.Random(seed)
    report = []
    for mw in motorways:
        form = KGM_FORM_IDS.get(mw["id"])
        if form is None:
            continue
        raw = mw["_raw"]
        for f in rnd.sample(mw["fares"], min(per, len(mw["fares"]))):
            a, b = mw["stations"][f[0]], mw["stations"][f[1]]
            got = kgm_query(form, raw[a].strip(), raw[b].strip())
            ok = got == f[2]
            report.append(f"{'OK ' if ok else 'BAD'} {mw['id']}: {a} → {b}: table {f[2] / 100:.2f} TL, KGM form "
                          f"{'-' if got is None else f'{got / 100:.2f}'} TL")
            time.sleep(1.0)
    return report


# ------------------------------------------------------------------------------------------------ main
def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--pdf-dir", required=True, type=Path)
    ap.add_argument("--avrasya-json", required=True, type=Path)
    ap.add_argument("--out", required=True, type=Path)
    ap.add_argument("--download", action="store_true")
    ap.add_argument("--fetch-avrasya", action="store_true")
    ap.add_argument("--retrieved-on", default=dt.date.today().isoformat())
    ap.add_argument("--check-kgm", type=int, default=0)
    args = ap.parse_args()

    pdfs = sorted({c[0] for c in CROSSINGS} | {m["pdf"] for m in MOTORWAYS})
    if args.download:
        args.pdf_dir.mkdir(parents=True, exist_ok=True)
        index = http_get(INDEX_URL).decode("utf-8", "replace")
        for name in pdfs:
            if name not in index:
                raise SystemExit(f"{name} is no longer linked from {INDEX_URL}; update the source list")
            (args.pdf_dir / name).write_bytes(http_get(PDF_BASE + name))
    if args.fetch_avrasya:
        args.avrasya_json.write_bytes(http_get(AVRASYA_API, {"X-Bone-Language": "TR", "Content-Type": "application/json"}))

    crossings = []
    for pdf, cid, name, kind, operator in CROSSINGS:
        price, eff = parse_crossing_price(args.pdf_dir / pdf)
        crossings.append({"id": cid, "name": name, "kind": kind, "operator": operator, "price": price,
                          "effectiveDate": eff, "sourceUrl": PDF_BASE + pdf, "sourceSha256": sha256(args.pdf_dir / pdf)})
    avr = parse_avrasya(args.avrasya_json.read_text(encoding="utf-8"))
    day = next(b for b in avr["bands"] if b["from"] == "05:00")
    crossings.append({"id": "avrasya", "name": "Avrasya Tüneli", "kind": "TUNNEL", "operator": "BOT",
                      "price": day["price"], "timeBands": avr["bands"], "effectiveDate": None,
                      "sourceUrl": AVRASYA_PAGE, "retrievedOn": args.retrieved_on})

    motorways = []
    for cfg in MOTORWAYS:
        mw = parse_motorway(args.pdf_dir / cfg["pdf"], cfg)
        motorways.append(mw)
        print(f"{mw['id']}: {len(mw['stations'])} stations, {len(mw['fares'])} fares, effective {mw['effectiveDate']}",
              file=sys.stderr)

    out = {
        "schema": 1,
        "vehicleClass": 1,
        "currency": "TRY",
        "priceUnit": "kurus",
        "retrievedOn": args.retrieved_on,
        "indexUrl": INDEX_URL,
        "crossings": crossings,
        "motorways": [{k: v for k, v in m.items() if not k.startswith("_")} for m in motorways],
    }
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(out, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")
    print(f"wrote {args.out} ({args.out.stat().st_size} bytes)", file=sys.stderr)

    if args.check_kgm:
        for line in check_kgm(motorways, args.check_kgm):
            print(line)


if __name__ == "__main__":
    main()
