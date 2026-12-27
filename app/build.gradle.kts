import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.util.Properties
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFile
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.api.tasks.testing.logging.TestLogEvent
import org.gradle.process.CommandLineArgumentProvider

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

// Resolve Robolectric's android-all-instrumented SDK jar via Gradle's configured repositories
// (instead of Robolectric's runtime MavenArtifactFetcher hitting repo1.maven.org directly).
val robolectricSdkCoordinates = listOf(
  "org.robolectric:android-all-instrumented:14-robolectric-10818077-i7",
)

val robolectricSdk = configurations.create("robolectricSdk") {
  isCanBeConsumed = false
  isCanBeResolved = true
  isTransitive = false
}

val generateRobolectricDeps = tasks.register<GenerateRobolectricDepsTask>("generateRobolectricDeps") {
  sdkJars.from(robolectricSdk)
  coordinates.set(robolectricSdkCoordinates)
  outputFile.set(layout.buildDirectory.file("robolectric/robolectric-deps.properties"))
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }


  defaultConfig {
    applicationId = "com.aistudio.maruforever.kxrvqp"
    minSdk = 24
    targetSdk = 36
    versionCode = 1
    versionName = "1.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  flavorDimensions += "edition"
  productFlavors {
    // The installed personal app. It inherits defaultConfig.applicationId unchanged: never add an
    // applicationId or applicationIdSuffix here, or existing installs stop receiving updates.
    create("companion") {
      dimension = "edition"
      isDefault = true
    }
    // Separate app that installs side by side with its own private data. Not for distribution yet.
    create("journey") {
      dimension = "edition"
      applicationId = "com.ashopedies.marujourney"
    }
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val envKeystorePath = System.getenv("KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
      val debugSigningFile = file("${projectDir}/debug-signing.keystore")
      val uploadKeystore = file("${rootDir}/my-upload-key.jks")
      val rootDebugKeystore = file("${rootDir}/debug.keystore")
      val resolvedStoreFile = when {
        envKeystorePath != null -> file(envKeystorePath)
        debugSigningFile.exists() -> debugSigningFile
        uploadKeystore.exists() -> uploadKeystore
        else -> rootDebugKeystore
      }
      val usesDebugKeystore = resolvedStoreFile.name.endsWith(".keystore")
      storeFile = resolvedStoreFile
      storePassword = System.getenv("STORE_PASSWORD")?.takeIf { it.isNotBlank() }
        ?: if (usesDebugKeystore) "android" else null
      keyAlias = System.getenv("KEY_ALIAS")?.takeIf { it.isNotBlank() }
        ?: if (usesDebugKeystore) "androiddebugkey" else "upload"
      keyPassword = System.getenv("KEY_PASSWORD")?.takeIf { it.isNotBlank() }
        ?: if (usesDebugKeystore) "android" else null
      enableV1Signing = true
      enableV2Signing = true
      enableV3Signing = true
    }
    create("debugConfig") {
      val envKeystorePath = System.getenv("KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
      val debugSigningFile = file("${projectDir}/debug-signing.keystore")
      storeFile = when {
        envKeystorePath != null -> file(envKeystorePath)
        debugSigningFile.exists() -> debugSigningFile
        else -> file("${rootDir}/debug.keystore")
      }
      storePassword = System.getenv("STORE_PASSWORD")?.takeIf { it.isNotBlank() } ?: "android"
      keyAlias = System.getenv("KEY_ALIAS")?.takeIf { it.isNotBlank() } ?: "androiddebugkey"
      keyPassword = System.getenv("KEY_PASSWORD")?.takeIf { it.isNotBlank() } ?: "android"
      enableV1Signing = true
      enableV2Signing = true
      enableV3Signing = true
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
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
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      all {
        it.maxHeapSize = "2g"
        // Scale forks to half available CPUs (capped at 2) so 2g test JVMs + Gradle daemon stay safely within CI RAM.
        it.maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 2)
        it.systemProperty(
          "captureRenders",
          providers.gradleProperty("captureRenders").getOrElse("false")
        )
        it.jvmArgumentProviders.add(
          RobolectricDepsArgumentProvider(
            generateRobolectricDeps.flatMap { task -> task.outputFile }
          )
        )
        it.testLogging {
          events(
            TestLogEvent.STARTED,
            TestLogEvent.FAILED,
            TestLogEvent.SKIPPED
          )
          exceptionFormat = TestExceptionFormat.SHORT
          showExceptions = true
          showCauses = true
          showStackTraces = true
          showStandardStreams = false
        }
      }
    }
  }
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
  ignoreList.addAll(listOf("BLIZZARD_CLIENT_ID", "BLIZZARD_CLIENT_SECRET", "FIREBASE_APPCHECK_DEBUG_TOKEN"))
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
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  // implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.auth)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  implementation(libs.retrofit)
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
  "ksp"(libs.androidx.room.compiler)
  "ksp"(libs.moshi.kotlin.codegen)
  robolectricSdkCoordinates.forEach { coord ->
    "robolectricSdk"(coord)
  }
}

abstract class GenerateRobolectricDepsTask : DefaultTask() {
  @get:InputFiles
  @get:PathSensitive(PathSensitivity.ABSOLUTE)
  abstract val sdkJars: ConfigurableFileCollection

  @get:Input
  abstract val coordinates: ListProperty<String>

  @get:OutputFile
  abstract val outputFile: RegularFileProperty

  @TaskAction
  fun generate() {
    val props = Properties()
    val files = sdkJars.files.toList()
    for (coord in coordinates.get()) {
      val parts = coord.split(":")
      require(parts.size >= 3) { "Invalid Maven coordinate: $coord" }
      val expectedFileName = "${parts[1]}-${parts[2]}.jar"
      val match = files.firstOrNull { it.name == expectedFileName }
        ?: error("Robolectric SDK jar $expectedFileName not found in $files")
      props.setProperty("${parts[0]}:${parts[1]}:${parts[2]}", match.absolutePath)
    }
    val out = outputFile.get().asFile
    out.parentFile.mkdirs()
    out.bufferedWriter().use { writer ->
      props.store(writer, "Generated by Gradle for offline Robolectric SDK resolution")
    }
  }
}

class RobolectricDepsArgumentProvider(
  @get:InputFile
  @get:PathSensitive(PathSensitivity.ABSOLUTE)
  val depsFile: Provider<RegularFile>,
) : CommandLineArgumentProvider {
  override fun asArguments(): Iterable<String> =
    listOf("-Drobolectric-deps.properties=${depsFile.get().asFile.absolutePath}")
}
