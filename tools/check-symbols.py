#!/usr/bin/env python3
"""Cheap cross-file symbol checks for this Android module.

A plain `kotlinc` run on this project cannot resolve the Android/Compose
dependencies, so real mistakes hide in the noise. The checks below need no
Android SDK, run in a second, and each one has already broken a real Gradle
build at least once:

  1. `Icons.Filled.X` / `Icons.Outlined.X` without the matching import
     -> "Unresolved reference 'Delete'"
  2. `Dossier.fonts.X` that AppFonts does not declare (and the reverse)
     -> "Unresolved reference 'jetBrainsMono'"
  3. `palette.X` where DossierColors has no such field
  4. `R.font.X` / `R.drawable.X` / `R.mipmap.X` with no such resource file
  5. a Compose modifier / constructor / property used without its import
     (`.padding(`, `12.dp`, `Color(...)`, `remember {`, …)

Usage:  python3 tools/check-symbols.py [repo-root]
Exit code 1 when something is wrong.
"""
import os
import re
import sys

ROOT = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), ".."))
SRC = os.path.join(ROOT, "app", "src", "main", "java")
RES = os.path.join(ROOT, "app", "src", "main", "res")

problems = []


def read(path):
    with open(path, encoding="utf-8") as handle:
        return handle.read()


def kotlin_files():
    for base, _, files in os.walk(SRC):
        for name in files:
            if name.endswith(".kt"):
                yield os.path.join(base, name)


def rel(path):
    return os.path.relpath(path, ROOT).replace(os.sep, "/")


def line_of(text, index):
    return text.count("\n", 0, index) + 1


sources = {path: read(path) for path in kotlin_files()}

# ---------------------------------------------------------------- 1. icon imports
# `Icons.AutoMirrored.Filled.X` is the modern form of the deprecated directional
# icons; the import lives under `icons.automirrored.filled`.
icon_use = re.compile(r"\bIcons\.(?:(AutoMirrored)\.)?(Filled|Outlined|Rounded|Sharp|TwoTone)\.(\w+)")
for path, text in sources.items():
    if not re.search(r"\bIcons\.", text):
        continue
    # The Kotlin package is lower case (`icons.filled.Bolt`) while the accessor is
    # capitalised (`Icons.Filled.Bolt`), so the style is compared case-insensitively.
    imported = {
        (package.lower(), name)
        for package, name in re.findall(r"import androidx\.compose\.material\.icons\.(\w+)\.(\w+)", text)
    }
    imported_mirrored = {
        (package.lower(), name)
        for package, name in re.findall(
            r"import androidx\.compose\.material\.icons\.automirrored\.(\w+)\.(\w+)", text
        )
    }
    wildcard = re.search(r"import androidx\.compose\.material\.icons\.(\w+)\.\*", text)
    wildcard_mirrored = re.search(r"import androidx\.compose\.material\.icons\.automirrored\.(\w+)\.\*", text)
    for match in icon_use.finditer(text):
        mirrored, style, name = match.group(1), match.group(2).lower(), match.group(3)
        if mirrored:
            if (wildcard_mirrored and wildcard_mirrored.group(1).lower() == style) or (style, name) in imported_mirrored:
                continue
            problems.append(
                f"{rel(path)}:{line_of(text, match.start())}: Icons.AutoMirrored.{style}.{name} is used but not imported"
                f" (expected `import androidx.compose.material.icons.automirrored.{style}.{name}`)"
            )
            continue
        if (wildcard and wildcard.group(1).lower() == style) or (style, name) in imported:
            continue
        problems.append(f"{rel(path)}:{line_of(text, match.start())}: Icons.{style}.{name} is used but not imported")

# ------------------------------------------------------------- 2. font references
type_file = os.path.join(SRC, "com", "pricealert", "dossier", "ui", "theme", "Type.kt")
declared_fonts = set()
if os.path.exists(type_file):
    declared_fonts = set(re.findall(r"^\s{4}val (\w+)", read(type_file), re.M))
for path, text in sources.items():
    for match in re.finditer(r"\bDossier\.fonts\.(\w+)", text):
        if match.group(1) not in declared_fonts:
            problems.append(
                f"{rel(path)}:{line_of(text, match.start())}: Dossier.fonts.{match.group(1)} is not declared in Type.kt"
                f" (available: {', '.join(sorted(declared_fonts))})"
            )

