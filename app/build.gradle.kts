import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.awt.Color
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

/** Ikony kod bilen çyzýar (XML ýa-da surat faýly gerek däl). */
abstract class GenIconTask : DefaultTask() {
    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        System.setProperty("java.awt.headless", "true")
        val u = 6
        val img = BufferedImage(32 * u, 32 * u, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        fun r(c: Int, x: Int, y: Int, w: Int, h: Int) {
            g.color = Color(c)
            g.fillRect(x * u, y * u, w * u, h * u)
        }
        // gün ýaşýan asman
        r(0x5B7FD0, 0, 0, 32, 9)
        r(0x8D74B5, 0, 9, 32, 6)
        r(0xE9876F, 0, 15, 32, 6)
        r(0xF59A68, 0, 21, 32, 11)
        // şäher
        r(0x4A3560, 0, 26, 32, 6)
        r(0x4A3560, 2, 22, 4, 4)
        r(0x4A3560, 7, 20, 3, 6)
        r(0x4A3560, 22, 21, 4, 5)
        r(0x4A3560, 27, 23, 4, 3)
        // guş
        val k = 0x3B2A3A
        val hw = intArrayOf(3, 5, 6, 7, 7, 7, 7, 6, 5, 3)
        val cx = 15
        val by = 10
        r(k, cx - 10, by + 2, 4, 4)
        r(0xF29A2E, cx - 9, by + 3, 3, 2)
        for (i in hw.indices) r(k, cx - hw[i], by + i, hw[i] * 2, 1)
        for (i in 1..8) {
            val h2 = hw[i] - 1
            val col = if (i <= 2) 0xFFC24B else if (i >= 7) 0xC9661A else 0xF29A2E
            r(col, cx - h2, by + i, h2 * 2, 1)
        }
        r(k, cx - 6, by + 4, 6, 3)
        r(0xFFC24B, cx - 5, by + 5, 4, 1)
        r(k, cx + 1, by + 2, 5, 5)
        r(0xFFFFFF, cx + 2, by + 3, 3, 3)
        r(0x222222, cx + 3, by + 4, 2, 2)
        r(k, cx + 6, by + 5, 5, 4)
        r(0xE8502A, cx + 7, by + 6, 3, 2)
        r(0xFF7A4A, cx + 7, by + 6, 3, 1)
        r(0x3A3F55, cx - 1, by - 4, 2, 4)
        r(0x9AA3B5, cx - 9, by - 5, 18, 1)
        r(0x3A3F55, cx - 9, by - 4, 18, 1)
        g.dispose()

        val dir = outputDir.get().asFile.resolve("mipmap-xxxhdpi")
        dir.mkdirs()
        ImageIO.write(img, "png", dir.resolve("ic_launcher.png"))
    }
}

val genIcon = tasks.register<GenIconTask>("genIcon") {
    outputDir.set(layout.buildDirectory.dir("generated/icon/res"))
}

extensions.configure<ApplicationAndroidComponentsExtension> {
    onVariants { variant ->
        variant.sources.res?.addGeneratedSourceDirectory(genIcon, GenIconTask::outputDir)
    }
}

android {
    namespace = "com.partsez.flappykotlin"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.partsez.flappykotlin"
        minSdk = 30
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    // Kotlin faýllary app/src papkasynda, manifest app/ içinde
    sourceSets {
        getByName("main") {
            manifest.srcFile("AndroidManifest.xml")
            java.setSrcDirs(listOf("src"))
            assets.setSrcDirs(listOf("assets"))
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    androidResources {
        noCompress += "mp3"
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}
