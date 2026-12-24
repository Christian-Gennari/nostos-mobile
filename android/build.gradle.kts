import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.zip.ZipFile

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.roborazzi)
}

val nostosVersionName: String =
    providers
        .gradleProperty("nostosVersionName")
        .orElse("0.1.0")
        .get()
val nostosVersionCode: Int =
    providers
        .gradleProperty("nostosVersionCode")
        .map { it.toInt() }
        .orElse(1)
        .get()

val releaseKeystorePath: String? =
    providers.environmentVariable("NOSTOS_KEYSTORE_PATH").orNull
        ?: providers.gradleProperty("nostosKeystorePath").orNull
val releaseKeystorePassword: String? =
    providers.environmentVariable("NOSTOS_KEYSTORE_PASSWORD").orNull
        ?: providers.gradleProperty("nostosKeystorePassword").orNull
val releaseKeyAlias: String? =
    providers.environmentVariable("NOSTOS_KEY_ALIAS").orNull
        ?: providers.gradleProperty("nostosKeyAlias").orNull
val releaseKeyPassword: String? =
    providers.environmentVariable("NOSTOS_KEY_PASSWORD").orNull
        ?: providers.gradleProperty("nostosKeyPassword").orNull
val releaseSigningConfigured: Boolean =
    listOf(releaseKeystorePath, releaseKeystorePassword, releaseKeyAlias, releaseKeyPassword).all { !it.isNullOrBlank() }

android {
    namespace = "page.nostos.app"
    compileSdk {
        version =
            release(37) {
                minorApiLevel = 2
            }
    }

    defaultConfig {
        applicationId = "page.nostos.app"
        minSdk = 26
        targetSdk = 36
        versionCode = nostosVersionCode
        versionName = nostosVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseSigningConfigured) {
            create("release") {
                storeFile = file(releaseKeystorePath!!)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (releaseSigningConfigured) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    sourceSets {
        getByName("main") {
            // The production reader injects nostos-cfi.js into every chapter, so the
            // single copy of the script from reader/cfi is bundled in every build.
            assets.directories.add(rootProject.file("reader/cfi").path)
            // The bundled Newsreader faces are also served to the EPUB web views.
            assets.directories.add("src/main/res/font")
        }

        getByName("debug") {
            // The debug activity loads the CFI fixtures that the Playwright harness
            // also uses. They are not in release.
            assets.directories.add(rootProject.file("tools/cfi-harness/fixtures").path)
            // Spike #7: the PDF fixtures, web reference highlights and the
            // pdf.js harness assets the debug PDF activity serves to WebView.
            assets.directories.add(rootProject.file("tools/pdf-harness").path)
        }
    }

    buildFeatures {
        compose = true
    }

    bundle {
        language {
            // The in-app language switcher applies locales on device, so every
            // language resource must be present in the base APK.
            enableSplit = false
        }
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.jvmArgs("-Xmx1g")
            }
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = true
        warningsAsErrors = true
        // Version suggestions are not defects, and pinned versions are deliberate.
        // targetSdk 36 is deliberate: Google Play's requirement for new apps (docs/architecture.md).
        disable +=
            setOf(
                "AndroidGradlePluginVersion",
                "GradleDependency",
                "NewerVersionAvailable",
                "OldTargetApi",
                // Cleartext is permitted only because NostosApi checks every request and
                // redirect at runtime and refuses public hosts (see network_security_config).
                "InsecureBaseConfiguration",
            )
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.ktor.client.core)
    implementation(libs.androidx.room.runtime)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.okhttp)
    implementation(libs.readium.shared)
    implementation(libs.readium.streamer)
    implementation(libs.readium.navigator)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.datasource.okhttp)
    implementation(libs.androidx.media3.common)
    implementation(libs.zxing.core)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.tesseract4android)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.window)

    coreLibraryDesugaring(libs.desugar.jdk.libs)

    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.pdfiumandroid)

    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)

    testImplementation(libs.junit4)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.kotlinx.serialization.json)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.androidx.sqlite.framework)
}

ktlint {
    version.set(libs.versions.ktlint.get())
}

val verifyReleaseBaselineProfile =
    tasks.register("verifyReleaseBaselineProfile") {
        group = "verification"
        description = "Verifies that the release APK packages the compiled Baseline Profile."
        dependsOn("assembleRelease")
        val releaseDir = layout.buildDirectory.dir("outputs/apk/release")
        inputs.dir(releaseDir)
        doLast {
            val dir = releaseDir.get().asFile
            val apk =
                dir
                    .listFiles { file -> file.isFile && file.name.endsWith(".apk") }
                    ?.firstOrNull()
                    ?: throw GradleException("No release APK found in ${dir.absolutePath}")
            val entries =
                ZipFile(apk)
                    .use { zip ->
                        zip
                            .entries()
                            .asSequence()
                            .map { it.name }
                            .toSet()
                    }
            for (required in listOf("assets/dexopt/baseline.prof", "assets/dexopt/baseline.profm")) {
                if (required !in entries) {
                    throw GradleException("${apk.name} does not package $required")
                }
            }
            logger.lifecycle("Verified ${apk.name} packages assets/dexopt/baseline.prof and baseline.profm")
        }
    }
