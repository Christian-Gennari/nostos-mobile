# R8 rules for Nostos release builds.
#
# The release build is minified and resource-shrunk. These rules keep the
# entry points, JNI and reflection surfaces that R8 cannot see from bytecode.

-keepattributes *Annotation*, InnerClasses, EnclosingMethod, Signature, Exceptions, SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile

# --- App entry points, services, receivers and widgets --------------------
-keep class page.nostos.app.NostosApplication { *; }
-keep class page.nostos.app.MainActivity { *; }
-keep class page.nostos.app.ui.capture.ShareReceiveActivity { *; }
-keep class page.nostos.app.ui.reader.epub.EpubReaderActivity { *; }
-keep class page.nostos.app.ui.reader.pdf.PdfReaderActivity { *; }
-keep class page.nostos.app.player.NostosAudioService { *; }
-keep class page.nostos.app.widget.** { *; }
-keep class page.nostos.app.AppShortcuts { *; }

# WebView JavaScript bridges.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class page.nostos.app.ui.reader.pdf.PdfReaderBridge { *; }
-keep class page.nostos.app.ui.reader.epub.EpubCfiBridge { *; }

# --- Room and SQLite ------------------------------------------------------
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class page.nostos.shared.store.** { *; }
-keep class page.nostos.shared.store.**_Impl { *; }
-keep class page.nostos.shared.store.**_Impl$* { *; }
-keep class page.nostos.shared.store.*Dao_Impl { *; }
-keep class page.nostos.shared.store.*Dao_Impl$* { *; }
-keep class page.nostos.shared.store.NostosDatabaseConstructor { *; }
-keep class page.nostos.shared.store.CaptureDatabaseConstructor { *; }
-keep class androidx.room.** { *; }
-keep class androidx.sqlite.** { *; }
-dontwarn androidx.room.**
-dontwarn androidx.sqlite.**

# --- kotlinx.serialization ------------------------------------------------
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class page.nostos.**$$serializer { *; }
-keepclassmembers class page.nostos.** {
    *** Companion;
}
-keepclasseswithmembers class page.nostos.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep @kotlinx.serialization.Serializable class page.nostos.** { *; }
-keepclassmembers class page.nostos.** {
    @kotlinx.serialization.SerialName <fields>;
}
-dontwarn kotlinx.serialization.**

# --- Ktor and OkHttp ------------------------------------------------------
-keep class io.ktor.** { *; }
-keep class okhttp3.** { *; }
-keep class okio.** { *; }
-dontwarn io.ktor.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# --- Coil image loading ---------------------------------------------------
-keep class coil3.** { *; }
-dontwarn coil3.**

# --- Media3 ExoPlayer, session and Android Auto ---------------------------
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# --- Readium EPUB toolkit -------------------------------------------------
-keep class org.readium.r2.** { *; }
-keepclassmembers class org.readium.r2.** { *; }
-dontwarn org.readium.r2.**

# --- Tesseract OCR JNI ----------------------------------------------------
-keep class com.googlecode.tesseract.** { *; }
-keep class com.googlecode.leptonica.** { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# --- ZXing barcode scanning -----------------------------------------------
-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**

# --- CameraX --------------------------------------------------------------
-keep class androidx.camera.** { *; }
-dontwarn androidx.camera.**

# Optional libraries referenced only on other platforms or build variants.
-dontwarn javax.annotation.**
-dontwarn org.jetbrains.annotations.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn org.slf4j.**
