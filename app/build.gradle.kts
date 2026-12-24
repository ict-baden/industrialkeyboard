import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("io.github.takahirom.roborazzi")
}

android {
    namespace = "de.ictbaden.industrialkeyboard"
    compileSdk = 37

    defaultConfig {
        applicationId = "de.ictbaden.industrialkeyboard"
        minSdk = 26
        targetSdk = 36
        // The CI passes -PversionCode (run number plus an offset, see build.yml) and -PversionName (e.g. 1.0.0-ci.112).
        versionCode = (findProperty("versionCode") as String?)?.toInt() ?: 1
        versionName = findProperty("versionName") as String? ?: "2.4.0"
        buildConfigField("String", "COMMIT", "\"${System.getenv("GITHUB_SHA")?.take(7) ?: "local"}\"")
    }

    // Release key from the CI secrets; without it the release APK stays unsigned.
    val keystore = System.getenv("ANDROID_KEYSTORE_FILE")
    signingConfigs {
        if (keystore != null) {
            create("release") {
                storeFile = file(keystore)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            // R8 shrinks, optimises and obfuscates the release build; the Play Console measures this
            // under Android vitals → code optimisation and warns below 25 %. Keep rules: proguard-rules.pro.
            // The mapping file (app/build/outputs/mapping/release/mapping.txt) is published with every
            // release and is also inside the App Bundle, so the Play Console deobfuscates stack traces itself.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (keystore != null) signingConfig = signingConfigs.getByName("release")
            // Rugged Android devices are ARM; x86_64 is for Chromebooks (2.2.4 without it lost 67 of
            // 77 in Play). 32-bit x86 is left out: the OCR library of ML Kit is about 11 MB per ABI
            // in the universal APK, Play delivers only the device's ABI from the bundle.
            // Debug builds keep all four for the emulator.
            ndk {
                abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
    }

    // The language can be switched in the app and by the MDM: an app bundle from
    // Play must therefore contain every language, not only the one of the device.
    bundle {
        language {
            enableSplit = false
        }
    }

    lint {
        // Covered by the bundle setting above; Play Core on-demand languages are not needed.
        disable += "AppBundleLocaleChanges"
        // "1-2-3" and "7-8-9" are rows of keys, not ranges: an en dash would be wrong.
        disable += "TypographyDashes"
        // Release has no 32-bit x86 on purpose (see buildTypes.release.ndk).
        disable += "ChromeOsAbiSupport"
        // Kept visible, but no warning: targetSdk 37 waits until it can be tested on an Android 17
        // device (Play requires it from August 2027); library updates come through Dependabot.
        informational += listOf("OldTargetApi", "GradleDependency")
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                // Tests that open the whole settings screen need more than the default of 512 MB.
                it.maxHeapSize = "1g"
                // Screenshot tests (docs images) only run on request: ./gradlew recordRoborazziDebug -Pscreenshots
                if (!project.hasProperty("screenshots")) it.exclude("**/screenshots/**")
            }
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("androidx.activity:activity-ktx:1.13.1")
    implementation("com.google.android.material:material:1.14.0")
    // ExploreByTouchHelper: screen-reader nodes for the canvas-drawn keys. Already transitive (and in
    // THIRD-PARTY-NOTICES.txt); listed to pin the API in use.
    implementation("androidx.customview:customview:1.2.0")
    // Inline autofill suggestions (Android 11+): the styles of the chips the autofill service draws.
    implementation("androidx.autofill:autofill:1.3.0")
    // Camera scan on devices without a scan engine (issue #17): CameraX for the picture,
    // zxing-cpp (the same engine as Lupe) for decoding. Both Apache-2.0.
    implementation("androidx.camera:camera-camera2:1.5.2")
    implementation("androidx.camera:camera-lifecycle:1.5.2")
    implementation("androidx.camera:camera-view:1.5.2") {
        // Only PreviewView is used; video recording (with media3) is not needed.
        exclude(group = "androidx.camera", module = "camera-video")
        exclude(group = "androidx.media3")
    }
    implementation("io.github.zxing-cpp:android:3.2.2") {
        // It asks for CameraX 1.6, which has a new camera stack (CameraPipe) and brings Dagger along. The
        // wrapper only calls methods of ImageProxy that 1.5 has as well, so CameraX stays where it is until
        // a newer version was tried with real cameras.
        exclude(group = "androidx.camera")
    }
    // Emoji panel like Gboard (issue #21). Without emoji2-bundled: its own emoji font (~10 MB) is not
    // needed, Android's font draws the emoji.
    implementation("androidx.emoji2:emoji2-emojipicker:1.7.0") {
        exclude(group = "androidx.emoji2", module = "emoji2-bundled")
    }
    // QR code of the configuration (export as barcode). MIT, one class, no dependencies.
    implementation("io.nayuki:qrcodegen:1.8.0")
    // Text recognition (OCR, issues #19): Google ML Kit with the Latin model inside the APK, offline.
    // Not open source (ML Kit terms); a deliberate decision. Its usage statistics cannot leave the
    // device: the manifest removes the upload backend of Google's datatransport (NetworkManifestTest).
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // Free offline dictation (issue #24) on devices without a speech recognizer (AOSP): Vosk (Kaldi)
    // with JNA, Apache-2.0. Native libraries for every ABI; the language models are not in the APK
    // but downloaded on request (VoiceModels). At least 0.3.75 (JNA 5.18.1): older builds have 4 KB
    // aligned 64-bit libraries, which Google Play rejects for 16 KB page sizes (targetSdk 35+).
    implementation("com.alphacephei:vosk-android:0.3.75")

    constraints {
        // Comes with the emoji panel, which asks for 32.0.1.
        implementation("com.google.guava:guava:33.8.0-android")
    }

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20261213")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.82.0")
    testImplementation("androidx.test:core-ktx:1.7.0")
    testImplementation("androidx.test.ext:junit-ktx:1.3.0")
}

// Licence texts for the Info section: the repo-root files, added to the APK assets.
// AGP 9 only accepts generated asset folders through the variant API.
abstract class CopyNotices : DefaultTask() {
    @get:InputFiles
    abstract val notices: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        val dir = outputDir.get().asFile
        dir.deleteRecursively()
        notices.forEach { it.copyTo(File(dir, it.name)) }
    }
}

val copyNotices = tasks.register<CopyNotices>("copyNotices") {
    notices.from(rootProject.file("LICENSE"), rootProject.file("THIRD-PARTY-NOTICES.txt"))
}

androidComponents {
    onVariants { variant -> variant.sources.assets?.addGeneratedSourceDirectory(copyNotices, CopyNotices::outputDir) }
}
