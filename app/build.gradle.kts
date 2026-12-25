import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Signature release : clé officielle Proappli (même clé que Talk, Writer, Tabler…),
// pour que les mises à jour s'installent quel que soit le PC qui compile.
// Les secrets restent hors dépôt, dans ~/.android/proappli-release.properties :
//   storeFile=/home/<utilisateur>/.android/proappli-release.keystore
//   storePassword=…   keyAlias=…   keyPassword=…
val releaseSigning: Properties? = run {
    val file = File(System.getProperty("user.home"), ".android/proappli-release.properties")
    if (!file.isFile) null else Properties().apply { file.inputStream().use { load(it) } }
}

android {
    namespace = "com.proappli.browser"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.proappli.browser"
        minSdk = 26
        targetSdk = 35
        // À augmenter à chaque APK publié (Android refuse une version plus ancienne).
        versionCode = 14
        versionName = "0.10.2"
    }

    signingConfigs {
        if (releaseSigning != null) {
            create("release") {
                storeFile = File(releaseSigning.getProperty("storeFile"))
                storePassword = releaseSigning.getProperty("storePassword")
                keyAlias = releaseSigning.getProperty("keyAlias")
                keyPassword = releaseSigning.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            if (releaseSigning != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.webkit)
    implementation(libs.bcprov.jdk18on)
    implementation(libs.zxing.android.embedded)
    implementation(libs.okhttp)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
    testImplementation(libs.org.json)
}
