plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
import java.util.Properties

// Release signing is read from keystore.properties (git-ignored) or the matching
// environment variables, so no secret is committed. Without them, release stays unsigned
// and must be signed out of band (as the CI/F-Droid buildserver does with its own key).
val keystoreProps = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun secret(key: String, env: String): String? =
    keystoreProps.getProperty(key) ?: System.getenv(env)

android {
    namespace = "dev.persistentrings"
    compileSdkVersion("android-37.0")
    defaultConfig {
        applicationId = "dev.ringreminder"
        minSdk = 36
        targetSdk = 36
        versionCode = 11
        versionName = "0.9.1"
    }

    signingConfigs {
        create("release") {
            val storePath = secret("storeFile", "RING_STORE_FILE")
            if (storePath != null) {
                storeFile = file(storePath)
                storePassword = secret("storePassword", "RING_STORE_PASSWORD")
                keyAlias = secret("keyAlias", "RING_KEY_ALIAS")
                keyPassword = secret("keyPassword", "RING_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // R8 is left off for the first releases: the app reflects into hidden system
            // interfaces (INotificationManager, the light-service Stubs) and a mis-shrink would
            // break the bridge silently. proguard-rules.pro already carries the keep rules, so
            // this can be flipped on once a shrunk build is verified on the device.
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release").takeIf { it.storeFile != null }
        }
    }

    buildFeatures { compose = true }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.systemProperty("roborazzi.test.record", "true")
                it.systemProperty("roborazzi.output.dir", rootProject.file("screenshots").absolutePath)
                it.maxHeapSize = "2g"
                // Store screenshots (shots/StoreShotTest) need a fresh JVM per class: Compose binds its UI
                // dispatcher to the first test's main looper. They run only on request:
                //   ./gradlew testDebugUnitTest --tests "dev.persistentrings.shots.Store*" -PstoreShots -Proborazzi.record=true
                if (project.hasProperty("storeShots")) it.forkEvery = 1 else it.exclude("**/shots/Store*")
            }
        }
    }
    dependenciesInfo { includeInApk = false; includeInBundle = false }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.05.00"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:6.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.81.0")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}
