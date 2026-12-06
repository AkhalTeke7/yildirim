package org.json

import java.util.Base64

/** JVM test adapter only: Python's strict JSON decoder stands in for Android org.json. */
class JSONObject(raw: String) {
    private val fields: Map<String, Pair<String, String>>
    init {
        val process = ProcessBuilder("python3", "-c", """
import sys,json,base64
obj=json.load(sys.stdin)
assert isinstance(obj,dict)
b=lambda s:base64.b64encode(s.encode()).decode()
for key,value in obj.items():
 kind='s' if isinstance(value,str) else 'o' if isinstance(value,dict) else 'x'
 print(b(key)+'\t'+kind+'\t'+b(value if kind=='s' else json.dumps(value)))
""").start()
        process.outputStream.bufferedWriter().use { it.write(raw) }
        val output = process.inputStream.bufferedReader().readText()
        check(process.waitFor() == 0) { "Invalid JSON" }
        fun decode(value: String) = String(Base64.getDecoder().decode(value), Charsets.UTF_8)
        fields = output.lineSequence().filter { it.isNotEmpty() }.associate { line ->
            val parts = line.split('\t')
            decode(parts[0]) to (parts[1] to decode(parts[2]))
        }
    }
    fun optString(key: String): String = fields[key]?.takeIf { it.first == "s" }?.second ?: ""
    fun optJSONObject(key: String): JSONObject? = fields[key]?.takeIf { it.first == "o" }?.let { JSONObject(it.second) }
    constructor(): this("{}")
}
