#!/usr/bin/env python3
"""A provider holds named keys, and the phone, web and API all say which one is live.

Until now a provider could hold exactly one credential: `ai_providers_json` was
an object keyed by provider id, one `ProviderConfig` each. That made a second
OpenAI account impossible and made "which key am I paying with" unanswerable.

The vault is now a **list** of named credentials — `ProviderKey` with a stable
id, a provider id, a name, and its own key/model/endpoint — plus one
`ai_active_key` that names the credential chat uses. Everything else is derived:
`AppSettings.providers` and `AppSettings.activeProvider` still exist as a
one-key view (the provider's first key), so screens that predate naming keep
compiling, and `activeProviderId` resolves from the active key.

The dangerous part is the migration. A stored object must survive as entry #1 of
the list, or an update silently deletes every user's key. So this guard checks,
in order:

  1. storage — the list shape, the auto names, and a reader that still falls back
     to the old `ai_providers_json` object;
  2. the API — GET exposes `keys` per provider, POST writes one key (`keyId`,
     `newKey`, `name`), activate and delete accept a key id, and rename exists;
  3. chat — `AiChatRunner` resolves the active *key*, not the provider's first;
  4. each surface — Bento web keys sheet, Classic panel, phone Settings pane,
     Bento phone AI pane, and both chat labels;
  5. behaviour — `tools/tests/provider-keys.mjs` renders the Bento keys page in
     jsdom against a fake phone and adds, renames, activates and removes keys.

Run: python3 tools/tests/check-provider-keys.py
"""
from __future__ import annotations

import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
STORE = ROOT / "app/src/main/java/com/pricealert/dossier/data/SettingsStore.kt"
RUNNER = ROOT / "app/src/main/java/com/pricealert/dossier/data/ai/AiChatRunner.kt"
ROUTES = ROOT / "app/src/main/java/com/pricealert/dossier/remote/FeatureRoutes.kt"
REMOTE_JSON = ROOT / "app/src/main/java/com/pricealert/dossier/remote/RemoteJson.kt"
PHONE_SETTINGS = ROOT / "app/src/main/java/com/pricealert/dossier/ui/settings/SettingsScreen.kt"
PHONE_BENTO = ROOT / "app/src/main/java/com/pricealert/dossier/ui/bento/BentoSystemScreens.kt"
PHONE_CHAT = ROOT / "app/src/main/java/com/pricealert/dossier/ui/bento/BentoToolScreens.kt"
WEB_BENTO = ROOT / "app/src/main/assets/remote/js/bento/views/settings.js"
WEB_BENTO_AI = ROOT / "app/src/main/assets/remote/js/bento/views/ai.js"
WEB_BENTO_ACTIONS = ROOT / "app/src/main/assets/remote/js/bento/actions.js"
WEB_CLASSIC = ROOT / "app/src/main/assets/remote/js/providers.js"
WEB_CLASSIC_AI = ROOT / "app/src/main/assets/remote/js/views/ai.js"
STYLE = ROOT / "app/src/main/assets/remote/styles/bento.css"

FAILS: list[str] = []


def read(path: Path) -> str:
    if not path.exists():
        FAILS.append(f"{path.relative_to(ROOT)} is missing")
        return ""
    return path.read_text(encoding="utf-8")


def check(condition: bool, problem: str) -> None:
    if not condition:
        FAILS.append(problem)


def source_of(text: str, start: str, end: str) -> str:
    """The slice between two markers, or the whole file when they are absent."""
    begin = text.find(start)
    if begin < 0:
        return ""
    stop = text.find(end, begin + len(start))
    return text[begin:stop if stop > 0 else len(text)]


store = read(STORE)
runner = read(RUNNER)
routes = read(ROUTES)
remote_json = read(REMOTE_JSON)

