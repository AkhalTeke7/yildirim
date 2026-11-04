#!/usr/bin/env python3
"""Persistence/migration and wiring guards; SQLite simulation, not a Room instrumentation test."""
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
ui = (base / 'java/com/pricealert/dossier/ui/alerts/AlertScreen.kt').read_text()
chartui = (base / 'java/com/pricealert/dossier/ui/markets/MarketsScreen.kt').read_text()
remote = (base / 'java/com/pricealert/dossier/remote/FeatureRoutes.kt').read_text()
source = (base / 'assets/pine/ict_market_structure.pine').read_bytes()
assert hashlib.sha256(source).hexdigest() == 'f190e5314e8b495d0c94de2a8587009b9171da288cc22379f9beb19c4c3edfd6'
assert 'version = 9' in db and 'MIGRATION_7_8' in db and 'MIGRATION_8_9' in db
part = db.split('private val MIGRATION_7_8', 1)[1].split('private val MIGRATION_8_9', 1)[0]
sql = re.findall(r'db\.execSQL\("([^\"]+)"\)', part)
assert len(sql) == 7
conn = sqlite3.connect(':memory:')
conn.execute('CREATE TABLE alerts (id TEXT PRIMARY KEY)')
conn.execute("INSERT INTO alerts VALUES ('pre-v8')")
for query in sql: conn.execute(query)
row = conn.execute('SELECT confirmationMode, confirmationConfig, armedAt, lastClosedBarTime, structureState, lastStructureEvent FROM alerts').fetchone()
assert row == ('none', '{}', 0, 0, '', ''), row
# v8 had no condition selector. Existing alerts return to normal price mode,
# and stale 5m checkpoints and armed state must be cleared.
conn.execute("INSERT INTO alerts (id, confirmationMode, armedAt, lastClosedBarTime, structureState, lastStructureEvent) VALUES ('v8-armed','mss5m',1234,5678,'old-state','old-status')")
conn.execute("INSERT INTO alerts (id, confirmationMode) VALUES ('v8-waiting','mss5m')")
part = db.split('private val MIGRATION_8_9', 1)[1].split('@Volatile', 1)[0]
match = re.search(r'db\.execSQL\((.*?)\)\s*\n\s*}', part, re.S)
assert match
query = ''.join(re.findall(r'"([^\"]*)"', match.group(1)))
conn.execute(query)
armed = conn.execute("SELECT confirmationMode, armedAt, lastClosedBarTime, structureState, lastStructureEvent FROM alerts WHERE id='v8-armed'").fetchone()
assert armed == ('none', 0, 0, '', ''), armed
assert conn.execute("SELECT confirmationMode, armedAt FROM alerts WHERE id='v8-waiting'").fetchone() == ('none', 0)
assert conn.execute("SELECT confirmationMode FROM alerts WHERE id='pre-v8'").fetchone() == ('none',)
# Exercise the actual conditional DELETE query against SQLite, including a stale
# price evaluation whose alert was edited to require confirmation.
claims = sqlite3.connect(':memory:')
claims.execute("CREATE TABLE alerts (id TEXT PRIMARY KEY, enabled INTEGER, armedAt INTEGER, confirmationMode TEXT, target REAL, state TEXT, targetPrecision INTEGER, targetInputValue TEXT, note TEXT, channel TEXT, symbol TEXT)")
claim_part = db.split('/** Claim a normal price crossing', 1)[1].split('suspend fun deleteIfPriceAlert', 1)[0]
claim_query = ''.join(re.findall(r'"([^\"]*)"', claim_part))
params = dict(id='price', target=100.0, direction='up', precision=2, targetInput='100.00', note='', channel='Phone', symbol='XAUUSD')
claims.execute("INSERT INTO alerts VALUES ('price', 1, 0, 'mss1m', 100.0, 'up', 2, '100.00', '', 'Phone', 'XAUUSD')")
assert claims.execute(claim_query, params).rowcount == 0
claims.execute("UPDATE alerts SET confirmationMode='none', target=101.0 WHERE id='price'")
assert claims.execute(claim_query, params).rowcount == 0
claims.execute("UPDATE alerts SET target=100.0 WHERE id='price'")
assert claims.execute(claim_query, params).rowcount == 1
assert claims.execute(claim_query, params).rowcount == 0
assert 'dao.arm(' in engine and 'StructureEventKind.MSS' in engine
assert 'MODE_NONE ->' in engine and 'deleteIfPriceAlert' in engine
assert 'withTransaction' in engine and 'deleteIfArmed' in engine
assert 'dropLast(1)' in monitor and 'requireSeriesCompletion = true' in monitor
assert 'app.chartFeed' not in monitor and 'feed.open(symbol, "1", 5000)' in monitor
assert 'MODE_MSS_1M' in monitor and 'MODE_NONE' in factory
assert 'AlertConditionPicker' in ui and 'AlertConditionPicker' in chartui
assert 'confirmationMode' in remote
print('OK — legacy and v8 migration, optional condition wiring, independent closed 1m feeds and exact Pine asset')
