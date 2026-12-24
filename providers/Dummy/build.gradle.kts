import com.flixclusive.model.provider.Language
import com.flixclusive.model.provider.ProviderStatus
import com.flixclusive.model.provider.ProviderType

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    compileOnly(libs.core.stubs.provider)
    compileOnly(platform(libs.compose.bom))
    compileOnly(libs.compose.runtime)
}

android {
    namespace = "com.flixclusive.provider.app.dummy"
}

flxProvider {
    id = "flx-dummy-4c1e7b92"

    providerName = "Dummy"
    description = "Public sample videos, for testing other providers."

    versionMajor = 0
    versionMinor = 0
    versionPatch = 1
    versionBuild = 0

    language = Language.Multiple
    providerType = ProviderType("Test")
    status = ProviderStatus.Beta
}
