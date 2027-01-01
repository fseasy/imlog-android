
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.io.FileInputStream
import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.android)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.kotlin.parcelize)
  alias(libs.plugins.ksp)
  alias(libs.plugins.sqldelight)
  alias(libs.plugins.hilt)
}

android {
  namespace = libs.versions.appPackageName.get()
  compileSdk {
    version =
        release(37) {
          minorApiLevel = 1
        }
  }

  defaultConfig {
    applicationId = libs.versions.appPackageName.get()

    val versionNameFromProp = project.findProperty("VERSION_NAME") as? String
    val versionCodeFromProp = (project.findProperty("VERSION_CODE") as? String)?.toIntOrNull()

    versionName = versionNameFromProp ?: "1.0.0"
    versionCode = versionCodeFromProp ?: 1

    targetSdk = 37
    // after 2020
    minSdk = 30

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    buildConfigField(
        "String",
        "APP_STATIC_NAME",
        "\"${libs.versions.appStaticName.get()}\"",
    )
  }

  signingConfigs {
    create("release") {
      val keystorePropertiesFile = rootProject.file("signin-keystore.properties")
      val keystoreProperties = Properties()

      if (keystorePropertiesFile.exists()) {
        keystoreProperties.load(FileInputStream(keystorePropertiesFile))
      }

      storeFile =
          file(
              System.getenv("SIGNING_STORE_FILE")
                  ?: keystoreProperties["storeFile"] as? String
                  ?: "release.jks",
          )
      storePassword =
          System.getenv("SIGNING_STORE_PASSWORD") ?: keystoreProperties["storePassword"] as? String
      keyAlias = System.getenv("SIGNING_KEY_ALIAS") ?: keystoreProperties["keyAlias"] as? String
      keyPassword =
          System.getenv("SIGNING_KEY_PASSWORD") ?: keystoreProperties["keyPassword"] as? String
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(
          getDefaultProguardFile("proguard-android-optimize.txt"),
          "proguard-rules.pro",
      )
      signingConfig = signingConfigs.getByName("release")
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
  }

  buildFeatures {
    compose = true
    buildConfig = true
  }
}

composeCompiler {
  stabilityConfigurationFiles.add(
      rootProject.layout.projectDirectory.file("compose_compiler_config.conf"),
  )
}

kotlin {
  compilerOptions {
    jvmTarget = JvmTarget.JVM_21
  }
}

ksp {
  arg("ksp.incremental", "false")
  arg("ksp.verbose", "true") // 开启详细日志
}

dependencies {
  implementation(libs.androidx.compose.foundation.layout)
  implementation(libs.androidx.compose.runtime)
  implementation(libs.androidx.compose.ui.unit)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.core.splashscreen)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.hilt.common)
  implementation(libs.androidx.hilt.work)
  implementation(libs.androidx.lifecycle.runtime)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.lifecycle.process)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.concurrent.futures.ktx)
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.compose.ui.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material.icon)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.hilt.navigation.compose)
  implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.androidx.paging.common)
  implementation(libs.androidx.paging.compose)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.datetime)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.kermit)
  implementation(libs.sqldelight.android)
  implementation(libs.sqldelight.coroutines)
  implementation(libs.sqldelight.paging3)
  implementation(libs.androidx.exifinterface)
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.ui)
  implementation(libs.androidx.media3.ui.compose)
  implementation(libs.androidx.media3.common)
  implementation(libs.androidx.media3.inspector)
  implementation(libs.androidx.media3.inspector.frame)
  implementation(libs.coil.compose)
  implementation(libs.squareup.okio)
  implementation(libs.hilt.android)
  ksp(libs.hilt.compiler) // for hilt kernel compile
  ksp(libs.androidx.hilt.compiler) // for Hilt-worker annotation compile
  ksp(libs.kotlin.metadata.jvm) // explicitly assign to overwrite the default
  implementation(libs.accompanist.permissions)
  implementation(libs.image.cropper.krop)
  debugImplementation(libs.androidx.compose.ui.tooling)
  // Test parts
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  testImplementation(libs.sqldelight.sqlite.driver)
  testImplementation(kotlin("test"))
}

sqldelight {
  databases {
    create("SqlDelightDb") {
      packageName.set("${libs.versions.appPackageName.get()}.sqldelight")
      // For migragation.
      schemaOutputDirectory.set(file("src/main/sqldelight/databases"))
      verifyMigrations.set(true)
    }
  }
}
