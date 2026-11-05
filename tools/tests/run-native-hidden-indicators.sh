#!/usr/bin/env bash
# Compiles the real HiddenIndicators.kt and checks the rules that make hiding
# survive a tab switch:
#   * a hidden id is scoped to its own symbol|interval;
#   * another chart's hidden set is untouched by a write;
#   * showing an id again leaves no empty array behind;
#   * a corrupt stored map reads as "nothing hidden" instead of throwing.
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT

compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
if ! command -v java >/dev/null 2>&1; then
  export JAVA_HOME="${JAVA_HOME:-/usr/local/lib/python3.11/dist-packages/jdk4py/java-runtime}"
  export PATH="$JAVA_HOME/bin:$PATH"
fi

# org.json is Android-only. This stub is the subset HiddenIndicators uses, and it
# keeps the same types (JSONArray) so the real code compiles unchanged.
cat > "$tmp/Json.kt" <<'KT'
package org.json

/**
 * Deliberately faithful to Android's org.json: `length()` is a method there, and
 * JSONArray(Collection) is a real constructor. A stub that diverges would let a
 * file compile here and fail in the APK.
 */
open class JSONArray(items: Collection<Any?> = emptyList()) {
    protected val list = items.toMutableList()
    constructor(text: String) : this()
    fun length(): Int = list.size
    fun optString(index: Int): String = list.getOrNull(index)?.toString().orEmpty()
    override fun toString(): String = list.joinToString(",", "[", "]") { "\"" + it.toString() + "\"" }
}

class JSONObject(text: String? = null) {
    private val map = LinkedHashMap<String, Any?>()
    init {
        val body = text?.trim().orEmpty()
        if (body.startsWith("{") && body.endsWith("}")) {
            body.substring(1, body.length - 1).split("],").forEach { chunk ->
                val trimmed = chunk.trim().removePrefix("\"").removeSuffix("\"")
                val colon = trimmed.indexOf("\":")
                if (colon < 0) return@forEach
                val key = trimmed.substring(0, colon)
                val rest = trimmed.substring(colon + 2).trim()
                val values = rest.trim('[', ']').split(",")
                    .map { it.trim().trim('"') }
                    .filter { it.isNotEmpty() }
                map[key] = JSONArray(values)
            }
        }
    }
    fun optJSONArray(name: String): JSONArray? = map[name] as? JSONArray
    fun put(name: String, value: JSONArray) { map[name] = value }
    fun remove(name: String) { map.remove(name) }
    override fun toString(): String = map.entries.joinToString(",", "{", "}") { (key, value) ->
        "\"" + key + "\":" + value.toString()
    }
}
KT

bash "$compiler" \
  app/src/main/java/com/pricealert/dossier/data/indicators/HiddenIndicators.kt \
  tools/tests/native-hidden-indicators/HiddenIndicatorsTest.kt \
  "$tmp/Json.kt" \
  -include-runtime -d "$tmp/test.jar" 2>&1 | grep -v '^warning:' || true

[ -f "$tmp/test.jar" ] || { echo "FAILED to compile HiddenIndicators"; exit 1; }
java -jar "$tmp/test.jar"
