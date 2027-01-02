package com.manny0730.dango.core.database

import androidx.room.TypeConverter
import com.manny0730.dango.core.security.AuthProvider

class DangoTypeConverters {
    @TypeConverter
    fun fromAuthProvider(provider: AuthProvider?): String? = provider?.name

    @TypeConverter
    fun toAuthProvider(value: String?): AuthProvider? = value?.let { AuthProvider.valueOf(it) }

    @TypeConverter
    fun fromWatchStatus(status: UnifiedWatchStatus): String = status.name

    @TypeConverter
    fun toWatchStatus(value: String): UnifiedWatchStatus = UnifiedWatchStatus.valueOf(value)

    @TypeConverter
    fun fromMediaTypeKind(kind: MediaTypeKind): String = kind.name

    @TypeConverter
    fun toMediaTypeKind(value: String): MediaTypeKind = MediaTypeKind.valueOf(value)
}
