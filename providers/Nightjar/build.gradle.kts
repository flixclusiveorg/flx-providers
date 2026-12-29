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
    implementation(libs.zxing.core)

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
        ## 0.0.8
        - Titles from a party open again on the latest pre-release of the app.

        ## 0.0.7
        - Opening a very long show from a party is less likely to crash the app.
        - Drag the chat bubble right away to move it. Holding it now only opens the reactions.

        ## 0.0.6
        - Pick your own reactions, up to four. The pencil in the chat changes them.
        - Hold the chat bubble to react without opening the chat. Drag it to move it, as before.
        - In a browser, the keys 1 to 4 send your reactions.
        - Hosts MUST deploy their relay again for all of this. An old relay drops the new reactions.

        ## 0.0.5
        - A message from someone else makes a short knocking sound. The bell in the chat turns it off.
        - Hosts MUST deploy their relay again for the sound in the browser.

        ## 0.0.4
        - The chat stays with you on every screen of the app, not only in the player.
        - Hosts can remove someone from the chat panel. Tap their picture.

        ## 0.0.3
        - An invite pasted in a chat app shows who is hosting and what is on.
        - After a restart, the settings offer to rejoin your last party.
        - A host who drops out gets the role back on return, and an empty room stays for 30 minutes.
        - Joining and hosting now need a name.
        - Browser guests see when subtitles are loading or did not load, and can style them on every video.
        - Browser guests can fix subtitles that run early or late by tapping the line they hear.
        - Hosts MUST deploy their relay again for all of this except the rejoining and the name in the app.
        - Guests on version 0.0.2 of the app cannot paste the new invites. They can open the link and press "Copy invite for the app".

        ## 0.0.2
        - Friends can watch in a browser, on a computer or a phone. The invite is now a link that opens there.
        - Hosts MUST deploy their relay again for this. Guests on the app are not affected.
        - Link sharing turns on by itself when a guest joins from a browser.
        - The room shows a QR code of the invite.
        - Browser guests can read about the title that is on.
        - The settings look like the web page.
        - A new title starts for everyone together, once each player is ready.

        ## 0.0.1
        - Initial release
    """.trimIndent()

    versionMajor = 0
    versionMinor = 0
    versionPatch = 8
    versionBuild = 0

    iconUrl = "https://i.imgur.com/1EOOWvn.png"
    language = Language.Multiple
    providerType = ProviderType("Watch party")
    status = ProviderStatus.Beta

    requiresResources = false
}
