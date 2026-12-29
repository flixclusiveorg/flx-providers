import com.flixclusive.model.provider.Language
import com.flixclusive.model.provider.ProviderStatus
import com.flixclusive.model.provider.ProviderType

plugins {
    alias(libs.plugins.kotlinx.serialization)
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    compileOnly(libs.core.stubs.provider)

    compileOnly(platform(libs.compose.bom))
    compileOnly(libs.compose.material3)
    compileOnly(libs.compose.foundation)
    compileOnly(libs.compose.ui)
    compileOnly(libs.compose.runtime)
    compileOnly(libs.compose.activity)

    compileOnly(libs.datastore)

    compileOnly(libs.coil.compose)

    compileOnly(libs.okhttp)

    implementation(projects.util)

    implementation(libs.kotlinx.serialization.json)
    compileOnly(libs.kotlinx.coroutines)

    testCompileOnly(libs.okhttp)
    testCompileOnly(platform(libs.compose.bom))
    testCompileOnly(libs.compose.runtime)
    testImplementation(libs.core.stubs.provider)
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.strikt)
    testRuntimeOnly(libs.junit.platform.launcher)
}

android {
    namespace = "com.flixclusive.provider.app.stremio"
    buildFeatures {
        buildConfig = true
    }
    testOptions {
        unitTests.all { it.useJUnitPlatform() }
    }
}

flxProvider {
    id = "flx-stremio-1778084225"
    
    description = """
        A flixclusive adapter for Stremio addons.
    """.trimIndent()

    changelog = """
        ## 1.3.6
        - Fixed a crash in settings after updating an add-on.

        ## 1.3.5
        - Allow all possible stream URIs
        - Updated to Core Stubs SDK v1.3.0
        - Brought this back just for testing - might remove again if I don't have time to maintain it
    """.trimIndent()

    versionMajor = 1
    versionMinor = 3
    versionPatch = 6
    versionBuild = 0

    // Extra authors for specific provider
    // author(
    //    name = "...",
    //    githubLink = "https://github.com/...",
    // )
    // ===

    iconUrl = "https://i.imgur.com/Hoq93zL.png" // OPTIONAL

    language = Language.Multiple

    providerType = ProviderType.All

    status = ProviderStatus.Working

    requiresResources = true
}