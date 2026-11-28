#!/usr/bin/env python3
"""Prepare local HistData M1 archives for a future offline chart history store.

This tool does not download data or modify the app/live TradingView feed.
"""
import argparse
import datetime as dt
import io
import math
import re
import sqlite3
import sys
import zipfile
from pathlib import Path

PAIRS = set('EURUSD GBPUSD USDJPY USDCHF USDCAD AUDUSD NZDUSD EURGBP EURJPY EURCHF EURCAD EURAUD EURNZD GBPJPY GBPCHF GBPCAD GBPAUD GBPNZD AUDJPY AUDCHF AUDCAD AUDNZD NZDJPY NZDCHF NZDCAD CADJPY CADCHF CHFJPY XAUUSD'.split())
NAME = re.compile(r'^DAT_(ASCII|NT)_([A-Z]{6})_M1_(\d{4}(?:\d{2})?)\.csv$', re.I)
ZIP_NAME = re.compile(r'^HISTDATA_COM_(ASCII|NT)_([A-Z]{6})_M1_?(\d{4}(?:\d{2})?)\.zip$', re.I)
FIXED_EST = dt.timezone(dt.timedelta(hours=-5))
SCHEMA = '''
CREATE TABLE IF NOT EXISTS metadata (key TEXT PRIMARY KEY, value TEXT NOT NULL) WITHOUT ROWID;
CREATE TABLE IF NOT EXISTS candles (
    symbol TEXT NOT NULL, time INTEGER NOT NULL, open REAL NOT NULL, high REAL NOT NULL,
    low REAL NOT NULL, close REAL NOT NULL, volume REAL NOT NULL,
    PRIMARY KEY (symbol, time)
) WITHOUT ROWID;
CREATE TRIGGER IF NOT EXISTS reject_conflicting_candle BEFORE INSERT ON candles
WHEN EXISTS (SELECT 1 FROM candles WHERE symbol = NEW.symbol AND time = NEW.time
    AND (open != NEW.open OR high != NEW.high OR low != NEW.low OR close != NEW.close OR volume != NEW.volume))
BEGIN SELECT RAISE(ABORT, 'conflicting candle'); END;
'''


def parse_row(line, symbol, period):
    parts = line.strip().split(';')
    if len(parts) != 6:
        raise ValueError('expected six semicolon-separated fields')
    stamp = parts[0]
    if not re.fullmatch(r'\d{8} \d{6}', stamp) or not stamp.startswith(period) or stamp[-2:] != '00':
        raise ValueError('invalid minute timestamp or timestamp outside filename period')
    local = dt.datetime(int(stamp[:4]), int(stamp[4:6]), int(stamp[6:8]),
                        int(stamp[9:11]), int(stamp[11:13]), tzinfo=FIXED_EST)
    values = tuple(float(x) for x in parts[1:])
    if not all(math.isfinite(v) for v in values):
        raise ValueError('non-finite value')
    o, h, l, c, volume = values
    if l <= 0 or l > min(o, c) or h < max(o, c) or h < l or volume < 0:
        raise ValueError('invalid OHLC or volume')
    return (symbol, int(local.timestamp()) * 1000, *values)


def import_csv(db, file, name):
    m = NAME.fullmatch(Path(name).name)
    if not m or m[2].upper() not in PAIRS:
        raise ValueError(f'unsupported data filename: {name}')
    symbol, period = m[2].upper(), m[3]
    count = 0
    # HistData's own archives repeat a minute (and step back an hour) at the two
    # yearly clock edges: every row is stamped in fixed UTC-5 while the quoted
    # market follows its own clock. Repeats are skipped with the first published
    # row kept, and an out-of-order row is still imported - the table is keyed by
    # (symbol, time) and reads back in order. Refusing them rejected real years.
    seen = set()
    try:
        with db:  # atomic per file, including any earlier batches
            batch = []
            for line_no, line in enumerate(file, 1):
                if not line.strip():
                    raise ValueError('empty row')
                row = parse_row(line, symbol, period)
                if row[1] in seen:
                    continue
                seen.add(row[1])
                batch.append(row)
                if len(batch) >= 1000:
                    db.executemany('INSERT OR IGNORE INTO candles VALUES (?,?,?,?,?,?,?)', batch)
                    count += len(batch)
                    batch.clear()
            if batch:
                db.executemany('INSERT OR IGNORE INTO candles VALUES (?,?,?,?,?,?,?)', batch)
                count += len(batch)
            if count == 0:
                raise ValueError('empty data file')
    except (ValueError, sqlite3.Error) as e:
        raise ValueError(f'{name}, line {locals().get("line_no", 0)}: {e}') from e
    return count


def prepare(inputs, output):
    path = Path(output)
    existed = path.exists() and path.stat().st_size > 0
    db = sqlite3.connect(output)
    try:
        expected = {'schema': 'histdata-m1-v1', 'timezone': 'fixed-UTC-05:00', 'price': 'bid', 'source': 'HistData.com'}
        if existed:
            try:
                meta = dict(db.execute('SELECT key,value FROM metadata'))
            except sqlite3.Error as e:
                raise ValueError('output is not a compatible history database') from e
            if meta != expected:
                raise ValueError('incompatible database metadata')
        db.executescript(SCHEMA)
        with db:
            db.executemany('INSERT OR IGNORE INTO metadata VALUES (?,?)', expected.items())
        for path in inputs:
            if path.suffix.lower() == '.zip':
                archive = ZIP_NAME.fullmatch(path.name)
                if not archive or archive[2].upper() not in PAIRS:
                    raise ValueError(f'unsupported archive filename: {path}')
                with zipfile.ZipFile(path) as z:
                    files = [i for i in z.infolist() if NAME.fullmatch(Path(i.filename).name)]
                    if len(files) != 1:
                        raise ValueError(f'{path}: expected exactly one M1 data CSV')
                    member = files[0]
                    m = NAME.fullmatch(Path(member.filename).name)
                    if tuple(x.upper() for x in m.groups()) != tuple(x.upper() for x in archive.groups()):
                        raise ValueError(f'{path}: archive and CSV names disagree')
                    with z.open(member) as raw, io.TextIOWrapper(raw, encoding='utf-8-sig') as src:
                        n = import_csv(db, src, member.filename)
            else:
                with path.open(encoding='utf-8-sig') as src:
                    n = import_csv(db, src, path.name)
            print(f'{path}: {n} rows checked')
        for symbol, n, first, last in db.execute('SELECT symbol,COUNT(*),MIN(time),MAX(time) FROM candles GROUP BY symbol ORDER BY symbol'):
            print(f'{symbol}: {n} bars, {dt.datetime.fromtimestamp(first / 1000, dt.timezone.utc).isoformat()} to {dt.datetime.fromtimestamp(last / 1000, dt.timezone.utc).isoformat()}')
    finally:
        db.close()


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--output', required=True, help='SQLite output; keep large datasets outside Git')
    p.add_argument('inputs', type=Path, nargs='+', help='HistData M1 ASCII/NT ZIP or CSV files')
    args = p.parse_args()
    try:
        prepare(args.inputs, args.output)
    except (ValueError, OSError, sqlite3.Error, zipfile.BadZipFile) as e:
        print(f'Error: {e}', file=sys.stderr)
        return 1
    return 0


if __name__ == '__main__':
    sys.exit(main())
