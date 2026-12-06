#!/usr/bin/env python3
"""Source wiring guard; native rendering still requires an Android device."""
from pathlib import Path
root = Path(__file__).resolve().parents[2] / 'app/src/main/java/com/pricealert/dossier/ui'
picker = (root / 'components/ColorPickerDialog.kt').read_text()
design = (root / 'bento/BentoDesign.kt').read_text()
panel = (root / 'indicators/IndicatorsPanel.kt').read_text()
tools = (root / 'bento/BentoToolScreens.kt').read_text()
workspaces = (root / 'bento/BentoWorkspaces.kt').read_text()
assert 'BentoCornerCutoutShape(topStart = 26.dp, bottomCorners = 26.dp)' in picker
assert 'BentoCornerClose(onDismiss, Modifier.align(Alignment.TopEnd)' in picker
assert 'label = "Close colour picker"' in picker
assert 'Modifier.size(if (bento) 42.dp else 36.dp)' not in picker, 'header swatch must not impersonate close'
assert 'Modifier.size(32.dp).clip(CircleShape).background(Color(previewArgb))' in picker, 'HEX preview remains'
assert 'fun BentoCornerHeader(' in design
header = design.split('fun BentoCornerHeader(', 1)[1].split('/** Close affordance:', 1)[0]
assert 'BentoCornerCutoutShape' in header and 'BentoCornerClose(' in header
assert '.padding(start = 18.dp, top = 14.dp, end = 78.dp' in header, 'text clears cutout'
assert 'BentoCornerHeader(' in panel and 'label = "Close indicator settings"' in panel
indicators = tools.split('fun BentoIndicatorsScreen(', 1)[1].split('fun BentoChartStyleScreen(', 1)[0]
style = tools.split('fun BentoChartStyleScreen(', 1)[1]
assert 'BentoCornerHeader(' in indicators and 'BentoCornerHeader(' in style
assert '× CLOSE' not in indicators + style
assert 'Pinned tools & hidden pairs' not in tools
assert 'Pinned tools & hidden instruments' not in workspaces
assert 'BentoCapabilityWorkspace("chart-style")' not in style, 'no alternate sheet reintroduces the removed controls'
print('OK — native chart/indicator closes share cutout geometry; picker has real X plus HEX preview; surface has no pinned/hidden controls')
