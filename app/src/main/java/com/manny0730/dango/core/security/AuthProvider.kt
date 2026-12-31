package com.manny0730.dango.core.security

import kotlinx.serialization.Serializable

@Serializable
enum class AuthProvider {
    MAL,
    ANILIST,
}
