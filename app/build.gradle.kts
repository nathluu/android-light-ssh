import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.ksp)
  alias(libs.plugins.androidx.room)
}

// Release signing (DESIGN.md §8.4): read from the gitignored keystore.properties in the repo
// root, falling back to LIGHTSSH_* environment variables (CI). Never commit either.
val keystoreProperties = Properties().apply {
  providers.fileContents(rootProject.layout.projectDirectory.file("keystore.properties"))
    .asText.orNull?.let { load(it.reader()) }
}

fun releaseSigningValue(property: String, envVar: String): String? =
  keystoreProperties.getProperty(property)?.takeIf { it.isNotBlank() }
    ?: providers.environmentVariable(envVar).orNull?.takeIf { it.isNotBlank() }

val releaseStoreFile = releaseSigningValue("storeFile", "LIGHTSSH_KEYSTORE")?.let { rootProject.file(it) }
val releaseStorePassword = releaseSigningValue("storePassword", "LIGHTSSH_KEYSTORE_PASSWORD")
val releaseKeyAlias = releaseSigningValue("keyAlias", "LIGHTSSH_KEY_ALIAS")
val releaseKeyPassword = releaseSigningValue("keyPassword", "LIGHTSSH_KEY_PASSWORD")

android {
  namespace = "qbase.io.lightssh"
  compileSdk = 37
  defaultConfig {
    applicationId = "qbase.io.lightssh"
    minSdk = 36
    targetSdk = 37
    versionCode = 1
    versionName = "1.0"
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  signingConfigs {
    create("release") {
      storeFile = releaseStoreFile
      storePassword = releaseStorePassword
      keyAlias = releaseKeyAlias
      keyPassword = releaseKeyPassword
      // minSdk 36 never reads v1 (JAR) signatures. With v3 on, the signer also omits the v2
      // block (minSdk >= 28), so APKs carry v3 only; v3 allows key rotation later.
      enableV1Signing = false
      enableV3Signing = true
    }
  }

  buildTypes {
    release {
      signingConfig = signingConfigs.getByName("release")
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
  }
  buildFeatures {
    compose = true
    aidl = false
    buildConfig = true
    shaders = false
  }

  // The vendored emulator calls android.util/graphics statics; JVM tests get default values.
  testOptions { unitTests.isReturnDefaultValues = true }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
}

// E2E SSH tests run only with LIGHTSSH_E2E=1; make that an input so cached results can't hide a skip.
tasks.withType<Test>().configureEach {
  inputs.property("lightsshE2e", providers.environmentVariable("LIGHTSSH_E2E").orElse("0"))
}

// A release APK/AAB must be signed: fail packaging when the signing values are missing.
// Only packaging depends on this, so debug builds, tests and minifyReleaseWithR8 (the R8 check)
// still work without a keystore.
val checkReleaseSigning by tasks.registering {
  val problems = buildList {
    if (releaseStoreFile == null) add("storeFile / LIGHTSSH_KEYSTORE is not set")
    else if (!releaseStoreFile.isFile) add("keystore file not found: $releaseStoreFile")
    if (releaseStorePassword == null) add("storePassword / LIGHTSSH_KEYSTORE_PASSWORD is not set")
    if (releaseKeyAlias == null) add("keyAlias / LIGHTSSH_KEY_ALIAS is not set")
    if (releaseKeyPassword == null) add("keyPassword / LIGHTSSH_KEY_PASSWORD is not set")
  }
  doLast {
    if (problems.isNotEmpty()) {
      throw GradleException(
        "Release signing is not configured (see README, \"Release signing\"):\n" +
          problems.joinToString("\n") { "  - $it" },
      )
    }
  }
}

tasks.matching { it.name == "packageRelease" || it.name == "signReleaseBundle" }.configureEach {
  dependsOn(checkReleaseSigning)
}

room {
  schemaDirectory("$projectDir/schemas")
}

kotlin {
  jvmToolchain(21)
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Compose
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  // Tooling
  debugImplementation(libs.androidx.compose.ui.tooling)
  // Instrumented tests
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Local tests: jUnit, coroutines, Android runner
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  androidTestImplementation(libs.kotlinx.coroutines.test)

  // Instrumented tests: jUnit rules and runners
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)

  // Persistence
  implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.room.ktx)
  ksp(libs.androidx.room.compiler)
  implementation(libs.androidx.datastore.preferences)
  androidTestImplementation(libs.androidx.room.testing)

  // Terminal engine (vendored Termux, DESIGN.md §6)
  implementation(project(":terminal"))

  // SSH
  implementation(libs.ssh.jsch)
  // JSch uses its Bouncy Castle classes for Ed25519/X25519 on Android (DESIGN.md §7.1)
  implementation(libs.bouncycastle.bcprov)

  // Navigation
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.lifecycle.viewmodel.navigation3)
}
