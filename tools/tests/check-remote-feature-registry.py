#!/usr/bin/env python3
"""The endpoint board must describe real routes, and expose all public API handlers."""
import re
from pathlib import Path

root = Path('app/src/main/java/com/pricealert/dossier/remote')
registry = (root / 'RemoteFeatures.kt').read_text()
# The registry intentionally repeats shared operations in Journal and Analysis.
entries = set(re.findall(r'op\s*\(\s*"[^"]+"\s*,\s*"[^"]+"\s*,\s*"(GET|PUT|POST|DELETE)"\s*,\s*"(/[^\"]+)"', registry))
routes = set()
for filename in ('FeatureRoutes.kt', 'ServerRoutes.kt'):
    base = current = ''
    for line in (root / filename).read_text().splitlines():
        top = re.match(r'    route\("(/api[^\"]*)"\)', line)
        if top:
            base = current = top[1]
            continue
        nested = re.match(r'        route\("([^\"]+)"\)', line)
        if nested and base == '/api':
            current = base + '/' + nested[1]
            continue
        if base == '/api' and re.match(r'        }', line):
            current = base
        match = re.match(r'(        |            )(get|post|put|delete)(?:\("([^\"]+)"\))?\s*\{', line)
        if not match:
            continue
        indent, method, path = match.groups()
        if filename == 'FeatureRoutes.kt' and indent != '        ':
            continue
        if filename == 'ServerRoutes.kt' and (indent == '            ') != (current != base):
            continue
        if base:
            routes.add((method.upper(), current + ('/' + path if path else '')))
    if filename == 'ServerRoutes.kt':
        routes.update(('GET', path) for path in re.findall(r'webSocket\("([^\"]+)"\)', (root / filename).read_text()))
missing = routes - entries
stale = entries - routes
assert not missing, f'Routes missing from registry: {sorted(missing)}'
assert not stale, f'Registry operations with no route: {sorted(stale)}'
assert ('GET', '/api/markets/candles') in entries
assert ('GET', '/api/health') in entries
print(f'OK — {len(entries)} unique methods/paths match server routes')
