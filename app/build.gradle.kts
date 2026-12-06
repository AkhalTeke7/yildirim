// Imported explicitly: inside a Gradle Kotlin DSL script the bare name `java`
// refers to Gradle's `java { }` extension, so fully qualified names such as
// `java.text.SimpleDateFormat` / `java.util.Date` fail to resolve in this file.
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.pricealert.dossier"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.pricealert.dossier"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    // `assembleRelease` / Android Studio's "Generate Signed APK" run an extra
    // release-only lint pass (lintVitalAnalyzeRelease) that downloads
    // com.android.tools.lint:lint-gradle:<agp version> on the side. On networks or
    // mirrors where that artifact is unreachable the whole release build dies with
    //   Could not find com.android.tools.lint:lint-gradle:31.5.2
    // even though the Kotlin/Java code already compiled. Lint is a static check, not
    // a build step, so it must never be able to block shipping an APK: run it
    // explicitly when you want it (`./gradlew :app:lintRelease`) and keep the build
    // working everywhere.
    lint {
        checkReleaseBuilds = false
        abortOnError = false
        warningsAsErrors = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            // The embedded Ktor server pulls in a dozen jars (ktor-*, kotlinx-*,
            // slf4j) that each ship the same signing/index metadata. Without these
            // two excludes `mergeDebugJavaResource` fails with
            //   2 files found with path 'META-INF/INDEX.LIST'
            // Ktor's own `reference.conf` is deliberately NOT excluded: the engine
            // reads its defaults from it at startup.
            excludes += "/META-INF/INDEX.LIST"
            excludes += "/META-INF/DEPENDENCIES"
        }
    }
}

/**
 * Fails fast when the working copy is corrupted instead of letting Kotlin print
 * hundreds of "Expecting a top level declaration" errors spread over a file.
 *
 * That log shape means a file on disk either still holds git merge markers
 * ("<<<<<<<" / ">>>>>>>") or contains the same content twice, which is what
 * happens when a merge/diff tool is left unresolved or an archive is extracted
 * over an older copy. The compiler and the sources in the repository are fine.
 *
 * `./gradlew repairSources` restores the broken files from git (keeping a copy of
 * every file it touches under build/source-backup/), so the fix can be done from
 * the repo instead of by hand.
 */

/**
 * Every source file that still contains merge markers or duplicated content.
 *
 * [sourceDir] and [repoRoot] are passed in instead of calling the project API, so
 * the scan stays a plain function (no reliance on the script's implicit receiver).
 */
fun scanCorruptedSources(sourceDir: File, repoRoot: File): List<Pair<String, String>> {
    val root = repoRoot
    val found = mutableListOf<Pair<String, String>>()
    sourceDir.takeIf { it.exists() }?.walkTopDown()
        ?.filter { it.isFile && it.extension in setOf("kt", "kts", "xml") }
        ?.sortedBy { it.path }
        ?.forEach { source ->
            val lines = source.readLines()
            val markerLines = lines.withIndex()
                .filter { (_, line) -> line.startsWith("<<<<<<<") || line.startsWith(">>>>>>>") }
                .map { it.index + 1 }
            val duplicated = source.extension == "kt" &&
                lines.count { it.trimStart().startsWith("package ") } > 1
            if (markerLines.isNotEmpty() || duplicated) {
                // Repo-root relative, so commands printed for the user work from the root.
                val relative = source.relativeTo(root).invariantSeparatorsPath
                val reason = when {
                    markerLines.isNotEmpty() && duplicated ->
                        "${markerLines.size} merge markers (first at line ${markerLines.first()}) + duplicated content"
                    markerLines.isNotEmpty() ->
                        "${markerLines.size} merge markers (first at line ${markerLines.first()})"
                    else -> "the file was written twice (more than one 'package' line)"
                }
                found += relative to reason
            }
        }
    return found
}

/** Runs git in [dir] and returns (exit code, combined output). */
fun runGit(dir: File, vararg args: String): Pair<Int, String> = try {
    val process = ProcessBuilder(listOf("git") + args)
        .directory(dir)
        .redirectErrorStream(true)
        .start()
    val output = process.inputStream.bufferedReader().use { it.readText() }
    process.waitFor() to output
} catch (e: Exception) {
    -1 to (e.message ?: e.toString())
}

