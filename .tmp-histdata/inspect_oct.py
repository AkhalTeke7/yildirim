import collections
import io
import re
import urllib.parse
import urllib.request
import zipfile

UA = ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
      "(KHTML, like Gecko) Chrome/124.0 Safari/537.36")
ORIGIN = "https://www.histdata.com"
REF = ORIGIN + "/download-free-forex-historical-data/?/ascii/1-minute-bar-quotes/eurusd/2026/10"

html = open("eurusd-2026-10.html", encoding="utf-8").read()
tk = re.search(r'name="tk"[^>]*value="([^"]*)"', html).group(1)
data = urllib.parse.urlencode({"tk": tk, "date": "2026", "datemonth": "202610",
                               "platform": "ASCII", "timeframe": "M1", "fxpair": "EURUSD"}).encode()
req = urllib.request.Request(ORIGIN + "/get.php", data=data,
                             headers={"User-Agent": UA, "Referer": REF})
raw = urllib.request.urlopen(req, timeout=120).read()
open("oct2026.zip", "wb").write(raw)
z = zipfile.ZipFile(io.BytesIO(raw))
name = [n for n in z.namelist() if n.endswith(".csv")][0]
rows = z.read(name).decode("utf-8-sig").splitlines()
print("entries:", z.namelist())
print("csv:", name, "rows:", len(rows))
print("first:", rows[0])
print("last :", rows[-1])
stamps = [r.split(";")[0] for r in rows]
dup = [s for s, c in collections.Counter(stamps).items() if c > 1]
print("duplicate stamps:", len(dup), dup[:5])
bad = [(i + 1, stamps[i - 1], stamps[i]) for i in range(1, len(stamps)) if stamps[i] <= stamps[i - 1]]
print("non-increasing positions:", len(bad))
for b in bad[:12]:
    print("   ", b)
i = 9269
print("context around row 9270:")
for j in range(i - 3, i + 4):
    print("   ", j + 1, rows[j])
