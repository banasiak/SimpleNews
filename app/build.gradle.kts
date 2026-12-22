import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.parcelize)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.hilt.android)
  alias(libs.plugins.kover)
  alias(libs.plugins.ksp)
  alias(libs.plugins.room)
}

android {
  namespace = "com.banasiak.android.simplenews"
  compileSdk = 37
  compileSdkMinor = 2
  defaultConfig {
    applicationId = "com.banasiak.android.simplenews"
    minSdk = 29
    targetSdk = 37
    versionCode = 2
    versionName = versionCode.toString()
  }

  buildFeatures {
    buildConfig = true
    compose = true
  }

  buildTypes {
    debug {
      applicationIdSuffix = ".debug"
    }
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }

  testOptions {
    unitTests.all {
      it.useJUnitPlatform()
    }
  }
}

kotlin {
  compilerOptions {
    jvmTarget = JvmTarget.JVM_17
  }
}

room3 {
  schemaDirectory("$projectDir/schemas")
}

kover {
  reports {
    filters {
      excludes {
        // Hilt/Dagger and the Compose compiler emit these; nobody wrote them and nobody can test them
        annotatedBy("dagger.internal.DaggerGenerated")
        classes(
          "*.BuildConfig",
          "*.Hilt_*",
          "*_Factory*",
          "*_MembersInjector",
          "*_HiltModules*",
          "*ComposableSingletons*",
          "*Factory\$InstanceHolder"
        )
        packages("hilt_aggregated_deps", "dagger.hilt.internal")

        // the UI layer is out of scope while there are no Compose tests. Drop these two
        // exclusions the day androidTest exists, or the report will keep flattering the UI.
        annotatedBy("androidx.compose.runtime.Composable")
        packages("com.banasiak.android.simplenews.ui.theme")
      }
    }
  }
}

val ktlint: Configuration = configurations.create("ktlint")

dependencies {
  debugImplementation(libs.androidx.compose.ui.tooling)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.browser)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.hilt.viewmodel.compose)
  implementation(libs.androidx.hilt.work)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.navigation3)
  implementation(libs.androidx.lifecycle.viewmodel.savedstate)
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.sqlite.framework)
  implementation(libs.androidx.work.runtime)
  implementation(libs.coil.compose)
  implementation(libs.coil.network.okhttp)
  implementation(libs.hilt.android)
  implementation(libs.jsoup)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.serialization.core)
  implementation(libs.okhttp)
  implementation(libs.okhttp.coroutines)
  implementation(libs.rssparser)
  implementation(libs.timber)
  implementation(platform(libs.androidx.compose.bom))
  ksp(libs.androidx.hilt.compiler)
  ksp(libs.androidx.room.compiler)
  ksp(libs.hilt.android.compiler)
  testImplementation(libs.androidx.sqlite.bundled.jvm)
  testImplementation(libs.junit.jupiter)
  testImplementation(libs.kluent.android)
  testImplementation(libs.kotlinx.coroutines.test)
  // the unit tests' android.jar has only a stub of XmlPullParser, so RSS-Parser needs a real one
  testImplementation(libs.kxml2)
  testImplementation(libs.mockk.agent)
  testImplementation(libs.mockk.android)
  testImplementation(libs.okhttp.mockwebserver)
  testImplementation(libs.okhttp.tls)
  testImplementation(libs.turbine)
  testRuntimeOnly(libs.junit.platform.launcher)

  ktlint(libs.ktlint) {
    attributes {
      attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL))
    }
  }
}

// the files themselves, never a glob: given a glob, ktlint walks the whole module, build/ included,
// and fails when another task deletes a file there partway through
val ktlintFiles =
  files(
    fileTree("src") { include("**/*.kt") },
    "build.gradle.kts",
    rootProject.file("build.gradle.kts"),
    rootProject.file("settings.gradle.kts")
  ).let { files -> CommandLineArgumentProvider { files.map { it.path } } }

val ktlintCheck =
  tasks.register<JavaExec>("ktlintCheck") {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    description = "Check Kotlin code style"
    classpath = ktlint
    mainClass.set("com.pinterest.ktlint.Main")
    // see https://pinterest.github.io/ktlint/install/cli/#command-line-usage for more information
    argumentProviders.add(ktlintFiles)
  }

tasks.check {
  dependsOn(ktlintCheck)
}

tasks.register<JavaExec>("format") {
  group = LifecycleBasePlugin.VERIFICATION_GROUP
  description = "Check Kotlin code style and format"
  classpath = ktlint
  mainClass.set("com.pinterest.ktlint.Main")
  jvmArgs("--add-opens=java.base/java.lang=ALL-UNNAMED")
  // see https://pinterest.github.io/ktlint/install/cli/#command-line-usage for more information
  args("-F")
  argumentProviders.add(ktlintFiles)
}