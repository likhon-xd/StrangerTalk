import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val googleServicesConfig = file("google-services.json")
val workerApiUrl = providers.gradleProperty("strangertalk.workerUrl")
    .orElse("https://strangertalk.likhonxdev.workers.dev")
    .get()
    .trimEnd('/')
val releaseStoreFile = providers.gradleProperty("strangertalk.releaseStoreFile").orNull
val releaseStorePassword = providers.gradleProperty("strangertalk.releaseStorePassword").orNull
val releaseKeyAlias = providers.gradleProperty("strangertalk.releaseKeyAlias").orNull
val releaseKeyPassword = providers.gradleProperty("strangertalk.releaseKeyPassword").orNull
val hasReleaseSigning = listOf(
    releaseStoreFile,
    releaseStorePassword,
    releaseKeyAlias,
    releaseKeyPassword,
).all { !it.isNullOrBlank() }
val isReleaseBuild = gradle.startParameter.taskNames.any { it.contains("Release", ignoreCase = true) }

if (isReleaseBuild && (!googleServicesConfig.isFile || workerApiUrl.isBlank())) {
    throw GradleException(
        "Release builds require app/google-services.json and -Pstrangertalk.workerUrl=https://<worker>.workers.dev",
    )
}

if (isReleaseBuild && !hasReleaseSigning) {
    throw GradleException(
        "Release builds require release signing properties in ~/.gradle/gradle.properties; see docs/setup.md.",
    )
}

android {
    namespace = "com.strangertalk.app"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        // Matches the Android app registered in Firebase console.
        applicationId = "com.StrangerTalk.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 3
        versionName = "0.1.2-preview.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField(
            "boolean",
            "FIREBASE_CONFIGURED",
            googleServicesConfig.isFile.toString(),
        )
        buildConfigField(
            "String",
            "WORKER_API_URL",
            "\"${workerApiUrl.replace("\"", "\\\"")}\"",
        )
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
                storeFile = file(requireNotNull(releaseStoreFile))
                storePassword = requireNotNull(releaseStorePassword)
                keyAlias = requireNotNull(releaseKeyAlias)
                keyPassword = requireNotNull(releaseKeyPassword)
            }
        }
    }

    buildTypes {
        release {
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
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
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// Keep project-specific identifiers local and out of version control.
if (googleServicesConfig.isFile) {
    apply(plugin = "com.google.gms.google-services")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.stream.webrtc.android)
    implementation(libs.okhttp)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.icons.extended)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}
