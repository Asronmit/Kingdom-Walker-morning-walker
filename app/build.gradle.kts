import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.stepkingdom.rkvmqz"
    minSdk = 24
    targetSdk = 36
    versionCode = 1
    versionName = "1.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  // Resolve AdMob production IDs from environment variables (GitHub Actions / CI), Gradle properties (-P),
  // or .env / .env.example files.
  val dotEnvMap = mutableMapOf<String, String>().apply {
    listOf(rootProject.file(".env.example"), rootProject.file(".env")).forEach { f ->
      if (f.isFile) {
        f.readLines().forEach { rawLine ->
          val line = rawLine.trim()
          if (line.isNotEmpty() && !line.startsWith("#") && line.contains("=")) {
            val k = line.substringBefore("=").trim()
            val v = line.substringAfter("=").trim().removeSurrounding("\"")
            if (k.isNotEmpty() && v.isNotEmpty()) put(k, v)
          }
        }
      }
    }
  }
  fun resolveAdMobProp(key: String, fallback: String): String {
    val fromEnv = System.getenv(key)?.trim()?.takeIf { it.isNotBlank() }
    val fromGradle = (project.findProperty(key) as? String)?.trim()?.takeIf { it.isNotBlank() }
    val fromDotEnv = dotEnvMap[key]?.trim()?.takeIf { it.isNotBlank() }
    return fromEnv ?: fromGradle ?: fromDotEnv ?: fallback
  }

  val verifiedAppId = "ca-app-pub-5903493311782903~3703743499"
  val verifiedBannerId = "ca-app-pub-5903493311782903/3548433460"
  val verifiedRewardedId = "ca-app-pub-5903493311782903/9829489523"
  val verifiedInterstitialId = "ca-app-pub-5903493311782903/8716999669"

  // Never allow obsolete/incorrect IDs or Google test IDs in environment variables / Secrets to override verified IDs
  val obsoleteFragments = listOf("7976964760", "4861746640", "5538910203", "3940256099942544")

  val rawAppId = resolveAdMobProp("ADMOB_APP_ID", verifiedAppId)
  val envAdMobAppId = if (
    rawAppId.contains("~") &&
    rawAppId.startsWith("ca-app-pub-") &&
    obsoleteFragments.none { rawAppId.contains(it) }
  ) {
    rawAppId
  } else {
    verifiedAppId
  }

  fun resolveValidUnitId(key: String, defaultUnitId: String): String {
    val raw = resolveAdMobProp(key, defaultUnitId)
    if (
      !raw.startsWith("ca-app-pub-") ||
      !raw.contains("/") ||
      raw.contains("~") ||
      obsoleteFragments.any { raw.contains(it) }
    ) {
      return defaultUnitId
    }
    return raw
  }

  val envAdMobBannerId = resolveValidUnitId("ADMOB_BANNER_UNIT_ID", verifiedBannerId)
  val envAdMobRewardedId = resolveValidUnitId("ADMOB_REWARDED_UNIT_ID", verifiedRewardedId)
  val envAdMobInterstitialId = resolveValidUnitId("ADMOB_INTERSTITIAL_UNIT_ID", verifiedInterstitialId)

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Production build variant: serve verified live AdMob units
      manifestPlaceholders["ADMOB_APP_ID"] = envAdMobAppId
      buildConfigField("boolean", "ADMOB_USE_TEST_ADS", "false")
      buildConfigField("String", "ADMOB_APP_ID", "\"$envAdMobAppId\"")
      buildConfigField("String", "ADMOB_BANNER_UNIT_ID", "\"$envAdMobBannerId\"")
      buildConfigField("String", "ADMOB_REWARDED_UNIT_ID", "\"$envAdMobRewardedId\"")
      buildConfigField("String", "ADMOB_INTERSTITIAL_UNIT_ID", "\"$envAdMobInterstitialId\"")
      buildConfigField("String", "ADMOB_PROD_APP_ID", "\"$envAdMobAppId\"")
      buildConfigField("String", "ADMOB_PROD_BANNER_ID", "\"$envAdMobBannerId\"")
      buildConfigField("String", "ADMOB_PROD_REWARDED_ID", "\"$envAdMobRewardedId\"")
      buildConfigField("String", "ADMOB_PROD_INTERSTITIAL_ID", "\"$envAdMobInterstitialId\"")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Defaults to false so APKs built via assembleDebug (both in AI Studio and GitHub Actions)
      // request your verified production AdMob units. Pass -PADMOB_USE_TEST_ADS=true for sample test ads.
      val debugUseTestAds = resolveAdMobProp("ADMOB_USE_TEST_ADS", "false").equals("true", ignoreCase = true)
      manifestPlaceholders["ADMOB_APP_ID"] = envAdMobAppId
      buildConfigField("boolean", "ADMOB_USE_TEST_ADS", debugUseTestAds.toString())
      buildConfigField("String", "ADMOB_APP_ID", "\"$envAdMobAppId\"")
      buildConfigField("String", "ADMOB_BANNER_UNIT_ID", "\"$envAdMobBannerId\"")
      buildConfigField("String", "ADMOB_REWARDED_UNIT_ID", "\"$envAdMobRewardedId\"")
      buildConfigField("String", "ADMOB_INTERSTITIAL_UNIT_ID", "\"$envAdMobInterstitialId\"")
      buildConfigField("String", "ADMOB_PROD_APP_ID", "\"$envAdMobAppId\"")
      buildConfigField("String", "ADMOB_PROD_BANNER_ID", "\"$envAdMobBannerId\"")
      buildConfigField("String", "ADMOB_PROD_REWARDED_ID", "\"$envAdMobRewardedId\"")
      buildConfigField("String", "ADMOB_PROD_INTERSTITIAL_ID", "\"$envAdMobInterstitialId\"")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
  ignoreList.add("ADMOB_USE_TEST_ADS")
  ignoreList.add("ADMOB_APP_ID")
  ignoreList.add("ADMOB_BANNER_UNIT_ID")
  ignoreList.add("ADMOB_REWARDED_UNIT_ID")
  ignoreList.add("ADMOB_INTERSTITIAL_UNIT_ID")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  // implementation(libs.androidx.navigation.compose)
  // implementation(libs.androidx.room.ktx)
  // implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.auth)
  implementation(libs.firebase.functions)
  implementation(libs.firebase.appcheck.playintegrity)
  debugImplementation(libs.firebase.appcheck.debug)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  // implementation(libs.okhttp)
  implementation(libs.play.services.location)
  // implementation(libs.play.services.maps)
  implementation(libs.play.services.ads)
  implementation(libs.billing.ktx)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  // "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
