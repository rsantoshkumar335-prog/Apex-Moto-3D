package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "RIDER",
    val coins: Long = 2500L,
    val selectedBikeId: String = "valkyrie_600",
    val unlockedBikeIds: List<String> = listOf("valkyrie_600"),
    val highestUnlockedMap: Long = 1L,
    val totalWins: Long = 0L,
    val totalRaces: Long = 0L,
    val bestTopSpeedKmh: Long = 0L,
    val controlMode: String = "BUTTONS",
    val graphicsQuality: String = "ULTRA",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class BikeUpgradeDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val bikeId: String = "valkyrie_600",
    val engineLevel: Long = 0L,
    val tiresLevel: Long = 0L,
    val aeroLevel: Long = 0L,
    val nitroLevel: Long = 0L,
    val brakesLevel: Long = 0L,
    val paintIndex: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MapProgressDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val mapIndex: Long = 0L,
    val highestLevelCompleted: Long = 0L,
    val starsTotal: Long = 0L,
    val bestTimeMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MultiplayerRoomDoc(
    @DocumentId val id: String = "",
    val hostId: String = "",
    val hostName: String = "",
    val roomCode: String = "",
    val mapIndex: Long = 0L,
    val levelNumber: Long = 1L,
    val status: String = "WAITING",
    val participantUids: List<String> = emptyList(),
    val maxPlayers: Long = 4L,
    val winnerUid: String? = null,
    val winnerName: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RacerTelemetryDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val bikeId: String = "valkyrie_600",
    val paintIndex: Long = 0L,
    val trackProgress: Double = 0.0,
    val lateralOffset: Double = 0.0,
    val speedKmh: Double = 0.0,
    val leanAngle: Double = 0.0,
    val nitroActive: Boolean = false,
    val finished: Boolean = false,
    val finishTimeMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LeaderboardEntryDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val mapIndex: Long = 0L,
    val bikeId: String = "valkyrie_600",
    val bestTimeMs: Long = 0L,
    val topSpeedKmh: Long = 0L,
    val wins: Long = 0L,
    val publicEntry: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
