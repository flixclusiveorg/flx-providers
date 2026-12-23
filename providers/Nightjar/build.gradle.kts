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
    compileOnly(libs.lifecycle.runtime.compose)
    compileOnly(libs.coil.compose)

    compileOnly(libs.media3.common)
    compileOnly(libs.okhttp)
    compileOnly(libs.kotlinx.coroutines)
    compileOnly(libs.datastore)

    implementation(libs.kotlinx.serialization.json)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.activity)
    testImplementation(libs.core.stubs.provider)
    testImplementation(libs.media3.common)
    testImplementation(libs.datastore)
    testImplementation(libs.okhttp)
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.strikt)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testRuntimeOnly(libs.junit.platform.launcher)
}

android {
    namespace = "com.flixclusive.provider.app.nightjar"

    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.all { it.useJUnitPlatform() }
    }
}

flxProvider {
    id = "flx-nightjar-a8193d4c"

    adult = false
    providerName = "Nightjar"
    description = "Watch in sync with friends, with chat and reactions."

    changelog = """
        ## 0.0.1
        - Initial release
    """.trimIndent()

    versionMajor = 0
    versionMinor = 0
    versionPatch = 1
    versionBuild = 0

    iconUrl = "https://i.imgur.com/1EOOWvn.png"
    language = Language.Multiple
    providerType = ProviderType("Watch party")
    status = ProviderStatus.Beta

    requiresResources = false
}
