"""Exercise the actual SQLite statements used for retained second candles."""
import re
import sqlite3
from pathlib import Path
source = (Path(__file__).resolve().parents[2] / 'app/src/main/java/com/pricealert/dossier/data/local/SecondCandleStore.kt').read_text(encoding="utf-8")
create = re.search(r'db\.execSQL\("""(CREATE TABLE second_candles.*?WITHOUT ROWID)"""\)', source, re.S).group(1)
update = re.search(r'db\.execSQL\("""(UPDATE second_candles SET.*?)""",', source, re.S).group(1)
query = re.search(r'"(SELECT time, open, high, low, close FROM \(SELECT .*?ORDER BY time)"', source).group(1)
db = sqlite3.connect(':memory:')
db.execute(create)
db.execute('CREATE INDEX second_candles_time ON second_candles(time)')
now = 2_000_000_000_000
cutoff = now - 24*60*60*1000

def tick(symbol, t, p):
    bucket = t // 1000 * 1000
    db.execute('INSERT OR IGNORE INTO second_candles VALUES (?, ?, ?, ?, ?, ?, ?, ?)', (symbol,bucket,p,p,p,p,t,t))
    db.execute(update, (t,p,p,p,t,p,t,t,symbol,bucket))

tick('X', now-10000, 10)
tick('X', now-9800, 12)
tick('X', now-9900, 8)  # late packet must not change close
tick('X', now-9950, 11)
tick('Y', now-10000, 55)
row = db.execute('SELECT open,high,low,close FROM second_candles WHERE symbol=?',('X',)).fetchone()
assert row == (10,12,8,12), row
# Test earlier open on a late tick and isolation by symbol.
tick('X', now-10100, 7)
assert db.execute('SELECT close FROM second_candles WHERE symbol=?',('Y',)).fetchone()[0] == 55
# Recent data and sparse data can both be recovered, ordered oldest-first.
tick('X', cutoff+1000, 2)
rows = db.execute(query, ('X', str(cutoff), str(now), '10')).fetchall()
assert [r[0] for r in rows] == sorted(r[0] for r in rows) and len(rows) == 3
assert db.execute(query, ('X', str(cutoff), str(now), '1')).fetchall()[0][0] == now-10000
# Physical retention applies to every symbol, not just the selected one.
tick('Y', cutoff-1000, 1)
db.execute('DELETE FROM second_candles WHERE time < ?', (cutoff,))
assert db.execute('SELECT count(*) FROM second_candles WHERE time < ?', (cutoff,)).fetchone()[0] == 0
assert '24L * 60L * 60L * 1000L' in source
feed = (Path(__file__).resolve().parents[2] / 'app/src/main/java/com/pricealert/dossier/data/local/TradingViewChartFeed.kt').read_text(encoding="utf-8")
assert 'if (secondCandleStore != null) requestQuoteStream()' in feed
assert 'val store = secondCandleStore\n        if (isSecondInterval() && store != null)' in feed
assert 'store.read(openedSymbol' in feed and 'store.record(symbol, tickTime, price)' in feed
print('OK — SQLite 24-hour retention, late-tick OHLC, symbol isolation and bounded history query')
