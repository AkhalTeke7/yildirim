"""Analyse real HistData archives for duplicate / out-of-order minute stamps."""
import collections
import io
import re
import sys
import urllib.parse
import urllib.request
import zipfile

UA = ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
      "(KHTML, like Gecko) Chrome/124.0 Safari/537.36")
ORIGIN = "https://www.histdata.com"


def fetch(platform, symbol, period):
    suffix = period if len(period) == 4 else f"{period[:4]}/{int(period[4:])}"
    url = f"{ORIGIN}/download-free-forex-historical-data/?/{platform}/1-minute-bar-quotes/{symbol.lower()}/{suffix}"
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    html = urllib.request.urlopen(req, timeout=90).read().decode("utf-8", "replace")
    form = re.search(r'<form id="file_down".*?</form>', html, re.S)
    if not form:
        raise SystemExit(f"no file_down form on {url}")
    fields = dict(re.findall(r'name="(\w+)"[^>]*value="([^"]*)"', form.group(0)))
    if not fields.get("tk"):
        raise SystemExit(f"empty tk on {url} -> fields={fields}")
    body = urllib.parse.urlencode(fields).encode()
    req = urllib.request.Request(ORIGIN + "/get.php", data=body,
                                 headers={"User-Agent": UA, "Referer": url})
    raw = urllib.request.urlopen(req, timeout=180).read()
    return fields, raw


def analyse(platform, symbol, period):
    fields, raw = fetch(platform, symbol, period)
    print(f"\n=== {platform} {symbol} {period}: {len(raw)} bytes, form platform={fields['platform']} ===")
    z = zipfile.ZipFile(io.BytesIO(raw))
    print("entries:", z.namelist())
    name = [n for n in z.namelist() if n.endswith(".csv")][0]
    rows = z.read(name).decode("utf-8-sig").splitlines()
    print("rows:", len(rows), "| first:", rows[0])
    stamps = [r.split(";")[0] for r in rows]
    counts = collections.Counter(stamps)
    dups = [s for s, c in counts.items() if c > 1]
    back = [i for i in range(1, len(stamps)) if stamps[i] <= stamps[i - 1]]
    print(f"duplicate stamps: {len(dups)} | backward/equal steps: {len(back)}")
    for i in back[:6]:
        print("  around row", i + 1)
        for j in range(max(0, i - 2), min(len(rows), i + 3)):
            mark = "  <<<" if j in (i - 1, i) else ""
            print("   ", j + 1, rows[j], mark)
    if dups:
        for s in dups[:4]:
            occurrences = [rows[k] for k, v in enumerate(stamps) if v == s]
            same = len(set(occurrences)) == 1
            print(f"  stamp {s}: {len(occurrences)} rows, identical={same}")
            for o in occurrences:
                print("     ", o)
    return len(rows), len(dups), len(back)


if __name__ == "__main__":
    args = sys.argv[1:] or ["ascii|EURUSD|202610", "ninjatrader|EURUSD|202610"]
    for a in args:
        p, s, per = a.split("|")
        try:
            analyse(p, s, per)
        except SystemExit as e:
            print(e)
        except Exception as e:
            print(f"FAILED {type(e).__name__}: {e}")
