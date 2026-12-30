import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Optional local-only signing properties file (gitignored, or placed outside the repo via DOCTORTOP_SIGNING_FILE)
val signingProps = Properties().apply {
    val externalPath = System.getenv("DOCTORTOP_SIGNING_FILE")
        ?: (project.findProperty("DOCTORTOP_SIGNING_FILE") as String?)
    val candidates = listOfNotNull(
        externalPath?.let { file(it) },
        rootProject.file("signing.properties")
    )
    candidates.firstOrNull { it.exists() }?.let { f ->
        val text = f.readText(Charsets.UTF_8).removePrefix("\uFEFF")
        load(text.reader())
    }
}

fun resolveSetting(key: String): String? =
    (project.findProperty(key) as String?)?.takeIf { it.isNotBlank() }
        ?: System.getenv(key)?.takeIf { it.isNotBlank() }
        ?: signingProps.getProperty(key)?.takeIf { it.isNotBlank() }

val productionApiUrl = "https://doctortop.onrender.com"

val debugApiUrl = resolveSetting("DOCTORTOP_DEBUG_API_URL")
    ?: resolveSetting("DOCTORTOP_API_URL")
    ?: productionApiUrl

// Release builds NEVER default to localhost/10.0.2.2 — default to deployed HTTPS production backend
val releaseApiUrl = resolveSetting("DOCTORTOP_API_URL")
    ?: productionApiUrl

val keystorePath = resolveSetting("DOCTORTOP_KEYSTORE_PATH")
val keystorePassword = resolveSetting("DOCTORTOP_KEYSTORE_PASSWORD")
val keyAliasValue = resolveSetting("DOCTORTOP_KEY_ALIAS")
val keyPasswordValue = resolveSetting("DOCTORTOP_KEY_PASSWORD")
val hasReleaseSigning = !keystorePath.isNullOrBlank() &&
    !keystorePassword.isNullOrBlank() &&
    !keyAliasValue.isNullOrBlank() &&
    !keyPasswordValue.isNullOrBlank()

android {
    namespace = "com.doktortop.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.doktortop.app"
        minSdk = 24
        targetSdk = 34
        versionCode = 8
        versionName = "5.1.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(keystorePath!!)
                storePassword = keystorePassword
                keyAlias = keyAliasValue
                keyPassword = keyPasswordValue
                enableV1Signing = true
                enableV2Signing = true
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("String", "DEFAULT_API_URL", "\"$debugApiUrl\"")
        }
        release {
            require(releaseApiUrl.startsWith("https://")) {
                "Release build requires an HTTPS DOCTORTOP_API_URL (got: $releaseApiUrl)"
            }
            buildConfigField("String", "DEFAULT_API_URL", "\"$releaseApiUrl\"")
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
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

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.cardview:cardview:1.0.0")
    implementation("androidx.fragment:fragment-ktx:1.8.2")
    implementation("androidx.coordinatorlayout:coordinatorlayout:1.2.0")
    implementation("org.osmdroid:osmdroid-android:6.1.18")
    implementation("com.google.zxing:core:3.5.3")
    implementation("androidx.camera:camera-core:1.3.4")
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
    implementation("androidx.camera:camera-view:1.3.4")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
