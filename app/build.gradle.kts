import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.github.luchen022.meatshell.android"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.luchen022.meatshell.android"
        minSdk = 26
        targetSdk = 35
        versionCode = providers.gradleProperty("appVersionCode").orElse("1001").get().toInt()
        versionName = providers.gradleProperty("appVersionName").orElse("0.1.0").get()
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += setOf("META-INF/versions/**")
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}

abstract class TerminalAssets : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val assets: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun stage() {
        val vendor = output.dir("terminal/vendor").get().asFile
        vendor.mkdirs()
        for (file in assets.files) {
            check(file.isFile) { "Run npm ci --prefix terminal to install the terminal dependencies." }
            val name = if (file.name == "LICENSE") {
                file.parentFile.name + "-LICENSE.txt"
            } else {
                file.name
            }
            file.copyTo(vendor.resolve(name), overwrite = true)
        }
    }
}

androidComponents {
    onVariants { variant ->
        val stageTerminalAssets = tasks.register<TerminalAssets>(
            "stage" + variant.name.replaceFirstChar(Char::uppercaseChar) + "TerminalAssets",
        ) {
            val packages = rootProject.layout.projectDirectory.dir("terminal/node_modules/@xterm")
            assets.from(
                packages.file("xterm/lib/xterm.js"),
                packages.file("xterm/css/xterm.css"),
                packages.file("xterm/LICENSE"),
                packages.file("addon-fit/lib/addon-fit.js"),
                packages.file("addon-fit/LICENSE"),
            )
        }
        variant.sources.assets?.addGeneratedSourceDirectory(stageTerminalAssets, TerminalAssets::output)
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.0")
    implementation("androidx.webkit:webkit:1.13.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.github.mwiede:jsch:2.28.8")
    implementation("org.bouncycastle:bcprov-jdk18on:1.86")
}
