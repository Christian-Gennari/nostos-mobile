import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ktlint)
}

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
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    sourceSets {
        getByName("debug") {
            // The debug activity loads the single copy of the CFI script and the
            // fixtures that the Playwright harness also uses. Neither is in release.
            assets.directories.add(rootProject.file("reader/cfi").path)
            assets.directories.add(rootProject.file("tools/cfi-harness/fixtures").path)
            // Spike #7: the PDF fixtures, web reference highlights and the
            // pdf.js harness assets the debug PDF activity serves to WebView.
            assets.directories.add(rootProject.file("tools/pdf-harness").path)
        }
    }

    buildFeatures {
        compose = true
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

    coreLibraryDesugaring(libs.desugar.jdk.libs)

    debugImplementation(libs.readium.shared)
    debugImplementation(libs.readium.streamer)
    debugImplementation(libs.readium.navigator)
    debugImplementation(libs.androidx.fragment.ktx)
    debugImplementation(libs.kotlinx.coroutines.android)
    debugImplementation(libs.pdfiumandroid)

    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
}

ktlint {
    version.set(libs.versions.ktlint.get())
}
