#!/usr/bin/env python3
import contextlib
import datetime as dt
import importlib.util
import io
import sqlite3
import tempfile
import zipfile
from pathlib import Path

spec = importlib.util.spec_from_file_location('prepare', Path(__file__).resolve().parents[1] / 'histdata/prepare_history.py')
h = importlib.util.module_from_spec(spec)
spec.loader.exec_module(h)
with tempfile.TemporaryDirectory() as tmp, contextlib.redirect_stdout(io.StringIO()):
    tmp = Path(tmp)
    db = tmp / 'data.sqlite'
    name = 'DAT_NT_EURUSD_M1_2025.csv'
    csv = tmp / name
    csv.write_text('20250102 120000;1.1;1.2;1.0;1.15;0\n20250702 120000;1.1;1.2;1.0;1.15;0\n')
    z = tmp / 'HISTDATA_COM_NT_EURUSD_M1_2025.zip'
    with zipfile.ZipFile(z, 'w') as f:
        f.writestr(name, csv.read_text())
        f.writestr('status.txt', 'metadata')
    # Both the documented underscore form and the actual M12000 ZIP naming are accepted.
    assert h.ZIP_NAME.fullmatch('HISTDATA_COM_NT_EURUSD_M12000.zip')
    assert h.ZIP_NAME.fullmatch('HISTDATA_COM_NT_EURUSD_M1_2000.zip')
    h.prepare([z, csv], db)  # duplicates are idempotent across files
    with sqlite3.connect(db) as con:
        rows = list(con.execute('SELECT time FROM candles ORDER BY time'))
        assert len(rows) == 2
        assert rows[0][0] == int(dt.datetime(2025, 1, 2, 17, tzinfo=dt.timezone.utc).timestamp() * 1000)
        assert rows[1][0] == int(dt.datetime(2025, 7, 2, 17, tzinfo=dt.timezone.utc).timestamp() * 1000)  # no DST
    csv.write_text('20250101 120000;1.1;1.2;1.0;1.15;0\n20250102 120000;1.1;1.3;1.0;1.15;0\n')
    try:
        h.prepare([csv], db)
        raise AssertionError('conflicting duplicate accepted')
    except ValueError as e:
        assert 'conflicting candle' in str(e)
    with sqlite3.connect(db) as con:
        assert con.execute('SELECT COUNT(*) FROM candles').fetchone()[0] == 2  # failed file rolled back
    for row in ['20250101 120000;1.1;1.0;1.0;1.15;0', '20250101 120000;1;NaN;1;1;0',
                '20260101 120000;1;1;1;1;0', '20250101 120001;1;1;1;1;0']:
        try:
            h.parse_row(row, 'EURUSD', '2025')
            raise AssertionError('invalid row accepted')
        except ValueError:
            pass
    unrelated = tmp / 'unrelated.sqlite'
    with sqlite3.connect(unrelated) as con:
        con.execute('CREATE TABLE other(x)')
    try:
        h.prepare([z], unrelated)
        raise AssertionError('unrelated database accepted')
    except ValueError:
        pass
    with sqlite3.connect(unrelated) as con:
        assert [r[0] for r in con.execute("SELECT name FROM sqlite_master WHERE type='table'")] == ['other']
    # A provider archive may repeat a minute or step back at a clock edge; that
    # must import (first row wins) instead of failing the whole file.
    edge = tmp / 'DAT_NT_EURUSD_M1_2026.csv'
    edge.write_text('20260102 120000;1.1;1.2;1.0;1.15;0\n'
                    '20260102 120000;1.1;1.3;1.0;1.15;0\n'
                    '20260102 115900;1.1;1.2;1.0;1.15;0\n')
    with contextlib.redirect_stdout(io.StringIO()):
        h.prepare([edge], db)
    with sqlite3.connect(db) as con:
        assert con.execute('SELECT COUNT(*) FROM candles').fetchone()[0] == 4
        kept = con.execute('SELECT high FROM candles WHERE time = ?',
                           (int(dt.datetime(2026, 1, 2, 17, tzinfo=dt.timezone.utc).timestamp() * 1000),)).fetchone()
        assert kept[0] == 1.2, 'the first published row of a repeated minute is kept'
print('OK — streaming HistData import, fixed UTC-5, validation, deduplication and rollback')