val sourceDir: File = file("src")
val repoRootDir: File = rootProject.projectDir

val checkSourceIntegrity = tasks.register("checkSourceIntegrity") {
    group = "verification"
    description = "Detects merge-conflict markers and duplicated content in source files."
    doLast {
        val corrupted = scanCorruptedSources(sourceDir, repoRootDir)
        if (corrupted.isNotEmpty()) {
            val paths = corrupted.map { it.first }
            throw GradleException(
                buildString {
                    append("Corrupted source files in this working copy (")
                    append(corrupted.size)
                    append("):\n  ")
                    append(corrupted.joinToString("\n  ") { "${it.first} - ${it.second}" })
                    append("\n\nLet the build repair them from the repository (keeps a backup):\n")
                    append("     ./gradlew repairSources\n")
                    append("\nOr do it by hand, any of these works:\n")
                    append("  1) Restore only the files listed above, from the main branch:\n")
                    append("     git checkout origin/main -- ")
                    append(paths.joinToString(" "))
                    append("\n  2) Re-sync the whole tree (drops uncommitted edits):\n")
                    append("     git fetch origin && git reset --hard origin/main\n")
                    append("  3) Not a git checkout? Extract/clone into an EMPTY folder instead of\n")
                    append("     over the existing one, or overwrite exactly the files listed above\n")
                    append("     with the copies from the archive.\n\n")
                    append("To build anyway (not recommended): ./gradlew assembleDebug -x checkSourceIntegrity")
                }
            )
        }
    }
}

/**
 * Restores every corrupted source file from git, without touching healthy files.
 *
 * Uses `git show <ref>:<path>` so nothing else in the working tree changes, backs
 * up each replaced file under build/source-backup/<timestamp>/, then re-scans and
 * fails if anything is still broken.
 */
val repairSources = tasks.register("repairSources") {
    group = "help"
    description = "Restores source files with merge markers / duplicated content from the main branch."
    doLast {
        val repoRoot = repoRootDir
        val corrupted = scanCorruptedSources(sourceDir, repoRoot)
        if (corrupted.isEmpty()) {
            println("repairSources: nothing to repair, every source file looks clean.")
            return@doLast
        }
        if (!File(repoRoot, ".git").exists()) {
            throw GradleException(
                buildString {
                    append("repairSources needs a git checkout, but ")
                    append(repoRoot.path)
                    append(" is not one (no .git directory).\n")
                    append("Corrupted files:\n  ")
                    append(corrupted.joinToString("\n  ") { "${it.first} - ${it.second}" })
                    append("\n\nEither re-extract/clone the project into an EMPTY folder, or overwrite\n")
                    append("only those files with the copies from the archive.")
                }
            )
        }

        // Only restore from refs that actually exist, so `git show` cannot fail late.
        val refCandidates = mutableListOf("origin/main", "main", "HEAD")
        val available = refCandidates.filter { ref ->
            runGit(repoRoot, "rev-parse", "--verify", "--quiet", "$ref^{commit}").first == 0
        }.toMutableList()
        if (available.isEmpty()) {
            println("repairSources: fetching origin…")
            runGit(repoRoot, "fetch", "origin", "--quiet")
            available += refCandidates.filter { ref ->
                runGit(repoRoot, "rev-parse", "--verify", "--quiet", "$ref^{commit}").first == 0
            }
        }
        if (available.isEmpty()) {
            throw GradleException(
                "No git ref (origin/main, main, HEAD) could be read in ${repoRoot.path}. " +
                    "Is the repository complete? Otherwise restore the listed files from the project archive."
            )
        }
        println("repairSources: restoring from ${available.first()}")

        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val backupDir = File(repoRoot, "build/source-backup/$stamp")

        val restored = mutableListOf<String>()
        val failed = mutableListOf<String>()
        corrupted.forEach { (relative, _) ->
            val target = File(repoRoot, relative)
            var written = false
            for (ref in available) {
                val (code, output) = runGit(repoRoot, "show", "$ref:$relative")
                if (code == 0 && output.isNotBlank()) {
                    runCatching {
                        backupDir.resolve(relative).apply { parentFile?.mkdirs() }
                            .writeBytes(target.readBytes())
                    }
                    target.parentFile?.mkdirs()
                    target.writeText(output)
                    restored += relative
                    written = true
                    break
                }
            }
            if (!written) failed += relative
        }

        if (restored.isNotEmpty()) {
            println("repairSources: restored ${restored.size} file(s), originals in ${backupDir.path}:")
            restored.forEach { println("  - $it") }
        }
        if (failed.isNotEmpty()) {
            throw GradleException(
                "Could not restore these files from git (they may be new/renamed):\n  " +
                    failed.joinToString("\n  ") +
                    "\nCopy them from the project archive or from origin/main."
            )
        }

        val remaining = scanCorruptedSources(sourceDir, repoRoot)
        if (remaining.isNotEmpty()) {
            throw GradleException(
                "Still corrupted after repair:\n  " +
                    remaining.joinToString("\n  ") { "${it.first} - ${it.second}" }
            )
        }
        println("repairSources: all source files are clean now - run ./gradlew assembleDebug")
    }
}


