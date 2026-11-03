#!/usr/bin/env python3
"""Persistence/migration and wiring guards for two-stage structure alerts."""
from pathlib import Path
import hashlib
import sqlite3
import re

root = Path(__file__).resolve().parents[2]
base = root / 'app/src/main'
db = (base / 'java/com/pricealert/dossier/data/db/DossierDatabase.kt').read_text()
engine = (base / 'java/com/pricealert/dossier/alert/AlertEngine.kt').read_text()
monitor = (base / 'java/com/pricealert/dossier/alert/StructureMonitor.kt').read_text()
factory = (base / 'java/com/pricealert/dossier/alert/AlertFactory.kt').read_text()
source = (base / 'assets/pine/ict_market_structure.pine').read_bytes()
assert hashlib.sha256(source).hexdigest() == 'f190e5314e8b495d0c94de2a8587009b9171da288cc22379f9beb19c4c3edfd6'
assert 'version = 8' in db and 'MIGRATION_7_8' in db
part = db.split('private val MIGRATION_7_8', 1)[1].split('@Volatile', 1)[0]
sql = re.findall(r'db\.execSQL\("([^\"]+)"\)', part)
assert len(sql) == 6
conn = sqlite3.connect(':memory:')
conn.execute('CREATE TABLE alerts (id TEXT PRIMARY KEY)')
conn.execute("INSERT INTO alerts VALUES ('legacy')")
for query in sql: conn.execute(query)
row = conn.execute('SELECT confirmationMode, confirmationConfig, armedAt, lastClosedBarTime, structureState, lastStructureEvent FROM alerts').fetchone()
assert row == ('mss5m', '{}', 0, 0, '', ''), row
assert 'dao.arm(' in engine and 'StructureEventKind.MSS' in engine
assert 'withTransaction' in engine and 'deleteIfArmed' in engine
assert 'dropLast(1)' in monitor and 'requireSeriesCompletion = true' in monitor
assert 'app.chartFeed' not in monitor and 'feed.open(symbol, "5", 5000)' in monitor
assert 'StructureConfirmationConfig.MSS_5M' in factory
print('OK — exact Pine asset, Room 7→8 defaults, two-stage wiring, independent closed 5m feeds')
