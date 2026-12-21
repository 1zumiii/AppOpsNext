plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    id("kotlin-parcelize")
}

val releaseKeystore = rootProject.file(
    ".signing/appopsnext-release.keystore",
)
val releaseStorePassword =
    providers.environmentVariable("APPOPSNEXT_STORE_PASSWORD")
val releaseKeyPassword =
    providers.environmentVariable("APPOPSNEXT_KEY_PASSWORD")
val releaseSigningConfigured =
    releaseKeystore.isFile &&
        releaseStorePassword.isPresent &&
        releaseKeyPassword.isPresent

android {
    namespace = "dev.izumi.appopsnext"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.izumi.appopsnext"
        minSdk = 33
        targetSdk = 35
        versionCode = 55
        versionName = "1.8.0"
        buildConfigField(
            "String",
            "SHIZUKU_API_VERSION",
            "\"${libs.versions.shizuku.get()}\"",
        )

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            storeFile = releaseKeystore
            storePassword = releaseStorePassword.orNull
            keyAlias = "appopsnext"
            keyPassword = releaseKeyPassword.orNull
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        aidl = true
        compose = true
        buildConfig = true
    }

    sourceSets {
        getByName("main").assets.srcDir(
            layout.buildDirectory.dir("native-daemon/main"),
        )
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

val nativeDaemonArm64Output =
    layout.buildDirectory.file(
        "native-daemon/main/arm64-v8a/appopsnextd",
    )
val nativeDaemonArmv7Output =
    layout.buildDirectory.file(
        "native-daemon/main/armeabi-v7a/appopsnextd",
    )
val goExecutable =
    providers.environmentVariable("GO_EXECUTABLE").orElse("go")
val daemonSources = rootProject.fileTree("daemon") {
    include("**/*.go")
    include("go.mod")
}

val buildNativeDaemonArm64 by tasks.registering(Exec::class) {
    group = "build"
    description = "Builds the ARM64 native AppOps daemon."
    workingDir = rootProject.file("daemon")
    inputs.files(daemonSources)
    outputs.file(nativeDaemonArm64Output)
    environment("GOOS", "android")
    environment("GOARCH", "arm64")
    environment("CGO_ENABLED", "0")
    commandLine(
        goExecutable.get(),
        "build",
        "-trimpath",
        "-buildvcs=false",
        "-buildmode=pie",
        "-ldflags=-s -w -buildid=",
        "-o",
        nativeDaemonArm64Output.get().asFile.absolutePath,
        "./cmd/appopsnextd",
    )
    doFirst {
        nativeDaemonArm64Output.get().asFile.parentFile.mkdirs()
    }
}

// Go rejects CGO_ENABLED=0 for android/arm. A static linux/arm binary has no
// PT_INTERP so the kernel loads it directly without the Bionic PIE check, and
// avoids requiring an NDK toolchain in CI and local builds.
val buildNativeDaemonArmv7 by tasks.registering(Exec::class) {
    group = "build"
    description = "Builds the ARMv7 (32-bit) native AppOps daemon."
    workingDir = rootProject.file("daemon")
    inputs.files(daemonSources)
    outputs.file(nativeDaemonArmv7Output)
    environment("GOOS", "linux")
    environment("GOARCH", "arm")
    environment("GOARM", "7")
    environment("CGO_ENABLED", "0")
    commandLine(
        goExecutable.get(),
        "build",
        "-trimpath",
        "-buildvcs=false",
        "-ldflags=-s -w -buildid=",
        "-o",
        nativeDaemonArmv7Output.get().asFile.absolutePath,
        "./cmd/appopsnextd",
    )
    doFirst {
        nativeDaemonArmv7Output.get().asFile.parentFile.mkdirs()
    }
}

val buildNativeDaemon by tasks.registering {
    group = "build"
    description = "Builds the native AppOps daemon for all supported ABIs."
    dependsOn(buildNativeDaemonArm64, buildNativeDaemonArmv7)
}

tasks.matching {
    it.name == "mergeDebugAssets" ||
        it.name == "mergeReleaseAssets"
}.configureEach {
    dependsOn(buildNativeDaemon)
}

tasks.matching {
    it.name.contains("Lint", ignoreCase = true)
}.configureEach {
    dependsOn(buildNativeDaemon)
}

// DeviceDumpCompatibilityTest reads captured dumps from this directory. As an
// input it keeps a changed or newly set capture from being reported UP-TO-DATE.
tasks.withType<Test>().configureEach {
    val deviceDumps = providers.environmentVariable("APPOPSNEXT_DEVICE_DUMPS")
    inputs.property("deviceDumps", deviceDumps.orElse(""))
    deviceDumps.orNull?.let {
        inputs.dir(it).withPathSensitivity(PathSensitivity.RELATIVE).optional()
    }
}

tasks.configureEach {
    if (name == "validateSigningRelease") {
        doFirst {
            if (!releaseSigningConfigured) {
                throw GradleException(
                    "Release signing requires " +
                        ".signing/appopsnext-release.keystore, " +
                        "APPOPSNEXT_STORE_PASSWORD, and " +
                        "APPOPSNEXT_KEY_PASSWORD.",
                )
            }
        }
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.activity.compose)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.datastore.preferences)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    implementation(libs.libsu.core)
    implementation(libs.libsu.service)
    implementation(libs.hiddenapibypass)
    implementation(libs.work.runtime)

    testImplementation(libs.junit4)

    debugImplementation(libs.compose.ui.tooling)
}