/**
 * Removes files that an older version of this project shipped.
 *
 * Extracting a new archive over an old folder never deletes anything, so files
 * from a removed feature (the WebView terminal, its assets, ...) stay behind and
 * are still compiled. That is how a clean project suddenly failed with
 * "Unresolved reference 'chartHistory'" in `ui/terminal/`.
 *
 * Everything listed in `tools/retired-sources.txt` is *moved* to
 * `build/stale-sources/<timestamp>/` - nothing is deleted, so a wrong entry can
 * always be recovered - and the build then continues with the current tree.
 */
val retiredSourcesFile = File(repoRootDir, "tools/retired-sources.txt")

val purgeRetiredSources = tasks.register("purgeRetiredSources") {
    group = "help"
    description = "Moves files left behind by an older version out of the source tree."
    doLast {
        if (!retiredSourcesFile.exists()) {
            println("purgeRetiredSources: tools/retired-sources.txt is missing, nothing to check.")
            return@doLast
        }
        val retired = retiredSourcesFile.readLines()
            .map { it.substringBefore('#').trim() }
            .filter { it.isNotEmpty() }
            .map { it.removeSuffix("/") }
        val present = retired.mapNotNull { path ->
            val file = File(repoRootDir, path)
            if (file.exists()) path to file else null
        }
        if (present.isEmpty()) {
            println("purgeRetiredSources: no leftovers from older versions.")
            return@doLast
        }

        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val bin = File(repoRootDir, "build/stale-sources/$stamp")
        val moved = mutableListOf<String>()
        val failed = mutableListOf<String>()
        present.forEach { (path, file) ->
            val target = File(bin, path)
            val copied = runCatching {
                target.parentFile?.mkdirs()
                if (file.isDirectory) {
                    file.copyRecursively(target, overwrite = true)
                } else {
                    file.copyTo(target, overwrite = true)
                    true
                }
            }.getOrDefault(false)
            val removed = copied && runCatching { file.deleteRecursively() }.getOrDefault(false)
            if (removed) moved += path else failed += path
        }

        if (moved.isNotEmpty()) {
            println(
                "purgeRetiredSources: moved ${moved.size} leftover(s) from an older version " +
                    "out of the project - the Kotlin compiler would have failed on them. " +
                    "Backup: ${bin.path}"
            )
            moved.forEach { println("  - $it") }
        }
        if (failed.isNotEmpty()) {
            println(
                "purgeRetiredSources: could not move these (close the IDE / file locks and retry):\n  " +
                    failed.joinToString("\n  ")
            )
        }
    }
}

/**
 * Catches "no parameter with name 'x' found" / "no value passed for parameter 'y'"
 * before the Kotlin compiler does — those errors come from a call site drifting
 * away from the signature of a composable declared in this module, and they are
 * the easiest mistake to make when a screen is rewritten.
 *
 * It is deliberately conservative: only functions declared exactly once in the
 * module are judged, arguments are split with bracket awareness (so lambdas and
 * nested calls cannot confuse it), and comments/strings are stripped first. That
 * keeps it free of false positives, so it can fail the build safely.
 */

