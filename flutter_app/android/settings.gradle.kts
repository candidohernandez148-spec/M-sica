import androidx.media3.buildlogic.includeMedia3

pluginManagement {
    val flutterSdkPath = run {
        val p = java.util.Properties()
        file("local.properties").inputStream().use { p.load(it) }
        p.getProperty("flutter.sdk") ?: error("flutter.sdk no está configurado")
    }
    includeBuild("$flutterSdkPath/packages/flutter_tools/gradle")
    includeBuild("../media3/build-logic-settings")
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
plugins {
    id("gradlebuild.media3-settings-logic")
    id("dev.flutter.flutter-plugin-loader") version "1.0.0"
    id("com.android.application") version "9.1.1" apply false
    id("org.jetbrains.kotlin.android") version "2.4.10" apply false
}
include(":app")
includeMedia3(file("../media3"))
