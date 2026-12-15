plugins {
    alias(libs.plugins.essenalytics.android.application)
    alias(libs.plugins.essenalytics.android.hilt)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.androidx.baselineprofile)
}

// La app puede compilarse y usarse para inbox sin configuración Firebase.
// Cuando el proyecto incluya google-services.json, activa la inicialización
// estándar para FCM; no se guarda una configuración de cuenta en el código.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

android {
    namespace = "com.esseanalytics.android.app"

    defaultConfig {
        applicationId = "com.esseanalytics.android"
        versionCode = 1
        versionName = "0.1.0-alpha"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    buildTypes {
        release {
            // La versión distribuible usa las optimizaciones reales de producción.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
}

dependencies {
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
    implementation(project(":core:model"))
    implementation(project(":core:common"))
    implementation(project(":core:database"))
    implementation(project(":core:network"))
    implementation(libs.retrofit.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(project(":core:datastore"))
    implementation(project(":core:designsystem"))

    implementation(project(":feature:auth"))
    implementation(project(":feature:library"))
    implementation(project(":feature:ingest"))
    implementation(project(":feature:upload"))
    implementation(project(":feature:calendar"))
    implementation(project(":feature:sync"))
    implementation(project(":feature:stats"))
    implementation(project(":feature:users"))
    implementation(project(":feature:gems"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:remotelibrary"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.hilt.navigation.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // ImageLoaderFactory custom para Coil (ver EsseAnalyticsApp.kt) -- el
    // consumo real (AsyncImage) sigue viviendo en feature:library, que ya
    // declara esta misma dependencia.
    implementation(libs.coil.compose)

    // Solo para el wiring de Configuration.Provider en EsseAnalyticsApp (deja
    // que Hilt sepa crear los @HiltWorker de feature:upload) -- la lógica de
    // los workers en sí vive en feature:upload, que ya los declara.
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    // Instala el Baseline Profile incluido también en APKs distribuidos fuera
    // de Play Store, como las pruebas físicas que hacemos por ADB.
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":baselineprofile"))

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
