import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

// Room 2.8.5's schema-bundle serializers (room-migration) are compiled against
// kotlinx-serialization 1.8.x and rely on the GeneratedSerializer.typeParametersSerializers
// DEFAULT that 1.8 added; the Compose/Kotlin toolchain pins serialization-core
// {strictly 1.7.3}, where that method is abstract — MigrationTestHelper then dies
// with AbstractMethodError. Force the runtime jars to 1.8.1: same API surface
// plus new defaults, so nothing compiled against 1.7.3 breaks.
configurations.all {
    resolutionStrategy {
        force(
            "org.jetbrains.kotlinx:kotlinx-serialization-core:1.8.1",
            "org.jetbrains.kotlinx:kotlinx-serialization-core-jvm:1.8.1",
            "org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1",
            "org.jetbrains.kotlinx:kotlinx-serialization-json-jvm:1.8.1",
            "org.jetbrains.kotlinx:kotlinx-serialization-bom:1.8.1",
        )
    }
}

// Release signing lives in local.properties (git-ignored). If the four
// release.* entries are absent, the release build stays unsigned — so other
// clones still build, they just can't sign.
val releaseProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val releaseSigningReady = listOf(
    "release.storeFile", "release.storePassword", "release.keyAlias", "release.keyPassword"
).all { releaseProps.getProperty(it) != null }

android {
    namespace = "com.material.reminder"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "com.material.reminder"
        minSdk = 26
        targetSdk = 36
        versionCode = 26
        versionName = "0.9.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseSigningReady) {
            create("release") {
                storeFile = file(releaseProps.getProperty("release.storeFile"))
                storePassword = releaseProps.getProperty("release.storePassword")
                keyAlias = releaseProps.getProperty("release.keyAlias")
                keyPassword = releaseProps.getProperty("release.keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Referencing an empty signing config fails validateSigningRelease,
            // so only attach it when the credentials are actually present.
            if (releaseSigningReady) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        compose = true
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.work.runtime.ktx)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // On-device tests run inside the real app process (repository + Room singleton).
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation(libs.androidx.room.testing)
}