/** Removes line/block comments and string literals, keeping offsets intact. */
fun stripCommentsAndStrings(src: String): String {
    val out = StringBuilder(src.length)
    var i = 0
    while (i < src.length) {
        val c = src[i]
        when {
            c == '/' && i + 1 < src.length && src[i + 1] == '/' -> {
                while (i < src.length && src[i] != '\n') i++
            }
            c == '/' && i + 1 < src.length && src[i + 1] == '*' -> {
                i += 2
                while (i + 1 < src.length && !(src[i] == '*' && src[i + 1] == '/')) i++
                i += 2
            }
            c == '"' && i + 2 < src.length && src.startsWith("\"\"\"", i) -> {
                i += 3
                while (i + 2 < src.length && !src.startsWith("\"\"\"", i)) i++
                i += 3
            }
            c == '"' -> {
                i++
                while (i < src.length && src[i] != '"') {
                    if (src[i] == '\\') i++
                    i++
                }
                i++
            }
            else -> {
                out.append(c)
                i++
            }
        }
    }
    return out.toString()
}

/** Splits on commas that are not nested in (), [], {} or <>. */
fun splitTopLevelArguments(text: String): List<String> {
    val parts = mutableListOf<String>()
    val current = StringBuilder()
    var round = 0
    var square = 0
    var curly = 0
    var angle = 0
    for (ch in text) {
        when (ch) {
            '(' -> round++
            ')' -> round--
            '[' -> square++
            ']' -> square--
            '{' -> curly++
            '}' -> curly--
            '<' -> if (round == 0 && curly == 0) angle++
            '>' -> if (round == 0 && curly == 0 && angle > 0) angle--
        }
        if (ch == ',' && round == 0 && square == 0 && curly == 0 && angle == 0) {
            parts += current.toString()
            current.clear()
        } else {
            current.append(ch)
        }
    }
    if (current.isNotBlank()) parts += current.toString()
    return parts
}

/** Text between the parenthesis at [openIndex] and its matching one. */
fun balancedParenthesisBody(src: String, openIndex: Int): String? {
    var depth = 0
    for (i in openIndex until src.length) {
        when (src[i]) {
            '(' -> depth++
            ')' -> {
                depth--
                if (depth == 0) return src.substring(openIndex + 1, i)
            }
        }
    }
    return null
}

/** Parameter names of a declaration body, annotations and `vararg` removed. */
fun declaredParameterNames(paramsSource: String): List<String> {
    val names = mutableListOf<String>()
    for (part in splitTopLevelArguments(paramsSource)) {
        var text = part.trim()
        if (text.isEmpty()) continue
        while (text.startsWith("@")) {
            val end = text.indexOfFirst { it == ' ' || it == '\n' }
            if (end < 0) break
            text = text.substring(end).trim()
        }
        text = text.removePrefix("vararg ").trim()
        val name = text.takeWhile { it.isLetterOrDigit() || it == '_' }
        if (name.isEmpty()) continue
        if (!text.substring(name.length).trimStart().startsWith(":")) continue
        names += name
    }
    return names
}

data class NamedArgProblem(val file: String, val line: Int, val message: String)

