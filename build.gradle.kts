// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.android.library) apply false
  alias(libs.plugins.compose.compiler) apply false
  alias(libs.plugins.kotlin.serialization) apply false
}

// APK splits and an AAB cannot be produced in the same Gradle invocation
// (AGP restriction), so they are exposed as two tasks. Both stage into
// dist/<buildType>/; run `dist` first, then `distBundle`, to keep both.
tasks.register("dist") {
  group = "distribution"
  description = "Build release ABI-split APKs and stage them in dist/release"
  dependsOn(":app:assembleRelease")
}

tasks.register("distBundle") {
  group = "distribution"
  description = "Build the release AAB (splits disabled) and stage it in dist/release"
  dependsOn(":app:bundleRelease")
}
