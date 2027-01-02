package com.manny0730.dango.core.database

import kotlinx.serialization.Serializable

@Serializable
enum class UnifiedWatchStatus {
    WATCHING,
    COMPLETED,
    ON_HOLD,
    DROPPED,
    PLAN_TO_WATCH,
}
