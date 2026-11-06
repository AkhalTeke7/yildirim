"""Faithful port of HistDataProtocol / HistDataDownload / readArchive, run against the live site."""
import datetime as dt
import io
import re
import sys
import urllib.parse
import urllib.request
import zipfile
from zoneinfo import ZoneInfo

ORIGIN = "https://www.histdata.com"
UA = ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
      "(KHTML, like Gecko) Chrome/124.0 Safari/537.36")

ATTRIBUTE = re.compile(r"""([a-zA-Z][a-zA-Z0-9_-]*)\s*=\s*(['"])(.*?)\2""", re.S)
INPUTS = re.compile(r"<input\b[^>]*>", re.I)
FORMS = re.compile(r"<form\b([^>]*)>(.*?)</form\s*>", re.I | re.S)
CSV_NAME = re.compile(r"DAT_(?:ASCII|NT)_([A-Z]{6})_M1_(\d{4}(?:\d{2})?)\.csv", re.I)
CATALOG_ROW = re.compile(
    r"""<a\b[^>]*href=["'](/download-free-forex-historical-data/\?/ascii/1-minute-bar-quotes/([A-Za-z0-9]+))["'][^>]*>.*?</a\s*>\s*<br\s*/?>\s*\(([^)]+)\)""",
    re.I | re.S)


def page(url):
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=60) as r:
        return r.status, r.read()


def attributes(tag):
    return {m.group(1).lower(): m.group(3).replace("&amp;", "&").replace("&quot;", '"').replace("&#39;", "'")
            for m in ATTRIBUTE.finditer(tag)}


def catalog_start(html, symbol):
    rows = [m for m in CATALOG_ROW.finditer(html) if m.group(2).upper() == symbol]
    print(f"  catalog rows for {symbol}: {len(rows)}" + (f" -> {rows[0].group(3)}" if rows else ""))
    if len(rows) != 1:
        raise ValueError("catalog has no unique start date")
    text = rows[0].group(3).strip()
    year, month = text.split("/")
    return dt.date(int(year), dt.datetime.strptime(month, "%B").month, 1)


def planned_periods(start, today):
    first = max(start, dt.date(2000, 1, 1))
    last = dt.date(today.year, today.month, 1)
    if first > last:
        raise ValueError("no periods")
    out = [str(y) for y in range(first.year, last.year)]
    fmonth = first.month if first.year == last.year else 1
    out += [f"{last.year}{m:02d}" for m in range(fmonth, last.month + 1)]
    return out


def listed_periods(html, symbol):
    link = re.compile(
        r"/download-free-forex-historical-data/\?/ascii/1-minute-bar-quotes/"
        + symbol.lower() + r"/(\d{4})(?:/(\d{1,2}))?(?=[\"'?#])", re.I)
    out = set()
    for m in link.finditer(html):
        year, month = int(m.group(1)), m.group(2)
        out.add(str(year) if month is None else f"{year}{int(month):02d}")
    return sorted(out)


def download_fields(html, symbol, period):
    forms = [(m.group(1), m.group(2)) for m in FORMS.finditer(html)]
    hits = [body for attrs, body in forms if attributes(attrs).get("id") == "file_down"]
    print(f"  <form id='file_down'> occurrences: {len(hits)}")
    if len(hits) != 1:
        raise ValueError("download form missing or ambiguous")
    fields = []
    for m in INPUTS.finditer(hits[0]):
        a = attributes(m.group())
        if "name" in a:
            fields.append((a["name"], a.get("value", "")))
    required = ["tk", "date", "datemonth", "platform", "timeframe", "fxpair"]
    for name in required:
        count = sum(1 for k, _ in fields if k == name)
        if count != 1:
            raise ValueError(f"invalid download form: {name} appears {count} times")
    selected = {k: v for k, v in fields if k in required}
    print(f"  form: {selected}")
    assert selected["tk"] and len(selected["tk"]) <= 256
    assert selected["date"] == period[:4], (selected["date"], period)
    assert selected["datemonth"] == period, (selected["datemonth"], period)
    assert selected["platform"].upper() == "ASCII"
    assert selected["timeframe"].upper() == "M1"
    assert selected["fxpair"].upper() == symbol
    return selected


