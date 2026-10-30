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
 * Fails fast when the working copy got corrupted instead of letting Kotlin print
 * hundreds of "Expecting a top level declaration" errors spread over the file.
 *
 * That log shape means a source file either kept `<<<<<<<` / `>>>>>>>` merge
 * markers, or the same file was written twice (old copy + new copy appended),
 * which happens when a zip is re-extracted over an old folder or a conflicted
 * merge is committed by hand. The compiler itself is fine — the file on disk is
 * not.
 */
val sourceRoot = file("src")

val checkSourceIntegrity = tasks.register("checkSourceIntegrity") {
    group = "verification"
    description = "Detects merge-conflict markers and duplicated content in source files."
    doLast {
        val problems = mutableListOf<String>()
        sourceRoot.takeIf { it.exists() }?.walkTopDown()
            ?.filter { it.isFile && it.extension in setOf("kt", "kts", "xml") }
            ?.forEach { source ->
                val lines = source.readLines()
                if (lines.any { it.startsWith("<<<<<<<") } || lines.any { it.startsWith(">>>>>>>") }) {
                    problems += "${source.path}: git merge-conflict markers left in the file"
                }
                if (source.extension == "kt" && lines.count { it.trimStart().startsWith("package ") } > 1) {
                    problems += "${source.path}: more than one 'package' line (file was concatenated)"
                }
            }
        if (problems.isNotEmpty()) {
            throw GradleException(
                buildString {
                    append("Corrupted source files in this working copy:\n  ")
                    append(problems.joinToString("\n  "))
                    append("\n\nFix the checkout instead of editing around it, e.g.\n")
                    append("  git fetch origin && git reset --hard origin/main\n")
                    append("or delete the folder and extract/clone it again. ")
                    append("If you have uncommitted work, back it up first.\n")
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