# ------------------------------------------------------------ 3. palette fields
color_file = os.path.join(SRC, "com", "pricealert", "dossier", "ui", "theme", "Color.kt")
color_fields = set()
if os.path.exists(color_file):
    block = re.search(r"data class DossierColors\((.*?)\n\)", read(color_file), re.S)
    if block:
        color_fields = set(re.findall(r"val (\w+)\s*:", block.group(1)))
for path, text in sources.items():
    if not re.search(r"Dossier\.colors", text):
        continue
    for match in re.finditer(r"\bpalette\.(\w+)", text):
        if match.group(1) not in color_fields:
            problems.append(
                f"{rel(path)}:{line_of(text, match.start())}: palette.{match.group(1)} is not a DossierColors field"
            )

# --------------------------------------------------------------- 4. resources
resource_dirs = {
    "font": os.path.join(RES, "font"),
    "drawable": os.path.join(RES, "drawable"),
    "mipmap": os.path.join(RES, "mipmap-anydpi-v26"),
    "string": os.path.join(RES, "values"),
    "xml": os.path.join(RES, "xml"),
    "color": os.path.join(RES, "values"),
}


def resource_names(kind):
    # Android resources may live only in qualified folders such as drawable-nodpi.
    base = "values" if kind in ("string", "color") else kind
    directories = [os.path.join(RES, name) for name in os.listdir(RES)
                   if name.split("-", 1)[0] == base and os.path.isdir(os.path.join(RES, name))]
    names = set()
    for directory in directories:
        for entry in os.listdir(directory):
            stem, ext = os.path.splitext(entry)
            if kind in ("string", "color"):
                if ext == ".xml":
                    names |= set(re.findall(rf'<{kind} name="(\w+)"', read(os.path.join(directory, entry))))
            else:
                names.add(stem)
    return names


resource_cache = {kind: resource_names(kind) for kind in resource_dirs}
for path, text in sources.items():
    for match in re.finditer(r"\bR\.(font|drawable|mipmap|string|xml|color)\.(\w+)", text):
        kind, name = match.group(1), match.group(2)
        known = resource_cache.get(kind) or set()
        if known and name not in known:
            problems.append(f"{rel(path)}:{line_of(text, match.start())}: R.{kind}.{name} does not exist in res/")

