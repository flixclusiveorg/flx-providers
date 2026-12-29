package com.flixclusive.provider.app.stremio.core.util

import com.flixclusive.provider.app.stremio.core.model.Addon

internal fun List<Addon>.distinctByBaseUrl(): List<Addon> = associateBy { it.baseUrl }.values.toList()

internal fun MutableList<Addon>.replace(previous: Addon, replacement: Addon): AddonAddResponse {
    val index = indexOf(previous)
    if (index == -1) return Failed("Addon [${previous.name}] not found")
    if (replacement != previous && replacement in this) return Duplicate

    set(index, replacement)
    return Success
}