def download(symbol, period):
    suffix = period if len(period) == 4 else f"{period[:4]}/{int(period[4:])}"
    url = f"{ORIGIN}/download-free-forex-historical-data/?/ascii/1-minute-bar-quotes/{symbol.lower()}/{suffix}"
    status, body = page(url)
    print(f"  period page {url} -> {status}, {len(body)} bytes")
    if status != 200:
        raise ValueError(f"period page HTTP {status}")
    fields = download_fields(body.decode("utf-8", "replace"), symbol, period)
    encoded = urllib.parse.urlencode(fields).encode()
    req = urllib.request.Request(ORIGIN + "/get.php", data=encoded, method="POST",
                                 headers={"User-Agent": UA, "Referer": url,
                                          "Content-Type": "application/x-www-form-urlencoded"})
    with urllib.request.urlopen(req, timeout=120) as r:
        print("  POST /get.php ->", r.status, r.headers.get("Content-Disposition"))
        data = r.read()
    print(f"  archive bytes {len(data)}")
    return data


def read_archive(data, symbol, period):
    count = 0
    found = False
    previous = None
    est = dt.timezone(dt.timedelta(hours=-5))
    with zipfile.ZipFile(io.BytesIO(data)) as z:
        print("  zip entries:", z.namelist())
        for info in z.infolist():
            name = info.filename.rsplit("/", 1)[-1].rsplit("\\", 1)[-1]
            m = CSV_NAME.fullmatch(name)
            if not m:
                if name.lower().endswith(".csv"):
                    raise ValueError(f"unexpected CSV {name}")
                continue
            if found or m.group(1).upper() != symbol or m.group(2) != period:
                raise ValueError(f"archive symbol/period mismatch: {name} for {symbol}/{period}")
            found = True
            with z.open(info) as raw:
                for line in io.TextIOWrapper(raw, encoding="utf-8-sig", newline=""):
                    line = line.rstrip("\r\n")
                    count += 1
                    if not line:
                        raise ValueError("empty row")
                    parts = line.split(";")
                    if len(parts) != 6:
                        raise ValueError(f"row {count}: {len(parts)} fields: {line}")
                    if not parts[0].startswith(period):
                        raise ValueError(f"row {count}: stamp {parts[0]} outside {period}")
                    values = [float(x) for x in parts[1:]]
                    if not all(v == v and abs(v) != float("inf") for v in values):
                        raise ValueError(f"row {count}: non-finite")
                    o, h, l, c, v = values
                    if not (l > 0 and l <= min(o, c) and h >= max(o, c) and h >= l and v >= 0):
                        raise ValueError(f"row {count}: bad OHLC {line}")
                    if parts[0][-2:] != "00":
                        raise ValueError(f"row {count}: not a minute bar {line}")
                    stamp = dt.datetime.strptime(parts[0], "%Y%m%d %H%M%S").replace(tzinfo=est)
                    if previous is not None and stamp <= previous:
                        raise ValueError(f"row {count}: not increasing")
                    previous = stamp
    if not found or count == 0:
        raise ValueError("no M1 candles")
    return count, previous


def main(periods):
    today = dt.datetime.now(dt.timezone.utc).date()
    print("today(UTC) =", today)
    print("[1] catalog")
    status, catalog = page(f"{ORIGIN}/download-free-forex-data/?/ascii/1-minute-bar-quotes")
    print(f"  catalog {status}, {len(catalog)} bytes")
    start = catalog_start(catalog.decode("utf-8", "replace"), "EURUSD")
    planned = planned_periods(start, today)
    print(f"  start {start}, planned {len(planned)}: {planned[0]} .. {planned[-1]}")
    status, index = page(f"{ORIGIN}/download-free-forex-historical-data/?/ascii/1-minute-bar-quotes/eurusd")
    listed = listed_periods(index.decode("utf-8", "replace"), "EURUSD")
    print(f"  listed on index page: {len(listed)} -> {listed}")
    print("  planned but not listed:", [p for p in planned if p not in listed])
    for period in periods:
        print(f"[2] {period}")
        try:
            data = download("EURUSD", period)
            rows, last = read_archive(data, "EURUSD", period)
            print(f"  OK: {rows} rows, last stamp {last.isoformat()}")
        except Exception as e:
            print(f"  FAILED {type(e).__name__}: {e}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:] or ["2026", "202610", "2025", "2000"]))