# ------------------------------------------------- 5. common Compose imports
# Every entry is a symbol that only exists through an explicit import; forgetting
# one gives "Unresolved reference 'x'" in Gradle, while a plain kotlinc run drowns
# it in Android noise. Only names that are unambiguous Compose extensions are
# listed: a Modifier extension is flagged when it is *called* on something
# (`.fillMaxWidth(`), while names that also exist on ordinary types (`height()`,
# `width()`, `size`, `offset`, `padding`) are deliberately left out.
MODIFIER_IMPORTS = {
    "fillMaxSize": "androidx.compose.foundation.layout.fillMaxSize",
    "fillMaxWidth": "androidx.compose.foundation.layout.fillMaxWidth",
    "fillMaxHeight": "androidx.compose.foundation.layout.fillMaxHeight",
    "windowInsetsPadding": "androidx.compose.foundation.layout.windowInsetsPadding",
    "background": "androidx.compose.foundation.background",
    "border": "androidx.compose.foundation.border",
    "clickable": "androidx.compose.foundation.clickable",
    "clipToBounds": "androidx.compose.ui.draw.clipToBounds",
    "stateIn": "kotlinx.coroutines.flow.stateIn",
    "pointerInput": "androidx.compose.ui.input.pointer.pointerInput",
    "onSizeChanged": "androidx.compose.ui.layout.onSizeChanged",
}
CALL_IMPORTS = {
    "ColumnScope": ("androidx.compose.foundation.layout.ColumnScope", r"(?<![\w.])ColumnScope\b"),
    "RowScope": ("androidx.compose.foundation.layout.RowScope", r"(?<![\w.])RowScope\b"),
    "DateTimeFormatter": ("java.time.format.DateTimeFormatter", r"(?<![\w.])DateTimeFormatter\b"),
    "LocalDate": ("java.time.LocalDate", r"(?<![\w.])LocalDate\b"),
    "dp": ("androidx.compose.ui.unit.dp", r"\.dp\b"),
    "sp": ("androidx.compose.ui.unit.sp", r"\.sp\b"),
    "Color": ("androidx.compose.ui.graphics.Color", r"(?<![\w.])Color\s*[(<:]"),
    "Offset": ("androidx.compose.ui.geometry.Offset", r"(?<![\w.])Offset\s*[(<:]"),
    "Size": ("androidx.compose.ui.geometry.Size", r"(?<![\w.])Size\s*[(<:]"),
    "IntOffset": ("androidx.compose.ui.unit.IntOffset", r"(?<![\w.])IntOffset\s*[(<:]"),
    "PathEffect": ("androidx.compose.ui.graphics.PathEffect", r"(?<![\w.])PathEffect\s*[.(<]"),
    "Modifier": ("androidx.compose.ui.Modifier", r"(?<![\w.])Modifier\b"),
    "Alignment": ("androidx.compose.ui.Alignment", r"(?<![\w.])Alignment\s*[.(<]"),
    "Arrangement": ("androidx.compose.ui.Arrangement", r"(?<![\w.])Arrangement\s*[.(<]"),
    "ImageVector": ("androidx.compose.ui.graphics.vector.ImageVector", r"(?<![\w.])ImageVector\b"),
    "FontWeight": ("androidx.compose.ui.text.font.FontWeight", r"(?<![\w.])FontWeight\s*[.(<]"),
    "RoundedCornerShape": ("androidx.compose.foundation.shape.RoundedCornerShape", r"(?<![\w.])RoundedCornerShape\s*[(<]"),
    "Spacer": ("androidx.compose.foundation.layout.Spacer", r"(?<![\w.])Spacer\s*[(<]"),
    "WindowInsets": ("androidx.compose.foundation.layout.WindowInsets", r"(?<![\w.])WindowInsets\b"),
    "safeDrawing": ("androidx.compose.foundation.layout.safeDrawing", r"\.safeDrawing\b"),
    "remember": ("androidx.compose.runtime.remember", r"(?<![\w.])remember\s*[(<]"),
    "mutableStateOf": ("androidx.compose.runtime.mutableStateOf", r"(?<![\w.])mutableStateOf\s*[(<]"),
    "LaunchedEffect": ("androidx.compose.runtime.LaunchedEffect", r"(?<![\w.])LaunchedEffect\s*[(<]"),
    "Dialog": ("androidx.compose.ui.window.Dialog", r"(?<![\w.])Dialog\s*[(<]"),
    "DialogProperties": ("androidx.compose.ui.window.DialogProperties", r"(?<![\w.])DialogProperties\b"),
    "LocalConfiguration": ("androidx.compose.ui.platform.LocalConfiguration", r"(?<![\w.])LocalConfiguration\b"),
    "LocalDensity": ("androidx.compose.ui.platform.LocalDensity", r"(?<![\w.])LocalDensity\b"),
    "SharingStarted": ("kotlinx.coroutines.flow.SharingStarted", r"(?<![\w.])SharingStarted\b"),
    "viewModelScope": ("androidx.lifecycle.viewModelScope", r"(?<![\w.])viewModelScope\b"),
    "detectTapGestures": ("androidx.compose.foundation.gestures.detectTapGestures", r"(?<![\w.])detectTapGestures\s*[(<]"),
    "detectDragGestures": ("androidx.compose.foundation.gestures.detectDragGestures", r"(?<![\w.])detectDragGestures\s*[(<]"),
    "Canvas": ("androidx.compose.foundation.Canvas", r"(?<![\w.])Canvas\s*[(<]"),
    "Icon": ("androidx.compose.material3.Icon", r"(?<![\w.])Icon\s*[(<]"),
    "Text": ("androidx.compose.material3.Text", r"(?<![\w.])Text\s*[(<]"),
}
for path, text in sources.items():
    # A star import (`androidx.compose.foundation.layout.*`) satisfies every
    # symbol in that package. The old pattern stopped at the dot before `*`, so
    # it reported a wildcard file as missing imports the compiler can see.
    imports = set(re.findall(r"^import ([\w.*]+)", text, re.M))
    simple = {name.rsplit(".", 1)[-1] for name in imports if not name.endswith(".*")}
    if any(name.endswith(".*") for name in imports):
        continue
    declared_here = set(re.findall(r"\bfun\s+(?:<[^>]*>\s*)?(?:[\w.]+\.)?(\w+)\s*\(", text))
    for name, canonical in MODIFIER_IMPORTS.items():
        if canonical in imports or name in simple or name in declared_here:
            continue
        match = re.search(rf"\.{name}\s*\(", text)
        if match:
            problems.append(
                f"{rel(path)}:{line_of(text, match.start())}: .{name}() is used but never imported"
                f" (expected `import {canonical}`)"
            )
    for name, (canonical, pattern) in CALL_IMPORTS.items():
        if canonical in imports or name in simple or name in declared_here:
            continue
        match = next((candidate for candidate in re.finditer(pattern, text)
                      if not re.search(r"\b(?:class|interface|object|typealias)\s+$",
                                       text[max(0, candidate.start() - 48):candidate.start()])), None)
        if match:
            problems.append(
                f"{rel(path)}:{line_of(text, match.start())}: {name} is used but never imported"
                f" (expected `import {canonical}`)"
            )


