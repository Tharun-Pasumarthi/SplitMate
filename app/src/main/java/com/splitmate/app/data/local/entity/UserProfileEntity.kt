package com.splitmate.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "user_profile")
data class UserProfileEntity(
    @PrimaryKey
    val id: Long = 1L,
    val displayName: String = "You",
    val upiId: String = "",
    val upiRequestsEnabled: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis()
)