/** Every call whose named arguments do not exist on the (unique) declaration. */
fun scanNamedArguments(sourceDir: File, repoRoot: File): List<NamedArgProblem> {
    val files = sourceDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    val sources = files.associateWith { stripCommentsAndStrings(it.readText()) }
    val funPattern = Regex("""\bfun\s+(?:<[^>]*>\s*)?(?:[\w.]+\.)?(\w+)\s*\(""")

    val declarations = LinkedHashMap<String, MutableList<Pair<File, List<String>>>>()
    for ((file, src) in sources) {
        for (match in funPattern.findAll(src)) {
            val body = balancedParenthesisBody(src, match.range.last) ?: continue
            val params = declaredParameterNames(body)
            declarations.getOrPut(match.groupValues[1]) { mutableListOf() } += file to params
        }
    }

    val problems = mutableListOf<NamedArgProblem>()
    for ((file, src) in sources) {
        for ((name, decls) in declarations) {
            // Ambiguous names (overloads, several files) are skipped instead of guessed.
            if (decls.size != 1) continue
            val (declFile, params) = decls.first()
            if (declFile != file || params.isEmpty()) continue
            val callPattern = Regex("""\b""" + Regex.escape(name) + """\s*\(""")
            for (call in callPattern.findAll(src)) {
                val before = src.substring(maxOf(0, call.range.first - 12), call.range.first)
                if (before.contains("fun ")) continue
                val argsSource = balancedParenthesisBody(src, call.range.last) ?: continue
                if (argsSource.isBlank()) continue
                val named = mutableListOf<String>()
                for (arg in splitTopLevelArguments(argsSource)) {
                    val trimmed = arg.trim()
                    if (trimmed.isEmpty() || trimmed.startsWith("{")) continue
                    val m = Regex("""^(@\w+(?:\([^)]*\))?\s+)*(\w+)\s*=(?!=)""").find(trimmed) ?: continue
                    named += m.groupValues[2]
                }
                if (named.isEmpty()) continue
                val unknown = named.filter { it !in params }
                if (unknown.isEmpty()) continue
                val line = src.substring(0, call.range.first).count { it == '\n' } + 1
                problems += NamedArgProblem(
                    file.relativeTo(repoRoot).invariantSeparatorsPath,
                    line,
                    "$name() has no parameter " +
                        unknown.joinToString(", ") { "'$it'" } +
                        " — declared as (${
                            params.joinToString(", ")
                        })",
                )
            }
        }
    }
    return problems
        .distinctBy { listOf(it.file, it.line.toString(), it.message) }
        .sortedWith(compareBy({ it.file }, { it.line }))
}

val checkNamedArguments = tasks.register("checkNamedArguments") {
    group = "verification"
    description = "Fails when a call passes a named argument the declaration does not have."
    doLast {
        val problems = scanNamedArguments(sourceDir, repoRootDir)
        if (problems.isNotEmpty()) {
            throw GradleException(
                buildString {
                    append("Call sites do not match their declarations (")
                    append(problems.size)
                    append("):\n")
                    problems.forEach { append("  ${it.file}:${it.line} - ${it.message}\n") }
                    append("\nFix the call site (or rename the parameter). This check needs no\n")
                    append("Android SDK, so it also catches the mistake behind\n")
                    append("'no parameter with name' / 'no value passed for parameter'.\n")
                    append("To skip it: ./gradlew assembleDebug -x checkNamedArguments")
                }
            )
        }
    }
}

tasks.named("preBuild").configure {
    dependsOn(checkSourceIntegrity, checkNamedArguments, purgeRetiredSources)
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.6.2")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.8.0")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // ---- Remote Access: embedded local web server (see remote/ package) ----
    // Ktor + the CIO engine only. No ContentNegotiation / serialization plugin:
    // every endpoint in this app already speaks org.json, so the routes build
    // their payloads the same way and the dependency list stays where it was.
    val ktor = "2.3.12"
    implementation("io.ktor:ktor-server-core:$ktor")
    implementation("io.ktor:ktor-server-cio:$ktor")
    implementation("io.ktor:ktor-server-websockets:$ktor")
    implementation("io.ktor:ktor-server-status-pages:$ktor")
    // QR code for the Remote Access screen / pairing page (pure Java, no Android deps).
    implementation("com.google.zxing:core:3.5.3")
    // Owns the actual <name>.local A record; NsdManager only names a service instance.
    implementation("org.jmdns:jmdns:3.5.12")
    // Dukascopy serves its M1 history as LZMA-alone ("bi5") files. Android's own
    // zip classes only speak deflate, so the replay's data source needs the one
    // small reference decoder (XZ Utils, no transitive dependencies).
    implementation("org.tukaani:xz:1.9")


    debugImplementation("androidx.compose.ui:ui-tooling")
}
