plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.avichat.app"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.avichat.app"
        minSdk = 29
        targetSdk = 34
        versionCode = 7
        versionName = "4.1.0"
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    implementation("androidx.activity:activity-ktx:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.0")
    implementation("io.livekit:livekit-android:2.31.0")
}
