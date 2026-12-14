import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core-model"))
    implementation(project(":core-engine"))

    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
    implementation("org.json:json:20240303")
    implementation("org.xerial:sqlite-jdbc:3.49.1.0")

    implementation("org.openjfx:javafx-base:17.0.14:win")
    implementation("org.openjfx:javafx-graphics:17.0.14:win")
    implementation("org.openjfx:javafx-controls:17.0.14:win")
    implementation("org.openjfx:javafx-media:17.0.14:win")
    implementation("org.openjfx:javafx-swing:17.0.14:win")
    implementation("org.openjfx:javafx-web:17.0.14:win")

    testImplementation("junit:junit:4.13.2")
}

compose.desktop {
    application {
        mainClass = "com.readflow.desktop.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "ReadFlow"
            packageVersion = "1.0.0"
            description = "ReadFlow Desktop Reader"
            vendor = "ReadFlow"
            modules(
                "java.sql",
                "java.desktop",
                "java.naming",
                "java.logging",
                "java.xml",
                "jdk.httpserver",
                "jdk.jsobject",
                "jdk.xml.dom",
                "jdk.unsupported"
            )

            windows {
                menuGroup = "ReadFlow"
                shortcut = true
                upgradeUuid = "c3d4f8a1-9e2b-4c7d-a5f6-1b2e3c4d5e6f"
            }
        }
    }
}
