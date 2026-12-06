from pathlib import Path
root = Path(__file__).resolve().parents[2] / 'app/src/main'
def read(p): return (root / p).read_text()
m = read('java/com/pricealert/dossier/ui/markets/MarketsScreen.kt')
assert 'onClose = { alertEditorOpen = false; drawOpen = false; targetText = "" }' in m
full = m.split('if (alertEditorOpen) {', 2)[-1].split('if (alertDrawingId', 1)[0]
assert full.count('alertArmed = false') >= 2, 'fullscreen Cancel and back both remove placement'
assert 'Close this form to adjust' not in m
picker = read('java/com/pricealert/dossier/ui/alerts/AlertConditionPicker.kt')
assert 'BentoToggle(yes, onChange)' in picker and 'FlowRow(' in picker
assert 'Confirm on this section' not in picker and 'Gap sizes are minimums' not in picker
engine = read('java/com/pricealert/dossier/data/ai/AiEngine.kt')
assert 'runDemo' not in engine and engine.count('runGuide(history, onEvent)') == 2
assert 'AppGuide.answer(' in engine
assert 'streamAnthropic(' in engine and 'streamGoogle(' in engine and 'streamOpenAi(' in engine
assert 'AppGuide.systemContext()' in read('java/com/pricealert/dossier/data/ai/AiChatRunner.kt')
assert 'id = "app-guide"' in read('java/com/pricealert/dossier/data/ai/Skills.kt')
guide = read('java/com/pricealert/dossier/data/ai/AppGuide.kt')
assert 'okhttp' not in guide and 'apiKey' not in guide and 'android.' not in guide
print('OK — Cancel/back clear native lines, Bento controls wrap, offline/no-key help and keyed provider reference are wired')
