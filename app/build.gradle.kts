import java.io.File
import java.security.MessageDigest
import java.util.Properties
import javax.inject.Inject

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

/**
 * Copies APK/AAB outputs into a dist/ folder, adds versioned names,
 * SHA-256 checksums and a small build-info manifest.
 */
abstract class StageDistTask : DefaultTask() {
  init {
    // dist/ is a generated output that users (or CI) may delete between runs;
    // always re-stage when the finalized assemble/bundle task runs.
    outputs.upToDateWhen { false }
  }

  @get:InputFiles
  @get:PathSensitive(PathSensitivity.RELATIVE)
  abstract val artifactSources: ConfigurableFileCollection

  @get:OutputDirectory
  abstract val outputDir: DirectoryProperty

  @get:Input
  abstract val variantLabel: Property<String>

  @get:Input
  abstract val artifactExtension: Property<String>

  @get:Input
  abstract val versionName: Property<String>

  @get:Input
  abstract val versionCode: Property<Int>

  @get:Input
  abstract val minSdk: Property<Int>

  @get:Inject
  abstract val fs: FileSystemOperations

  @TaskAction
  fun stage() {
    val out = outputDir.get().asFile
    out.mkdirs()

    val prefix = "Cardamom-v${versionName.get()}-"

    // Drop artifacts from other versions so dist only reflects the current build.
    out.listFiles { file ->
      file.isFile && (file.extension == "apk" || file.extension == "aab") &&
        !file.name.startsWith(prefix)
    }?.forEach { it.delete() }

    val extension = artifactExtension.get()
    val artifacts = artifactSources.asFileTree.files
      .filter { it.isFile && it.extension == extension }
      .sortedBy { it.name }

    if (artifacts.isEmpty()) {
      logger.warn("No .$extension artifacts found for ${variantLabel.get()}; nothing staged in $out")
      return
    }

    artifacts.forEach { source ->
      val stagedName = "$prefix${source.name.removePrefix("app-")}"
      fs.copy {
        from(source)
        into(out)
        rename { stagedName }
      }
    }

    // Checksums cover every current-version artifact already in dist, so separate
    // assemble and bundle invocations (APKs then AAB) accumulate correctly.
    val stagedArtifacts = out.listFiles { file ->
      file.isFile && (file.extension == "apk" || file.extension == "aab") &&
        file.name.startsWith(prefix)
    }?.sortedBy { it.name } ?: emptyList()

    val checksumLines = mutableListOf<String>()
    val manifestEntries = mutableListOf<String>()
    stagedArtifacts.forEach { artifact ->
      val sha = sha256(artifact)
      checksumLines += "$sha  ${artifact.name}"
      manifestEntries +=
        "    {\"file\": \"${artifact.name}\", \"sha256\": \"$sha\", \"sizeBytes\": ${artifact.length()}}"
    }

    File(out, "SHA256SUMS.txt").writeText(checksumLines.joinToString("\n") + "\n")
    File(out, "build-info.json").writeText(
      buildString {
        appendLine("{")
        appendLine("  \"variant\": \"${variantLabel.get()}\",")
        appendLine("  \"versionName\": \"${versionName.get()}\",")
        appendLine("  \"versionCode\": ${versionCode.get()},")
        appendLine("  \"minSdk\": ${minSdk.get()},")
        appendLine("  \"artifacts\": [")
        appendLine(manifestEntries.joinToString(",\n"))
        appendLine("  ]")
        appendLine("}")
      }
    )

    logger.lifecycle("Staged ${stagedArtifacts.size} artifact(s) in ${out.absolutePath}")
  }

  private fun sha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().buffered().use { input ->
      val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
      while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        digest.update(buffer, 0, read)
      }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
  }
}

val keystoreProperties = Properties().apply {
  val keystorePropertiesFile = project.file("keystore.properties")
  if (keystorePropertiesFile.exists()) keystorePropertiesFile.inputStream().use { load(it) }
}