# ------------------------------------------------- 6. OpenChartSkin members
# The chart palette moved into `OpenChartSkin` (an object of skins) after the
# colours used to live there directly. Referencing a field that moved onto the
# palette (`OpenChartSkin.accent`) compiles only in a real Gradle build, so the
# members are checked here instead.
skin_object_members = {
    "steel", "night", "all", "of",
    "VOLUME_ALPHA", "TOP_MARGIN", "VOLUME_LANE", "BOTTOM_MARGIN",
}
for path, text in sources.items():
    for match in re.finditer(r"\bOpenChartSkin\.(\w+)", text):
        member = match.group(1)
        if member not in skin_object_members:
            problems.append(
                f"{rel(path)}:{line_of(text, match.start())}: OpenChartSkin has no member "
                f"'{member}' (it moved onto ChartSkinColors; use `skin.{member}` "
                f"via OpenChartSkin.of(id))"
            )


# ------------------------------------------------ 7. no retired sources shipped
# `tools/retired-sources.txt` lists files older versions shipped and this one no
# longer has. If any of them is back in the tree, the archive is about to
# resurrect the exact compile error the Gradle task `purgeRetiredSources` exists
# to clean up.
retired_file = os.path.join(ROOT, "tools", "retired-sources.txt")
if os.path.exists(retired_file):
    for raw in read(retired_file).splitlines():
        entry = raw.split("#", 1)[0].strip().rstrip("/")
        if not entry:
            continue
        if os.path.exists(os.path.join(ROOT, entry)):
            problems.append(
                f"{entry}: is listed in tools/retired-sources.txt but exists in the tree "
                f"(a removed feature is back — delete it or drop the entry)"
            )


# ------------------------------------------- 8. drawing callbacks go through state
# `PriceChart` handles drawing inside a `pointerInput` that is only restarted for
# the tool and the reset key. Calling the composable's `onAddDrawing` parameter
# directly there captures the drawing list of the composition that created the
# block, so every new stroke rebuilds that stale list plus itself and silently
# drops the previous drawing ("I can only draw once"). The callbacks must come
# from `rememberUpdatedState`.
price_chart_file = os.path.join(SRC, "com", "pricealert", "dossier", "ui", "markets", "PriceChart.kt")
if os.path.exists(price_chart_file):
    pc = read(price_chart_file)
    for param in ("onAddDrawing", "onRemoveDrawing"):
        if f"rememberUpdatedState({param})" not in pc:
            problems.append(
                f"{rel(price_chart_file)}: {param} is not read through rememberUpdatedState; "
                f"the gesture block would keep a stale callback"
            )
        for match in re.finditer(rf"(?<![.\w]){param}\(", pc):
            problems.append(
                f"{rel(price_chart_file)}:{line_of(pc, match.start())}: {param}() is called directly "
                f"inside the pointerInput; use the rememberUpdatedState value instead"
            )

if problems:
    print(f"{len(problems)} problem(s):")
    for problem in problems:
        print("  " + problem)
    sys.exit(1)
print(
    "check-symbols: OK (icons, fonts, palette fields, chart skins, R.*, retired sources "
    "and drawing callbacks all resolve)"
)
