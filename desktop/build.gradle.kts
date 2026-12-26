import org.jetbrains.compose.desktop.application.dsl.TargetFormat

// LifeHelper for Windows: the shared screens in a desktop window, with the PC's own storage,
// model (Ollama) and file dialogs. GitHub Actions builds the installer (.msi).
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

// The prompt library and conversation cards are the phone app's own files, bundled as they are.
sourceSets.main {
    resources.srcDir("../app/src/main/assets")
}

dependencies {
    implementation(project(":core"))
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation(libs.compose.mp.runtime)
    implementation(libs.compose.mp.foundation)
    implementation(libs.compose.mp.material3)
    implementation(libs.compose.mp.ui)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.kotlinx.serialization.json)
    // Windows' own encryption for the saved data (DPAPI), tied to the Windows account.
    implementation(libs.jna.platform)
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
    // A data folder of its own, emptied each run, so tests never touch real data.
    val home = layout.buildDirectory.dir("test-home").get().asFile
    systemProperty("lifehelper.home", home.path)
    doFirst { home.deleteRecursively() }
}

compose.desktop {
    application {
        mainClass = "app.lifehelper.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "LifeHelper"
            // MSI versions are major.minor.build, each part a small number; CI passes the run number.
            packageVersion = System.getenv("LH_DESKTOP_VERSION") ?: "1.0.0"
            description = "Daily reflection and relationship skills"
            vendor = "LifeHelper"
            modules("java.instrument", "jdk.crypto.ec", "jdk.unsupported")
            windows {
                // Stays the same forever, so each new installer updates the old one in place.
                upgradeUuid = "f9d3fcec-7b3b-44ab-abf7-bd81f6536e66"
                menuGroup = "LifeHelper"
                menu = true
                shortcut = true
                perUserInstall = true
                iconFile.set(project.file("icon/lifehelper.ico"))
            }
        }
    }
}
