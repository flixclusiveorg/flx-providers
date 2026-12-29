package com.flixclusive.provider.app.stremio.core.util

import com.flixclusive.provider.app.stremio.core.model.Addon
import org.junit.jupiter.api.Test
import strikt.api.expectThat
import strikt.assertions.containsExactly
import strikt.assertions.hasSize
import strikt.assertions.isA
import strikt.assertions.isEqualTo

private fun addon(
    url: String,
    version: String = "1.0.0",
    id: String = "local.$url",
) = Addon(
    id = id,
    name = "Addon $url",
    version = version,
    baseUrl = "https://$url",
)

private fun List<Addon>.summary() = map { "${it.baseUrl} ${it.version}" }

class AddonListTest {
    @Test
    fun `a changed manifest does not make a second add-on in a set`() {
        val addons = mutableSetOf(addon("a"))

        addons.addAll(listOf(addon("a", version = "2.0.0")))

        expectThat(addons).hasSize(1)
    }

    @Test
    fun `saved duplicates keep the newest one at the first position`() {
        val saved = listOf(addon("a"), addon("b"), addon("a", version = "2.0.0"))

        expectThat(saved.distinctByBaseUrl().summary())
            .containsExactly("https://a 2.0.0", "https://b 1.0.0")
    }

    @Test
    fun `different urls with the same manifest id are both kept`() {
        val saved = listOf(addon("a", id = "same"), addon("b", id = "same"))

        expectThat(saved.distinctByBaseUrl().summary())
            .containsExactly("https://a 1.0.0", "https://b 1.0.0")
    }

    @Test
    fun `updating replaces the add-on in place`() {
        val addons = mutableListOf(addon("a"), addon("b"), addon("c"))

        val response = addons.replace(addon("b"), addon("b", version = "2.0.0"))

        expectThat(response).isEqualTo(Success)
        expectThat(addons.summary())
            .containsExactly("https://a 1.0.0", "https://b 2.0.0", "https://c 1.0.0")
    }

    @Test
    fun `editing the url replaces the edited add-on in place`() {
        val addons = mutableListOf(addon("a"), addon("b"))

        val response = addons.replace(addon("a"), addon("z"))

        expectThat(response).isEqualTo(Success)
        expectThat(addons.summary()).containsExactly("https://z 1.0.0", "https://b 1.0.0")
    }

    @Test
    fun `editing the url to an installed one changes nothing`() {
        val addons = mutableListOf(addon("a"), addon("b"))

        val response = addons.replace(addon("a"), addon("b", version = "2.0.0"))

        expectThat(response).isEqualTo(Duplicate)
        expectThat(addons.summary()).containsExactly("https://a 1.0.0", "https://b 1.0.0")
    }

    @Test
    fun `replacing a missing add-on fails`() {
        val addons = mutableListOf(addon("a"))

        val response = addons.replace(addon("b"), addon("b"))

        expectThat(response).isA<Failed>()
        expectThat(addons.summary()).containsExactly("https://a 1.0.0")
    }
}
