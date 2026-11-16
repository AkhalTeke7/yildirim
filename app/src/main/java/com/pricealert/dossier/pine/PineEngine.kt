package com.pricealert.dossier.pine

/**
 * Public entry point: detect the script version, parse it, run it over the bars
 * and hand back everything the chart needs. Never throws — the caller always gets
 * either a result or a structured [PineError].
 */
object PineEngine {

    const val ENGINE_VERSION = "1.0"

    val SUPPORTED_VERSIONS = listOf(5, 6)

    data class Outcome(
        val result: PineRunResult?,
        val error: PineError?,
        val version: Int,
        val inputSpecs: List<PineInputSpec>,
    )

    fun detectVersion(source: String): Int {
        val match = Regex("""//\s*@version\s*=\s*(\d+)""").find(source)
            ?: Regex("""@version\s*=\s*(\d+)""").find(source)
        return match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 5
    }

    /**
     * Discover declarations before a chart feed is ready. The interpreter skips
     * all statements for an empty series, so use one neutral bar solely for
     * discovery; its drawings and prices are never exposed as market data.
     * An unrelated runtime failure does not prevent later declarations being
     * inspected. Unparseable scripts still yield no invented controls.
     */
    fun collectInputs(source: String): List<PineInputSpec> {
        val version = detectVersion(source)
        if (version !in SUPPORTED_VERSIONS) return emptyList()
        val program = try {
            PineParser(PineLexer(source).tokenize(), version).parseProgram()
        } catch (_: StackOverflowError) {
            return emptyList()
        } catch (_: Exception) {
            return emptyList()
        }
        val probe = PineBar(0L, 1.0, 1.0, 1.0, 1.0)
        return PineInterpreter(listOf(probe), emptyMap(), "60", "TEST", maxSteps = 300_000).discoverInputs(program)
    }

    fun execute(
        source: String,
        bars: List<PineBar>,
        settings: Map<String, String>,
        timeframe: String,
        symbol: String,
    ): Outcome {
        val version = detectVersion(source)
        if (version !in SUPPORTED_VERSIONS) {
            return Outcome(
                null,
                PineError(
                    1, 1,
                    "Pine Script v$version is not supported",
                    "Supported versions: v5 and v6. Change the header to //@version=6.",
                ),
                version,
                emptyList(),
            )
        }
        val program = try {
            val tokens = PineLexer(source).tokenize()
            PineParser(tokens, version).parseProgram()
        } catch (e: PineError) {
            return Outcome(null, e, version, emptyList())
        } catch (e: StackOverflowError) {
            return Outcome(null, PineError(1, 1, "Script is too deeply nested to parse"), version, emptyList())
        } catch (e: Exception) {
            return Outcome(
                null,
                PineError(1, 1, "Parse failure: ${e.message ?: e::class.java.simpleName}"),
                version,
                emptyList(),
            )
        }
        val interpreter = PineInterpreter(bars, settings, timeframe, symbol)
        return try {
            val result = interpreter.run(program)
            Outcome(result, null, version, result.inputs)
        } catch (e: PineError) {
            // Even on failure we surface the inputs so the settings pane is usable.
            Outcome(null, e, version, interpreter.partialInputs())
        } catch (e: StackOverflowError) {
            Outcome(null, PineError(1, 1, "Execution aborted: the script recursed too deeply"), version, interpreter.partialInputs())
        } catch (e: Exception) {
            Outcome(
                null,
                PineError(1, 1, "Runtime failure: ${e.message ?: e::class.java.simpleName}"),
                version,
                interpreter.partialInputs(),
            )
        }
    }
}