# ------------------------------------------------------------------- 1. storage
check("data class ProviderKey(" in store, "ProviderKey: a credential needs a type of its own")
for field in ('val id: String', 'val providerId: String', 'val name: String', 'val apiKey: String',
              'val model: String', 'val baseUrl: String'):
    check(field in source_of(store, "data class ProviderKey(", ")\n"),
          f"ProviderKey must carry {field.strip()} — model and endpoint belong to each key")
check("val keys: List<ProviderKey>" in store, "AppSettings stores a list of keys, not a map of providers")
check('val activeKey: String = "demo"' in store, "one active key names the credential chat uses")
check("val activeKeyOrNull" in store, "the active credential must resolve to a ProviderKey")
check("val activeProviderId" in store, "the active provider is derived from the active key")
check("val providers: Map<String, ProviderConfig>" in store,
      "the one-key view must survive, or every older screen breaks")
check('PROVIDER_KEYS = stringPreferencesKey("ai_provider_keys_json")' in store,
      "named keys live in their own preference")
check('ACTIVE_KEY = stringPreferencesKey("ai_active_key")' in store, "the active key needs its own preference")

# naming: automatic, numbered, editable
naming = source_of(store, "private fun autoKeyName(", "\n    }")
check("autoKeyName(" in store, "a new key is named automatically")
check("autoKeyId(" in store, "a new key gets a stable id of its own")
check('"$base $index"' in naming,
      "the second key of a provider must be numbered (\"OpenAI 2\")")
check("suspend fun renameKey(" in store, "names are editable afterwards")
check("suspend fun removeKey(" in store, "a single named key can be removed on its own")
check("suspend fun setActiveKey(" in store, "activation follows a key")

# migration: the old object is still read, never merely overwritten
decode = source_of(store, "private fun decodeKeys(", "private fun activeKeyOf(")
check("rawLegacy" in decode and "JSONObject(rawLegacy)" in decode,
      "decodeKeys must read the old provider-keyed object as the first key")
check("providerById(providerId)?.name" in decode or "providerById(id)?.name" in decode,
      "a migrated key is named after its provider")
check("decodeKeys(p[Keys.PROVIDER_KEYS], p[Keys.PROVIDERS])" in store,
      "the settings flow must hand the legacy object to the reader")
check("activeKeyOf(p[Keys.ACTIVE_KEY], p[Keys.ACTIVE_PROVIDER]" in store,
      "the old active_provider must map onto the migrated list")
check('.put("providerId", key.providerId)' in store, "the encoded key records its provider")
check('prefs[Keys.PROVIDERS] = encodeProviders' not in store,
      "nothing may write the legacy provider-keyed object any more")

# ----------------------------------------------------------------------- 2. API
get_route = source_of(routes, 'get("providers") {', 'post("providers") {')
check('.put("activeKey", settings.activeKey)' in get_route, "GET /api/ai/providers returns the active key")
check('.put("keys", jsonArray(keys)' in get_route, "each provider lists its named keys")
check('keyCount' in get_route, "the provider's key count is exposed")
post_route = source_of(routes, 'post("providers") {', 'post("providers/activate")')
for token in ('body.text("keyId"', 'body.bool("newKey"', 'body.text("name"'):
    check(token in post_route, f"POST /api/ai/providers must understand {token.split('(')[1].rstrip(')')!r}")
check('saved?.id' in post_route and 'put("keyId"' in post_route,
      "the save answer reports which key it wrote")
activate = source_of(routes, 'post("providers/activate") {', 'delete("providers/{id}")')
check('body.text("keyId"' in activate and "settings.keyById(wanted)" in activate,
      "activation must resolve a key id before a provider id")
delete = source_of(routes, 'delete("providers/{id}") {', 'post("providers/rename")')
check("settings.keyById(id)" in delete and "removeKey(key.id)" in delete,
      "deleting a key id removes that one key; a provider id still clears them all")
check('post("providers/rename")' in routes, "a rename route exists for the list")
test_route = source_of(routes, 'post("providers/test") {', "\n    }\n}")
check("storedKey?.toConfig()" in test_route, "a test runs against the key it was given")
check('.put("keys", keys)' in remote_json and '.put("activeKey"' in remote_json,
      "GET /api/settings exposes the masked key list too")

