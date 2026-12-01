plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// Firebase se activa solo si existe app/google-services.json; sin él la app compila y funciona en modo local.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

val backendUrl: String = (project.findProperty("BACKEND_URL") as String?)?.takeIf { it.isNotBlank() }
    ?: System.getenv("BACKEND_URL").orEmpty()
// AdMob: sin variables se usan los IDs de PRUEBA oficiales de Google (nunca muestran anuncios reales).
// Para producción define ADMOB_APP_ID y ADMOB_REWARDED_ID (gradle.properties, variable de entorno o Variables de GitHub Actions).
fun adConfig(name: String, testValue: String): String =
    (project.findProperty(name) as String?)?.takeIf { it.isNotBlank() }
        ?: System.getenv(name)?.takeIf { it.isNotBlank() }
        ?: testValue
val admobAppId = adConfig("ADMOB_APP_ID", "ca-app-pub-3940256099942544~3347511713")
val admobRewardedId = adConfig("ADMOB_REWARDED_ID", "ca-app-pub-3940256099942544/5224354917")

android {
    namespace = "com.marrdev.gymcoachai"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.marrdev.gymcoachai"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "2.3.0"
        buildConfigField("String", "BACKEND_URL", "\"${backendUrl.trim().trimEnd('/')}\"")
        buildConfigField("String", "ADMOB_REWARDED_ID", "\"$admobRewardedId\"")
        manifestPlaceholders["admobAppId"] = admobAppId
    }
    signingConfigs {
        // Firma de depuración fija: el SHA-1 que registras en Firebase no cambia entre builds.
        getByName("debug") {
            val ks = rootProject.file("debug.keystore")
            if (ks.exists()) {
                storeFile = ks
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.01.00"))
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.navigation:navigation-compose:2.9.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")

    implementation("androidx.room:room-runtime:2.8.4")
    implementation("androidx.room:room-ktx:2.8.4")
    implementation("androidx.sqlite:sqlite:2.5.0")
    ksp("androidx.room:room-compiler:2.8.4")

    implementation("androidx.datastore:datastore-preferences:1.2.0")
    implementation("androidx.work:work-runtime-ktx:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:5.3.2")
    implementation("com.google.android.gms:play-services-wearable:20.0.1")

    // Cuenta opcional: Firebase Auth + inicio de sesión con Google (Credential Manager)
    implementation(platform("com.google.firebase:firebase-bom:33.16.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("androidx.credentials:credentials:1.5.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")

    // Anuncios recompensados (+mensajes del coach)
    implementation("com.google.android.gms:play-services-ads:25.1.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
