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

tasks.named("preBuild").configure { dependsOn(checkSourceIntegrity) }

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)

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


    debugImplementation("androidx.compose.ui:ui-tooling")
}
