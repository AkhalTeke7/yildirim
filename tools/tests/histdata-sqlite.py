#!/usr/bin/env python3
"""Exercise the production history schema and keyset queries on SQLite (not Android)."""
import re
import sqlite3
from pathlib import Path

source = Path('app/src/main/java/com/pricealert/dossier/backtest/HistDataStore.kt').read_text(encoding="utf-8")
create = re.search(r'db.execSQL\("(CREATE TABLE bars [^\"]+)"\)', source).group(1)
periods = re.search(r'db.execSQL\("(CREATE TABLE periods [^\"]+)"\)', source).group(1)
trigger = re.search(r'db.execSQL\("""(CREATE TRIGGER reject_conflicting.*?)"""\)', source, re.S).group(1)
c = sqlite3.connect(':memory:')
c.execute(create); c.execute(periods); c.execute(trigger)
rows = [('EURUSD',t,1.,2.,0.5,1.5,0.) for t in (100,200,400)] + [('GBPUSD',150,1.,2.,0.5,1.5,0.)]
c.executemany('INSERT INTO bars VALUES (?,?,?,?,?,?,?)', rows); c.commit()
try:
    with c:
        c.execute('INSERT INTO bars VALUES (?,?,?,?,?,?,?)', ('EURUSD',300,1.,2.,0.5,1.5,0.))
        c.execute('INSERT OR IGNORE INTO bars VALUES (?,?,?,?,?,?,?)', ('EURUSD',200,1.,3.,0.5,1.5,0.))
    raise AssertionError('conflict not detected')
except sqlite3.IntegrityError:
    pass
assert c.execute('SELECT COUNT(*) FROM bars WHERE symbol=?', ('EURUSD',)).fetchone()[0] == 3
assert c.execute('SELECT time FROM bars WHERE symbol=? AND time>? ORDER BY time LIMIT 1', ('EURUSD',200)).fetchone() == (400,)
assert c.execute('SELECT time FROM bars WHERE symbol=? AND time<=? ORDER BY time DESC LIMIT ?', ('EURUSD',200,2)).fetchall() == [(200,), (100,)]
with c:
    c.execute('DELETE FROM bars WHERE symbol=?', ('EURUSD',))
assert c.execute('SELECT symbol FROM bars').fetchall() == [('GBPUSD',)]
print('OK — history SQLite schema, atomic conflict rollback, keyset paging and isolated delete')
