import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val signingKey = providers.environmentVariable("SIGNING_KEY")
val keyAliasValue = providers.environmentVariable("KEY_ALIAS")
val keyPasswordValue = providers.environmentVariable("KEY_PASSWORD")
val storePasswordValue = providers.environmentVariable("STORE_PASSWORD")
val releaseStore = layout.buildDirectory.file("keystore/opendictate-release.jks")
val appVersionName = providers.gradleProperty("appVersionName").orElse("0.17.0-rc.38")
val appVersionCode = providers.gradleProperty("appVersionCode").map(String::toInt).orElse(189)
val previewVersionSuffix = providers.gradleProperty("previewVersionSuffix").orElse("-preview")

if (signingKey.isPresent) {
    val output = releaseStore.get().asFile
    output.parentFile.mkdirs()
    output.writeBytes(Base64.getDecoder().decode(signingKey.get()))
}

android {
    namespace = "com.opendictate.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.opendictate.app"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode.get()
        versionName = appVersionName.get()

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.useSupportLibrary = true
        // Match locales_config.xml; omit unused dependency translations from the APK.
        resourceConfigurations += listOf("en", "ru")
    }

    signingConfigs {
        if (signingKey.isPresent) {
            create("release") {
                storeFile = releaseStore.get().asFile
                storePassword = storePasswordValue.orNull
                keyAlias = keyAliasValue.orNull
                keyPassword = keyPasswordValue.orNull
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (signingKey.isPresent) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        create("preview") {
            initWith(getByName("release"))
            applicationIdSuffix = ".preview"
            versionNameSuffix = previewVersionSuffix.get()
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // SwiftPM requires resources inside its target; Android bundles the same source file.
    sourceSets["main"].resources.srcDir("../../macos/Sources/OpenDictateCore/Resources")

    packaging.resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    testOptions.unitTests.isIncludeAndroidResources = true
}

configurations.configureEach {
    // Koog brings slf4j-simple, which would print its log lines, with tool arguments and answers,
    // to logcat. Without it SLF4J discards them.
    exclude(group = "org.slf4j", module = "slf4j-simple")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.08.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.19.0")
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("io.arrow-kt:arrow-core:2.2.3")
    implementation("com.squareup.okhttp3:okhttp:5.5.0")
    // Koog runs spoken commands as an agent: tool calls, their results and the next model turn.
    implementation("ai.koog:agents-core:1.3.0")
    // The Anthropic client of the same Koog release, for the user's own Anthropic-compatible server.
    implementation("ai.koog:prompt-executor-anthropic-client:1.3.0")
    implementation("io.modelcontextprotocol:kotlin-sdk-client:0.16.0")
    // Koog and the MCP SDK share Ktor; one version keeps their modules binary compatible.
    implementation(platform("io.ktor:ktor-bom:3.5.2"))
    implementation("io.ktor:ktor-client-okhttp")
    implementation("net.openid:appauth:0.11.1")
    implementation("com.google.android.gms:play-services-auth:22.0.0")
    implementation("com.google.mlkit:genai-speech-recognition:1.0.0-alpha2")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    // Scenario tests run the real services on the JVM against a local stand-in for OpenAI.
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("com.squareup.okhttp3:mockwebserver3:5.5.0")
    // Taps and reads the settings' Compose content on the JVM.
    testImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
}
