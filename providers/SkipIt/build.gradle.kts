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

    compileOnly(libs.media3.common)
    compileOnly(libs.okhttp)
    compileOnly(libs.kotlinx.coroutines)
    compileOnly(libs.datastore)

    implementation(libs.kotlinx.serialization.json)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.activity)
    testImplementation(libs.core.stubs.provider)
    testImplementation(libs.media3.common)
    testImplementation(libs.okhttp)
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.strikt)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testRuntimeOnly(libs.junit.platform.launcher)
}

android {
    namespace = "com.flixclusive.provider.app.skipit"

    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.all { it.useJUnitPlatform() }
    }
}

flxProvider {
    id = "flx-skipit-9e9e54ce"

    adult = false
    providerName = "SkipIt"
    description = "Skips intros, recaps and credits using community timestamps."

    changelog = """
        ## 0.0.3
        - Fade the skip and mark buttons in and out
        - Shrink the buttons slightly when pressed

        ## 0.0.2
        - Support Android 6 to 9
        - Keep the skip button visible while buffering

        ## 0.0.1
        - Initial release
    """.trimIndent()

    versionMajor = 0
    versionMinor = 0
    versionPatch = 3
    versionBuild = 0

    language = Language.Multiple
    providerType = ProviderType("Tracker")
    status = ProviderStatus.Beta

    requiresResources = false
}
