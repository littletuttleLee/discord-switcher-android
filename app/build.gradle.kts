plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.discswitch.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.discswitch.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 22
        versionName = "1.3.6"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        getByName("debug") {
            val envStoreFile = System.getenv("SIGNING_STORE_FILE")
            if (!envStoreFile.isNullOrBlank()) {
                storeFile = file(envStoreFile)
                storePassword = System.getenv("SIGNING_STORE_PASSWORD") ?: "android"
                keyAlias = System.getenv("SIGNING_KEY_ALIAS") ?: "androiddebugkey"
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD") ?: "android"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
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
        viewBinding = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    applicationVariants.all {
        val variant = this
        val isReleaseClean = project.findProperty("releaseCleanName")?.toString()?.toBoolean() == true
        val suffix = if (isReleaseClean) {
            ""
        } else {
            val branch = runGitCommand("rev-parse", "--abbrev-ref", "HEAD")
                .replace(Regex("[^A-Za-z0-9._-]"), "-")
                .ifBlank { "local" }
            val sha = runGitCommand("rev-parse", "--short", "HEAD")
                .ifBlank { "nogit" }
            val dirty = if (runGitCommand("status", "--porcelain").isNotBlank()) "-dirty" else ""
            "-$branch-$sha$dirty"
        }
        outputs.all {
            (this as com.android.build.gradle.internal.api.BaseVariantOutputImpl).outputFileName =
                "DiscSwitch-v${variant.versionName}$suffix.apk"
        }
    }
}

fun runGitCommand(vararg args: String): String = try {
    val process = ProcessBuilder("git", *args)
        .directory(rootDir)
        .redirectErrorStream(true)
        .start()
    val output = process.inputStream.bufferedReader().readText().trim()
    if (process.waitFor() == 0) output else ""
} catch (_: Exception) {
    ""
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.webkit:webkit:1.12.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
