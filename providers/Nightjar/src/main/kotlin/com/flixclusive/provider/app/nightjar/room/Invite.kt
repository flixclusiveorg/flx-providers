package com.flixclusive.provider.app.nightjar.room

private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
private const val HOST = """[a-z0-9-]+(?:\.[a-z0-9-]+)+"""
private const val CODE = "[$ALPHABET]{6}"

private val address = Regex("""^(?:(?:https|wss)://)?($HOST)/?$""", RegexOption.IGNORE_CASE)
private val invite = Regex("""($HOST)(?:/?#|/)($CODE)\b""", RegexOption.IGNORE_CASE)
private val codeOnly = Regex("^#?($CODE)$", RegexOption.IGNORE_CASE)

internal data class Invite(
    val relay: String,
    val code: String,
) {
    /** Opens the party in a browser. The app reads it as an invite too. Only a newer relay has a page for each party. */
    fun link(hasPartyPage: Boolean) = if (hasPartyPage) "https://$relay/$code" else "https://$relay/#$code"

    override fun toString() = "$relay#$code"

    companion object {
        fun create(relay: String) = Invite(relay, List(6) { ALPHABET.random() }.joinToString(""))

        fun parse(text: String, savedRelay: String?): Invite? {
            invite.find(text)?.destructured?.let { (relay, code) -> return Invite(relay.lowercase(), code.uppercase()) }
            val code = codeOnly.find(text.trim())?.groupValues?.get(1) ?: return null
            return savedRelay?.let { Invite(it, code.uppercase()) }
        }
    }
}

internal fun parseRelay(text: String): String? = address.find(text.trim())?.groupValues?.get(1)?.lowercase()
