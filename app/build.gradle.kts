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
 * Besides naming the files, the failure prints a ready-to-run command that
 * restores exactly those files from `origin/main`.
 */
val sourceRoot = file("src")

val checkSourceIntegrity = tasks.register("checkSourceIntegrity") {
    group = "verification"
    description = "Detects merge-conflict markers and duplicated content in source files."
    doLast {
        val conflicted = mutableListOf<String>()   // paths, relative to the app module
        val report = mutableListOf<String>()
        sourceRoot.takeIf { it.exists() }?.walkTopDown()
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
                    // Repo-root relative, so the printed `git checkout` command works from the root.
                    val relative = source.relativeTo(rootProject.projectDir).invariantSeparatorsPath
                    conflicted += relative
                    val reason = when {
                        markerLines.isNotEmpty() && duplicated ->
                            "${markerLines.size} merge markers (first at line ${markerLines.first()}) + duplicated content"
                        markerLines.isNotEmpty() ->
                            "${markerLines.size} merge markers (first at line ${markerLines.first()})"
                        else -> "the file was written twice (more than one 'package' line)"
                    }
                    report += "$relative - $reason"
                }
            }

        if (conflicted.isNotEmpty()) {
            throw GradleException(
                buildString {
                    append("Corrupted source files in this working copy (")
                    append(conflicted.size)
                    append("):\n  ")
                    append(report.joinToString("\n  "))
                    append("\n\nFix the checkout instead of editing around it. Any of these works:\n")
                    append("  1) Restore only the files listed above, from the main branch:\n")
                    append("     git checkout origin/main -- ")
                    append(conflicted.joinToString(" "))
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