android {
  namespace = "com.shrivatsav.cardamom"
  compileSdk = 37
  defaultConfig {
    applicationId = "com.shrivatsav.cardamom"
    minSdk = 30
    targetSdk = 37
    versionCode = 20
    versionName = "1.0.17"
  }
  // APK ABI splits (plus a universal APK). AGP does not allow building ABI splits and
  // an app bundle in the same invocation, so splits are disabled when a bundle task is
  // requested. Override explicitly with -PsplitApks=true|false.
  val requestedTasks = gradle.startParameter.taskNames
  val wantsBundle = requestedTasks.any { it.contains("bundle", ignoreCase = true) }
  val wantsAssemble = requestedTasks.any {
    it.contains("assemble", ignoreCase = true) || it.equals("dist", ignoreCase = true)
  }
  val splitOverride = project.findProperty("splitApks")?.toString()?.toBoolean()
  if (wantsBundle && wantsAssemble) {
    throw GradleException(
      "ABI splits and an AAB cannot be built in the same Gradle invocation. " +
        "Run `./gradlew dist` (APKs) and `./gradlew distBundle` (AAB) separately."
    )
  }
  if (wantsBundle && splitOverride == true) {
    throw GradleException("Cannot use -PsplitApks=true when building an AAB; omit the flag or use -PsplitApks=false.")
  }
  val enableSplits = splitOverride ?: !wantsBundle
  splits {
    abi {
      isEnable = enableSplits
      reset()
      include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
      isUniversalApk = true
    }
  }

  signingConfigs {
    create("release") {
      val storeFilePath = System.getenv("KEYSTORE_FILE")
        ?: keystoreProperties.getProperty("storeFile")
        ?: "cardamom-release.jks"
      storeFile = project.file(storeFilePath)
      storePassword = System.getenv("KEYSTORE_PASSWORD")
        ?: keystoreProperties.getProperty("storePassword")
        ?: ""
      keyAlias = System.getenv("KEY_ALIAS")
        ?: keystoreProperties.getProperty("keyAlias")
        ?: "cardamom"
      keyPassword = System.getenv("KEY_PASSWORD")
        ?: keystoreProperties.getProperty("keyPassword")
        ?: ""
      enableV1Signing = true
      enableV2Signing = true
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.getByName("release")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures {
    compose = true
    aidl = false
    buildConfig = false
    shaders = false
  }

  testOptions {
    unitTests.isReturnDefaultValues = true
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
}

// --- dist/ staging -----------------------------------------------------------
// Every assemble/bundle task copies its APK/AAB outputs into dist/<buildType>/.
val distVersionName = android.defaultConfig.versionName ?: "0.0.0"
val distVersionCode = android.defaultConfig.versionCode ?: 0
val distMinSdk = android.defaultConfig.minSdk ?: 0

listOf("debug", "release").forEach { buildType ->
  val cap = buildType.replaceFirstChar { it.uppercase() }
  val distDir = rootProject.layout.projectDirectory.dir("dist/$buildType")

  val stageApkTask = tasks.register<StageDistTask>("stage${cap}ApkDist") {
    group = "distribution"
    description = "Stage $buildType APK outputs into dist/$buildType"
    artifactSources.from(layout.buildDirectory.dir("outputs/apk/$buildType"))
    artifactExtension.set("apk")
    outputDir.set(distDir)
    variantLabel.set(buildType)
    versionName.set(distVersionName)
    versionCode.set(distVersionCode)
    minSdk.set(distMinSdk)
    mustRunAfter("assemble$cap")
  }
  tasks.matching { it.name == "assemble$cap" }.configureEach { finalizedBy(stageApkTask) }

  val stageBundleTask = tasks.register<StageDistTask>("stage${cap}BundleDist") {
    group = "distribution"
    description = "Stage $buildType AAB output into dist/$buildType"
    artifactSources.from(layout.buildDirectory.dir("outputs/bundle/$buildType"))
    artifactExtension.set("aab")
    outputDir.set(distDir)
    variantLabel.set(buildType)
    versionName.set(distVersionName)
    versionCode.set(distVersionCode)
    minSdk.set(distMinSdk)
    mustRunAfter("bundle$cap")
  }
  tasks.matching { it.name == "bundle$cap" }.configureEach { finalizedBy(stageBundleTask) }
}

kotlin {
  jvmToolchain(17)
}

dependencies {
  implementation(project(":core:model"))
  implementation(project(":core:util"))
  implementation(project(":core:ui"))
  implementation(project(":core:vision"))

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
  implementation("androidx.compose.animation:animation")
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
  testImplementation("org.json:json:20240303")

  // Instrumented tests: jUnit rules and runners
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)

  // Navigation
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.lifecycle.viewmodel.navigation3)

  implementation("androidx.fragment:fragment-ktx:1.8.5")
  implementation("androidx.biometric:biometric:1.1.0")

  implementation("androidx.camera:camera-core:1.4.2")
  implementation("androidx.camera:camera-camera2:1.4.2")
  implementation("androidx.camera:camera-lifecycle:1.4.2")
  implementation("androidx.camera:camera-view:1.4.2")

  implementation("com.google.mlkit:barcode-scanning:17.3.0")
  implementation("com.google.mlkit:text-recognition:16.0.1")
  implementation("com.google.mlkit:text-recognition-devanagari:16.0.1")
  implementation("com.google.mlkit:text-recognition-chinese:16.0.1")
  implementation("com.google.mlkit:text-recognition-japanese:16.0.1")
  implementation("com.google.mlkit:text-recognition-korean:16.0.1")
  implementation("com.google.zxing:core:3.5.4")
  // onnxruntime-android removed (see core/vision/build.gradle.kts) — dead dependency, ~140 MB.

  implementation("androidx.navigation:navigation-compose:2.8.9")
  implementation("androidx.compose.material:material-icons-core")
  implementation("androidx.compose.material:material-icons-extended")
}
