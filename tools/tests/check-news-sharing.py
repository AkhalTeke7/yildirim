#!/usr/bin/env python3
"""Source regression guards; these do not execute Android storage/HTTP."""
from pathlib import Path
root = Path(__file__).resolve().parents[2] / 'app/src/main/java/com/pricealert/dossier'
native = (root / 'ui/news/NewsScreen.kt').read_text(encoding="utf-8")
remote = (root / 'remote/FeatureRoutes.kt').read_text(encoding="utf-8").split('private fun Route.newsRoutes', 1)[1].split('// =========================================================================== ai', 1)[0]
cache = (root / 'data/local/NewsEventCache.kt').read_text(encoding="utf-8")
api = (root / 'data/local/EventsApi.kt').read_text(encoding="utf-8")
assert 'container.newsEventCache.read(from, to)' in native
assert 'container.newsEventCache.write(' in native
assert 'deps.app.newsEventCache' in remote
assert 'getSharedPreferences("news_events_cache", Context.MODE_PRIVATE)' in cache
assert '"v2_week_$from"' in cache
assert 'getSharedPreferences("news_events_cache"' not in native
assert 'it.time in from until to' in cache
assert 'countries == COUNTRIES' in remote
assert 'call.query("refresh") != "1"' in remote
assert 'defaultWeekOffset()' in remote and 'internal fun defaultWeekOffset()' in native
assert '.put("stale", warning != null)' in remote
assert 'if (!shared || !cache.contains(range.first))' in remote
assert 'fetchCalendarWeek(fromIso, toIso, COUNTRIES)' in native
assert 'fetchCalendarWeek(fromIso, toIso, countries)' in remote
assert 'catch (cancel: kotlinx.coroutines.CancellationException)' in api
assert 'fetchEvents(fromIso, toIso, countries, -1)' in api
assert 'fetchEvents(fromIso, toIso, countries, 0)' in api
assert 'error !is SocketTimeoutException' in api
web = (Path(__file__).resolve().parents[2] / 'app/src/main/assets/remote/js/views/news.js').read_text(encoding="utf-8")
assert 'function savedNotice' in web and "class: 'news-notice', role: 'status'" in web
assert 'table({' not in web
assert 'function calendarDays()' in web and 'function eventCard(event)' in web
assert '.put("days", JSONArray(weekdayMidnights(offset)))' in remote
print('OK — shared native preferences/week/fetch policy, country isolation and explicit stale/refresh source guards')
