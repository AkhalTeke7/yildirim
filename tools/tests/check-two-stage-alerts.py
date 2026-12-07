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
# The schema version moves whenever a column is added, so the guard is that the
# migration chain is unbroken, not that it stops at one particular number.
assert re.search(r'version = (\d+)', db), 'the database declares a version'
assert 'MIGRATION_7_8' in db and 'MIGRATION_8_9' in db
assert 'MIGRATION_9_10' in db
version = int(re.search(r'version = (\d+)', db).group(1))
# Every declared migration must form an unbroken and registered path from the
# first schema version this app supports to the database's current version.
# This intentionally follows the schema rather than pinning one newest number.
definitions = {
    (int(start), int(end))
    for start, end, from_version, to_version in re.findall(
        r'private val MIGRATION_(\d+)_(\d+) = object : Migration\((\d+), (\d+)\)', db
    )
    if start == from_version and end == to_version
}
registered_block = db.split('.addMigrations(', 1)[1].split(')', 1)[0]
registered = {
    tuple(map(int, name.split('_')))
    for name in re.findall(r'MIGRATION_(\d+_\d+)', registered_block)
}
first_version = min(start for start, _ in definitions)
assert max(end for _, end in definitions) == version, 'a migration reaches the declared schema version'
for source_version in range(first_version, version):
    edge = (source_version, source_version + 1)
    assert edge in definitions, f'migration chain has a gap at {source_version}'
    assert edge in registered, f'{edge[0]}_{edge[1]} is not registered'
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
# v9 -> v10 adds the time-alert kind. Existing rows must keep meaning "price".
# Bound the slice at the *next migration*, so adding a later one cannot leak its
# columns into this assertion.
part = db.split('private val MIGRATION_9_10', 1)[1].split('private val MIGRATION_1', 1)[0]
columns = re.findall(r'ADD COLUMN (\w+) ([A-Z]+) NOT NULL DEFAULT (.+?)"', part)
assert columns == [('kind', 'TEXT', "'price'"), ('triggerTime', 'INTEGER', '0')], columns
for name, kind, default in columns:
    conn.execute(f'ALTER TABLE alerts ADD COLUMN {name} {kind} NOT NULL DEFAULT {default}')
assert conn.execute("SELECT kind, triggerTime FROM alerts WHERE id='pre-v8'").fetchone() == ('price', 0)
# v10 -> v11 adds the journal's stop price. Run it against a real table so a
# migration that forgets the DEFAULT is caught before it runs on a phone.
m = re.search(r'private val MIGRATION_10_11.*?db\.execSQL\("([^\"]+)"\)', db, re.S)
assert m, 'MIGRATION_10_11 exists and runs one statement'
stop_sql = m.group(1)
assert 'ADD COLUMN stop' in stop_sql, stop_sql
conn.execute('CREATE TABLE trades (id INTEGER PRIMARY KEY, pair TEXT)')
conn.execute("INSERT INTO trades (id, pair) VALUES (1, 'Gold / USD')")
conn.execute(stop_sql)
assert conn.execute('SELECT stop FROM trades WHERE id=1').fetchone() == ('',)

assert 'dueTimeAlerts' in db and 'deleteIfTimeAlert' in db
assert 'processTimeAlerts' in engine and 'fireTime' in engine and 'source = "time"' in engine
assert 'createTime' in factory and 'KIND_TIME' in factory
tick_service = (base / 'java/com/pricealert/dossier/alert/TradingViewStreamService.kt').read_text()
assert 'TIME_TICK_MS' in tick_service and 'processTimeAlerts' in tick_service
assert '"kind", alert.kind' in (base / 'java/com/pricealert/dossier/remote/RemoteJson.kt').read_text()
assert 'KIND_TIME' in remote and 'triggerTime' in remote

# ------------------------------------------------------------------ time alerts
# SQLite is the authority for what the clock asks the database, so run both time
# queries against a real table rather than trusting a substring match.
clock = sqlite3.connect(':memory:')
clock.execute(
    "CREATE TABLE alerts (id TEXT PRIMARY KEY, enabled INTEGER, kind TEXT, triggerTime INTEGER, " +
        "channel TEXT, armedAt INTEGER, confirmationMode TEXT, target REAL, state TEXT)"
)
rows = [
    ('due', 1, 'time', 500, 'Phone'),
    ('later', 1, 'time', 900, 'Phone'),
    ('past-paused', 0, 'time', 100, 'Phone'),
    ('price', 1, 'price', 0, 'Phone'),
]
clock.executemany(
    "INSERT INTO alerts (id, enabled, kind, triggerTime, channel, armedAt, confirmationMode, target, state) " +
        "VALUES (?, ?, ?, ?, ?, 0, 'none', 100.0, 'up')", rows,
)
def query_before(function: str) -> str:
    """The @Query text immediately above a DAO function, not the next one's."""
    head = db.split(f'suspend fun {function}', 1)[0]
    block = head.rsplit('@Query', 1)[1]
    return ''.join(re.findall(r'"([^\"]*)"', block))

due_query = query_before('dueTimeAlerts')
assert clock.execute(due_query, {'now': 400}).fetchall() == [], 'nothing rings early'
assert [row[0] for row in clock.execute(due_query, {'now': 500})] == ['due']
assert [row[0] for row in clock.execute(due_query, {'now': 10_000})] == ['due', 'later']
assert 'price' not in [row[0] for row in clock.execute(due_query, {'now': 10_000})], 'a price alert never rings on the clock'
next_query = query_before('nextTimeAlert')
assert clock.execute(next_query, {'now': 0}).fetchone()[0] == 'due'
assert clock.execute(next_query, {'now': 500}).fetchone()[0] == 'later'
assert clock.execute(next_query, {'now': 900}).fetchone() is None
# The claim is idempotent and refuses a moment that changed under it.
claim_query = query_before('deleteIfTimeAlert')
assert clock.execute(claim_query, {'id': 'later', 'triggerTime': 901, 'channel': 'Phone'}).rowcount == 0
assert clock.execute(claim_query, {'id': 'later', 'triggerTime': 900, 'channel': 'Bale'}).rowcount == 0
assert clock.execute(claim_query, {'id': 'later', 'triggerTime': 900, 'channel': 'Phone'}).rowcount == 1
assert clock.execute(claim_query, {'id': 'later', 'triggerTime': 900, 'channel': 'Phone'}).rowcount == 0
assert clock.execute("SELECT COUNT(*) FROM alerts WHERE id='price'").fetchone()[0] == 1

# The delivery path must exist in the engine, never through the price claim.
assert 'deleteIfTimeAlert' in engine.split('private suspend fun fireTime', 1)[1].split('suspend fun testSound', 1)[0]
assert 'deleteIfPriceAlert' not in engine.split('private suspend fun fireTime', 1)[1].split('suspend fun testSound', 1)[0]
assert 'processTimeAlerts()' in engine and 'evaluateSnapshot' in engine
assert 'processTimeAlerts' in tick_service
# The alert screen names the kind instead of pretending a clock has a direction.
screen = (base / 'java/com/pricealert/dossier/ui/alerts/AlertScreen.kt').read_text()
assert 'isTimeAlert' in screen and 'TIME' in screen
print('OK — legacy and v8 migration, optional condition wiring, clock-fired time alerts and exact Pine asset')
