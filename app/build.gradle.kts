import java.io.File
import java.net.HttpURLConnection
import java.net.URL

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.kapt")
}
val supabaseUrl = providers.gradleProperty("SUPABASE_URL").orElse(providers.environmentVariable("SUPABASE_URL")).orElse("").get()
val supabaseAnonKey = providers.gradleProperty("SUPABASE_ANON_KEY").orElse(providers.environmentVariable("SUPABASE_ANON_KEY")).orElse("").get()
fun String.asBuildConfigString() = "\"" + replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "com.phantom.ghost"
    compileSdk = 35
    ndkVersion = "25.2.9519653"
    defaultConfig {
        applicationId = "com.phantom.ghost"
        minSdk = 28
        targetSdk = 35
        versionCode = 4
        versionName = "0.4.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "SUPABASE_URL", supabaseUrl.asBuildConfigString())
        buildConfigField("String", "SUPABASE_ANON_KEY", supabaseAnonKey.asBuildConfigString())
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        externalNativeBuild { cmake { cppFlags += "-std=c++17" } }
    }
    buildTypes { release { isMinifyEnabled = false; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" } }
}
kapt { correctErrorTypes = true }

/**
 * Fetch OFL-licensed variable fonts from their official upstream repositories.
 * The resulting TTF files are placed in res/font and packaged into the APK.
 */
val downloadPhantomFonts by tasks.registering {
    val fontDir = layout.projectDirectory.dir("src/main/res/font").asFile
    val licenseDir = layout.projectDirectory.dir("src/main/assets/licenses").asFile
    outputs.files(
        file("$fontDir/inter_variable.ttf"),
        file("$fontDir/jetbrains_mono_variable.ttf"),
        file("$licenseDir/INTER-OFL.txt"),
        file("$licenseDir/JETBRAINS-MONO-OFL.txt")
    )
    doLast {
        fontDir.mkdirs()
        licenseDir.mkdirs()
        fun download(url: String, target: File, minBytes: Long, validateFont: Boolean = true) {
            if (target.exists() && target.length() >= minBytes) return
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 20_000
            connection.readTimeout = 60_000
            connection.setRequestProperty("User-Agent", "PHANTOM-GHOST-Android-Build")
            try {
                check(connection.responseCode == 200) { "Download failed for $url: HTTP ${connection.responseCode}" }
                val temp = File(target.parentFile, target.name + ".part")
                connection.inputStream.use { input -> temp.outputStream().use { input.copyTo(it) } }
                check(temp.length() >= minBytes) { "Downloaded file is unexpectedly small: ${target.name}" }
                if (validateFont) {
                    temp.inputStream().use { input ->
                        val header = ByteArray(4)
                        check(input.read(header) == 4 && (
                            header.contentEquals(byteArrayOf(0, 1, 0, 0)) ||
                            header.contentEquals("OTTO".toByteArray())
                        )) { "Invalid TTF/OTF file: ${target.name}" }
                    }
                }
                if (target.exists()) check(target.delete()) { "Could not replace existing file: ${target.name}" }
                check(temp.renameTo(target)) { "Could not install downloaded file: ${target.name}" }
            } finally { connection.disconnect() }
        }
        download(
            "https://raw.githubusercontent.com/google/fonts/4662aa00aa3cbe69de11428b65ead922c2ab9683/ofl/inter/Inter%5Bopsz%2Cwght%5D.ttf",
            file("$fontDir/inter_variable.ttf"), 100_000
        )
        download(
            "https://raw.githubusercontent.com/JetBrains/JetBrainsMono/19371302b95d218af43299bce79ddbddd0bc364d/fonts/variable/JetBrainsMono%5Bwght%5D.ttf",
            file("$fontDir/jetbrains_mono_variable.ttf"), 100_000
        )
        download(
            "https://raw.githubusercontent.com/google/fonts/4662aa00aa3cbe69de11428b65ead922c2ab9683/ofl/inter/OFL.txt",
            file("$licenseDir/INTER-OFL.txt"), 1_000, validateFont = false
        )
        download(
            "https://raw.githubusercontent.com/JetBrains/JetBrainsMono/19371302b95d218af43299bce79ddbddd0bc364d/OFL.txt",
            file("$licenseDir/JETBRAINS-MONO-OFL.txt"), 1_000, validateFont = false
        )
    }
}
tasks.named("preBuild").configure { dependsOn(downloadPhantomFonts) }

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.02.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.32.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.room:room-runtime:2.7.2")
    implementation("androidx.room:room-ktx:2.7.2")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    kapt("androidx.room:room-compiler:2.7.2")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
}