# ------------------------------------------------------------------ 3. runtime
check("settingsSnapshot.activeKeyOrNull" in runner, "chat resolves the active key before the provider")
check("activeKey?.toConfig()" in runner, "the request is built from the active key's own model/endpoint")

# ----------------------------------------------------------------- 4. surfaces
# Bento web: a key page, one editor, and names on the rows.
bento = read(WEB_BENTO)
check("export async function openKeys(" in bento, "Bento web needs the per-provider key page")
check("export function openKeyEditor(" in bento, "Bento web needs a single-key editor")
check("sheet.close();" in bento and "stack: true" in bento and "onSaved" in bento,
      "saving a key closes the editor and repaints the key list")
check("key.name" in bento, "the Bento key list shows each credential's name")
check("newKey: key ? false : true" in bento, "the Bento editor adds a key instead of overwriting the first")
actions = read(WEB_BENTO_ACTIONS)
check("export const activateKey" in actions, "Bento has an action for activating one key")
check("export const removeKey" in actions, "Bento has an action for removing one key")
bento_ai = read(WEB_BENTO_AI)
check("activeKey = payload.activeKey" in bento_ai, "the Bento chat follows the active key")
check("activeCredential(" in bento_ai and "credentialLabel(" in bento_ai,
      "the Bento model menu lists credentials, by name")
check("activateKey(id)" in bento_ai, "the model menu activates a credential")
check(".b-provider-key__name" in read(STYLE), "the key rows have a style of their own")

# Classic web: the panel lists them inline.
classic = read(WEB_CLASSIC)
check("provider.keys || []" in classic, "Classic lists each provider's keys")
check("key.name" in classic, "Classic shows the names")
check("newKey: !key" in classic, "Classic adds a key rather than replacing the first")
check("{ keyId: key.id }" in classic, "Classic activates by key id")
classic_ai = read(WEB_CLASSIC_AI)
check("activeKey = payload.activeKey" in classic_ai, "the Classic console label follows the active key")

# Phone — Settings pane and Bento AI pane.
phone = read(PHONE_SETTINGS)
check("keysFor(catalog.id)" in phone, "the phone Settings pane lists saved keys per provider")
check("onActivateKey" in phone and "onRemoveKey" in phone, "each phone key can be used or removed alone")
check('"Add another key"' in phone, "the phone offers adding a second key")
check('label = "Key name"' in phone, "the phone lets a key be named")
bento_phone = read(PHONE_BENTO)
check("settings.keysFor(catalog.id)" in bento_phone, "the phone's Bento AI pane lists keys too")
check("keysFor(catalog.id)" in bento_phone and "activateKey(" in bento_phone,
      "the phone's Bento AI pane can activate one key")
check("settingsViewModel.saveKey" in bento_phone or "newKey = asNew" in bento_phone,
      "the phone's Bento AI pane adds rather than overwrites")
chat = read(PHONE_CHAT)
check("aiSettings.activeKeyOrNull" in chat, "the phone's chat header follows the active key")
check("keysFor(activeProviderId).size > 1" in chat, "with several keys the header names the live one")

# ------------------------------------------------------------- 5. execution
node = shutil.which("node")
if node:
    done = subprocess.run([node, "tools/tests/provider-keys.mjs"],
                          capture_output=True, text=True, timeout=180, cwd=ROOT)
    check(done.returncode == 0 and "named keys: listed, added without overwriting" in done.stdout,
          "provider-keys.mjs failed:\n" + (done.stdout + done.stderr).strip())
else:
    check(False, "node is required to exercise the Bento keys page")

if FAILS:
    print(f"{len(FAILS)} problem(s):")
    for problem in FAILS:
        print(f"  {problem}")
    sys.exit(1)
print("OK — every provider holds a list of named keys with their own model and endpoint; "
      "one key is live, the old single-key object migrates to entry #1, and the phone, "
      "Bento web and Classic web all list the names")
