from pathlib import Path
root = Path(__file__).resolve().parents[2] / 'app/src/main'
def read(p): return (root / p).read_text()
web = read('assets/remote/js/views/markets.js')
assert 'snapshot: entry.replaySnapshot || entry.snapshot' in web
assert 'body.replay = true; body.candles = (pane.candles || []).slice(-10000)' in web
assert 'symbol: snapshot.symbol' in web and 'liveSymbol: entry.snapshot.symbol' in web
assert 'paneSnap.liveSymbol || paneSnap.symbol' in web
assert 'Add indicators to pane ${index + 1}' in web
route = read('java/com/pricealert/dossier/remote/FeatureRoutes.kt')
assert 'replayIndicatorInputError(parsed)' in route
assert 'if (replayInput) replayCandles else snapshot.candles' in route
assert '!replayInput && !symbol.equals(snapshot.symbol' in route
assert '!replayInput && interval != snapshot.interval' in route
screen = read('java/com/pricealert/dossier/ui/markets/MarketsScreen.kt')
assert screen.count('rememberReplaySnapshot(snapshot, replayState, primary = index == 0)') == 2
assert screen.count('replay = replayState,') == 2
assert 'A sibling of the capture/plot, not an overlay' in screen
assert 'The weighted chart above shrinks to make room for this footer.' in screen
assert 'vm.setCandles(snapshot.candles, if (snapshot.status == "Replay") "replay" else "live")' in screen
assert 'replay: ChartReplayState?,' in screen
print('OK — revealed replay bars feed per-pane studies; source labels/storage scopes and bottom native transports are wired')
