package com.example.data

import com.example.game.GameCatalog
import com.example.game.UpgradeStat
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlin.random.Random

class GameRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("User must be signed in with Google.")

    private fun handleStreamError(error: Throwable, op: OperationType, path: String, expectedUid: String?) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val ex = firestoreError ?: (error as? Exception)
        if (ex != null && (expectedUid == null || auth.currentUser?.uid == expectedUid)) {
            handleFirestoreError(ex, op, path)
        }
        throw error
    }

    // ------------------------------------------------------------------------
    // USER PROFILE
    // ------------------------------------------------------------------------
    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snap -> snap.toObject(UserProfile::class.java, ServerTimestampBehavior.ESTIMATE) }
                .catch { e -> handleStreamError(e, OperationType.GET, path, userId) }
        )
    }

    suspend fun ensureProfileInitialized(fallbackName: String): Result<Unit> {
        var docPath = "users/unknown"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
            docPath = ref.path
            val snap = ref.get().await()
            if (!snap.exists()) {
                val safeName = fallbackName.trim().take(24).ifBlank { "APEX_${uid.take(4).uppercase()}" }
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to safeName,
                        "coins" to 2500L,
                        "selectedBikeId" to "valkyrie_600",
                        "unlockedBikeIds" to listOf("valkyrie_600"),
                        "highestUnlockedMap" to 1L,
                        "totalWins" to 0L,
                        "totalRaces" to 0L,
                        "bestTopSpeedKmh" to 0L,
                        "controlMode" to "BUTTONS",
                        "graphicsQuality" to "ULTRA",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            // Ensure starter bike upgrade doc exists
            val bikeRef = ref.collection("bikes").document("valkyrie_600")
            if (!bikeRef.get().await().exists()) {
                bikeRef.set(
                    mapOf(
                        "userId" to uid,
                        "bikeId" to "valkyrie_600",
                        "engineLevel" to 0L,
                        "tiresLevel" to 0L,
                        "aeroLevel" to 0L,
                        "nitroLevel" to 0L,
                        "brakesLevel" to 0L,
                        "paintIndex" to 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateSettings(
        displayName: String? = null,
        controlMode: String? = null,
        graphicsQuality: String? = null,
        selectedBikeId: String? = null
    ): Result<Unit> {
        var docPath = "users/unknown"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
            docPath = ref.path
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            displayName?.trim()?.take(32)?.takeIf { it.isNotEmpty() }?.let { updates["displayName"] = it }
            if (controlMode in listOf("BUTTONS", "DRAG")) updates["controlMode"] = controlMode!!
            if (graphicsQuality in listOf("ULTRA", "HIGH", "BALANCED")) updates["graphicsQuality"] = graphicsQuality!!
            selectedBikeId?.takeIf { it.isNotBlank() }?.let { updates["selectedBikeId"] = it }
            ref.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    // ------------------------------------------------------------------------
    // BIKES, UPGRADES & PAINTS
    // ------------------------------------------------------------------------
    fun observeBikeUpgrades(userId: String): Flow<List<BikeUpgradeDoc>> = flow {
        val path = "users/$userId/bikes"
        emitAll(
            db.collection("users").document(userId).collection("bikes")
                .snapshots()
                .map { snap -> snap.toObjects(BikeUpgradeDoc::class.java, ServerTimestampBehavior.ESTIMATE) }
                .catch { e -> handleStreamError(e, OperationType.LIST, path, userId) }
        )
    }

    suspend fun purchaseBike(profile: UserProfile, bikeId: String, price: Int): Result<Unit> {
        var docPath = "users/unknown"
        return try {
            val uid = requireUserId()
            check(profile.coins >= price) { "Insufficient coins" }
            val userRef = db.collection("users").document(uid)
            docPath = userRef.path
            val updatedUnlocked = (profile.unlockedBikeIds + bikeId).distinct().take(20)
            val batch = db.batch()
            batch.update(
                userRef,
                mapOf(
                    "coins" to (profile.coins - price).coerceAtLeast(0L),
                    "selectedBikeId" to bikeId,
                    "unlockedBikeIds" to updatedUnlocked,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val spec = GameCatalog.bikeById(bikeId)
            val bikeRef = userRef.collection("bikes").document(bikeId)
            batch.set(
                bikeRef,
                mapOf(
                    "userId" to uid,
                    "bikeId" to bikeId,
                    "engineLevel" to 0L,
                    "tiresLevel" to 0L,
                    "aeroLevel" to 0L,
                    "nitroLevel" to 0L,
                    "brakesLevel" to 0L,
                    "paintIndex" to spec.defaultPaintIndex.toLong(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun upgradeBikeStat(
        profile: UserProfile,
        bikeId: String,
        currentDoc: BikeUpgradeDoc?,
        stat: UpgradeStat,
        cost: Int
    ): Result<Unit> {
        var docPath = "users/unknown/bikes/$bikeId"
        return try {
            val uid = requireUserId()
            check(profile.coins >= cost) { "Insufficient coins" }
            val fieldName = when (stat) {
                UpgradeStat.ENGINE -> "engineLevel"
                UpgradeStat.TIRES -> "tiresLevel"
                UpgradeStat.AERO -> "aeroLevel"
                UpgradeStat.NITRO -> "nitroLevel"
                UpgradeStat.BRAKES -> "brakesLevel"
            }
            val currentLvl = when (stat) {
                UpgradeStat.ENGINE -> currentDoc?.engineLevel ?: 0L
                UpgradeStat.TIRES -> currentDoc?.tiresLevel ?: 0L
                UpgradeStat.AERO -> currentDoc?.aeroLevel ?: 0L
                UpgradeStat.NITRO -> currentDoc?.nitroLevel ?: 0L
                UpgradeStat.BRAKES -> currentDoc?.brakesLevel ?: 0L
            }
            check(currentLvl < 5L) { "Stat already maxed" }
            val userRef = db.collection("users").document(uid)
            val bikeRef = userRef.collection("bikes").document(bikeId)
            docPath = bikeRef.path
            val batch = db.batch()
            batch.update(
                userRef,
                mapOf(
                    "coins" to (profile.coins - cost).coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            if (currentDoc == null) {
                batch.set(
                    bikeRef,
                    mapOf(
                        "userId" to uid,
                        "bikeId" to bikeId,
                        "engineLevel" to if (stat == UpgradeStat.ENGINE) 1L else 0L,
                        "tiresLevel" to if (stat == UpgradeStat.TIRES) 1L else 0L,
                        "aeroLevel" to if (stat == UpgradeStat.AERO) 1L else 0L,
                        "nitroLevel" to if (stat == UpgradeStat.NITRO) 1L else 0L,
                        "brakesLevel" to if (stat == UpgradeStat.BRAKES) 1L else 0L,
                        "paintIndex" to GameCatalog.bikeById(bikeId).defaultPaintIndex.toLong(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.update(
                    bikeRef,
                    mapOf(
                        fieldName to (currentLvl + 1L).coerceAtMost(5L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun selectBikePaint(bikeId: String, currentDoc: BikeUpgradeDoc?, paintIndex: Int): Result<Unit> {
        var docPath = "users/unknown/bikes/$bikeId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("bikes").document(bikeId)
            docPath = ref.path
            val safePaint = paintIndex.coerceIn(0, 7).toLong()
            if (currentDoc == null) {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "bikeId" to bikeId,
                        "engineLevel" to 0L,
                        "tiresLevel" to 0L,
                        "aeroLevel" to 0L,
                        "nitroLevel" to 0L,
                        "brakesLevel" to 0L,
                        "paintIndex" to safePaint,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.update(
                    mapOf(
                        "paintIndex" to safePaint,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    // ------------------------------------------------------------------------
    // MAP & 1000-LEVEL PROGRESSION + LEADERBOARD
    // ------------------------------------------------------------------------
    fun observeMapProgress(userId: String): Flow<List<MapProgressDoc>> = flow {
        val path = "users/$userId/mapProgress"
        emitAll(
            db.collection("users").document(userId).collection("mapProgress")
                .snapshots()
                .map { snap -> snap.toObjects(MapProgressDoc::class.java, ServerTimestampBehavior.ESTIMATE) }
                .catch { e -> handleStreamError(e, OperationType.LIST, path, userId) }
        )
    }

    suspend fun recordRaceResult(
        profile: UserProfile,
        mapIndex: Int,
        levelNumber: Int,
        won: Boolean,
        coinsEarned: Int,
        starsEarned: Int,
        topSpeedKmh: Int,
        finishTimeMs: Long
    ): Result<Unit> {
        var docPath = "users/unknown"
        return try {
            val uid = requireUserId()
            val userRef = db.collection("users").document(uid)
            docPath = userRef.path
            val progRef = userRef.collection("mapProgress").document("map_$mapIndex")
            val existingProg = progRef.get().await().toObject(MapProgressDoc::class.java)
            val newHighestLevel = maxOf(existingProg?.highestLevelCompleted ?: 0L, levelNumber.toLong()).coerceAtMost(100L)
            val newStars = ((existingProg?.starsTotal ?: 0L) + starsEarned.toLong()).coerceAtMost(300L)
            val newBestTime = if (existingProg == null || existingProg.bestTimeMs == 0L) finishTimeMs else minOf(existingProg.bestTimeMs, finishTimeMs)

            // Unlock next map when level 100 is completed on current highest unlocked map!
            val nextUnlockedMap = if (newHighestLevel >= 100L && mapIndex + 2 <= 10) {
                maxOf(profile.highestUnlockedMap, (mapIndex + 2).toLong())
            } else profile.highestUnlockedMap

            val batch = db.batch()
            batch.update(
                userRef,
                mapOf(
                    "coins" to (profile.coins + coinsEarned.toLong()).coerceAtMost(10_000_000L),
                    "totalWins" to (profile.totalWins + if (won) 1L else 0L),
                    "totalRaces" to (profile.totalRaces + 1L),
                    "bestTopSpeedKmh" to maxOf(profile.bestTopSpeedKmh, topSpeedKmh.toLong()).coerceAtMost(600L),
                    "highestUnlockedMap" to nextUnlockedMap.coerceIn(1L, 10L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            if (existingProg == null) {
                batch.set(
                    progRef,
                    mapOf(
                        "userId" to uid,
                        "mapIndex" to mapIndex.toLong(),
                        "highestLevelCompleted" to newHighestLevel,
                        "starsTotal" to newStars,
                        "bestTimeMs" to newBestTime.coerceIn(0L, 3_600_000L),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.update(
                    progRef,
                    mapOf(
                        "highestLevelCompleted" to newHighestLevel,
                        "starsTotal" to newStars,
                        "bestTimeMs" to newBestTime.coerceIn(0L, 3_600_000L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()

            // Update public global leaderboard entry keyed by {uid}_{mapIndex}
            val lbRef = db.collection("leaderboard").document("${uid}_$mapIndex")
            val existingLb = lbRef.get().await().toObject(LeaderboardEntryDoc::class.java)
            val safeTime = finishTimeMs.coerceIn(1000L, 3_600_000L)
            if (existingLb == null) {
                lbRef.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to profile.displayName.take(32).ifBlank { "RIDER" },
                        "mapIndex" to mapIndex.toLong(),
                        "bikeId" to profile.selectedBikeId,
                        "bestTimeMs" to safeTime,
                        "topSpeedKmh" to topSpeedKmh.toLong().coerceIn(0L, 600L),
                        "wins" to if (won) 1L else 0L,
                        "publicEntry" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                lbRef.update(
                    mapOf(
                        "displayName" to profile.displayName.take(32).ifBlank { "RIDER" },
                        "bikeId" to profile.selectedBikeId,
                        "bestTimeMs" to minOf(existingLb.bestTimeMs, safeTime),
                        "topSpeedKmh" to maxOf(existingLb.topSpeedKmh, topSpeedKmh.toLong().coerceIn(0L, 600L)),
                        "wins" to (existingLb.wins + if (won) 1L else 0L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    fun observeLeaderboard(mapIndex: Int): Flow<List<LeaderboardEntryDoc>> = flow {
        val path = "leaderboard"
        emitAll(
            db.collection("leaderboard")
                .whereEqualTo("publicEntry", true)
                .limit(50)
                .snapshots()
                .map { snap ->
                    snap.toObjects(LeaderboardEntryDoc::class.java, ServerTimestampBehavior.ESTIMATE)
                        .filter { it.mapIndex.toInt() == mapIndex }
                        .sortedBy { it.bestTimeMs }
                }
                .catch { e -> handleStreamError(e, OperationType.LIST, path, null) }
        )
    }

    // ------------------------------------------------------------------------
    // GLOBAL MULTIPLAYER ROOMS & LIVE TELEMETRY
    // ------------------------------------------------------------------------
    fun observeOpenRooms(): Flow<List<MultiplayerRoomDoc>> = flow {
        val path = "multiplayerRooms"
        emitAll(
            db.collection("multiplayerRooms")
                .whereEqualTo("status", "WAITING")
                .limit(20)
                .snapshots()
                .map { snap -> snap.toObjects(MultiplayerRoomDoc::class.java, ServerTimestampBehavior.ESTIMATE) }
                .catch { e -> handleStreamError(e, OperationType.LIST, path, null) }
        )
    }

    fun observeRoom(roomCode: String): Flow<MultiplayerRoomDoc?> = flow {
        val path = "multiplayerRooms/$roomCode"
        emitAll(
            db.collection("multiplayerRooms").document(roomCode)
                .snapshots()
                .map { snap -> snap.toObject(MultiplayerRoomDoc::class.java, ServerTimestampBehavior.ESTIMATE) }
                .catch { e -> handleStreamError(e, OperationType.GET, path, null) }
        )
    }

    fun observeRacerTelemetry(roomCode: String, racerUid: String): Flow<RacerTelemetryDoc?> = flow {
        val path = "multiplayerRooms/$roomCode/racers/$racerUid"
        emitAll(
            db.collection("multiplayerRooms").document(roomCode)
                .collection("racers").document(racerUid)
                .snapshots()
                .map { snap -> snap.toObject(RacerTelemetryDoc::class.java, ServerTimestampBehavior.ESTIMATE) }
                .catch { e -> handleStreamError(e, OperationType.GET, path, null) }
        )
    }

    private fun generateRoomCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return (1..6).map { chars[Random.nextInt(chars.length)] }.joinToString("")
    }

    suspend fun createRoom(hostName: String, mapIndex: Int, levelNumber: Int): Result<String> {
        var docPath = "multiplayerRooms"
        return try {
            val uid = requireUserId()
            val code = generateRoomCode()
            val ref = db.collection("multiplayerRooms").document(code)
            docPath = ref.path
            ref.set(
                mapOf(
                    "hostId" to uid,
                    "hostName" to hostName.take(32).ifBlank { "RIDER" },
                    "roomCode" to code,
                    "mapIndex" to mapIndex.coerceIn(0, 9).toLong(),
                    "levelNumber" to levelNumber.coerceIn(1, 100).toLong(),
                    "status" to "WAITING",
                    "participantUids" to listOf(uid),
                    "maxPlayers" to 4L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun joinRoomByCode(roomCodeRaw: String): Result<String> {
        val code = roomCodeRaw.trim().uppercase()
        var docPath = "multiplayerRooms/$code"
        return try {
            val uid = requireUserId()
            require(code.matches(Regex("^[A-Z0-9]{6}$"))) { "Room code must be 6 letters/digits" }
            val ref = db.collection("multiplayerRooms").document(code)
            docPath = ref.path
            val room = ref.get().await().toObject(MultiplayerRoomDoc::class.java)
                ?: error("Room $code not found")
            if (uid !in room.participantUids) {
                check(room.status == "WAITING") { "Race already started" }
                check(room.participantUids.size < room.maxPlayers.toInt()) { "Room is full" }
                ref.update(
                    mapOf(
                        "participantUids" to (room.participantUids + uid),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun startRoomRace(roomCode: String): Result<Unit> {
        val docPath = "multiplayerRooms/$roomCode"
        return try {
            requireUserId()
            db.document(docPath).update(
                mapOf(
                    "status" to "RACING",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun finishRoomRace(roomCode: String, winnerUid: String, winnerName: String): Result<Unit> {
        val docPath = "multiplayerRooms/$roomCode"
        return try {
            requireUserId()
            db.document(docPath).update(
                mapOf(
                    "status" to "FINISHED",
                    "winnerUid" to winnerUid,
                    "winnerName" to winnerName.take(32).ifBlank { "RIDER" },
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun publishTelemetry(
        roomCode: String,
        displayName: String,
        bikeId: String,
        paintIndex: Int,
        progress: Float,
        lateral: Float,
        speedKmh: Float,
        leanDeg: Float,
        nitroActive: Boolean,
        finished: Boolean,
        finishTimeMs: Long,
        existsAlready: Boolean
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val docPath = "multiplayerRooms/$roomCode/racers/$uid"
        return try {
            val ref = db.document(docPath)
            if (!existsAlready) {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to displayName.take(32).ifBlank { "RIDER" },
                        "bikeId" to bikeId,
                        "paintIndex" to paintIndex.coerceIn(0, 7).toLong(),
                        "trackProgress" to progress.toDouble().coerceIn(0.0, 100000.0),
                        "lateralOffset" to lateral.toDouble().coerceIn(-15.0, 15.0),
                        "speedKmh" to speedKmh.toDouble().coerceIn(0.0, 600.0),
                        "leanAngle" to leanDeg.toDouble().coerceIn(-65.0, 65.0),
                        "nitroActive" to nitroActive,
                        "finished" to finished,
                        "finishTimeMs" to finishTimeMs.coerceIn(0L, 3_600_000L),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.update(
                    mapOf(
                        "displayName" to displayName.take(32).ifBlank { "RIDER" },
                        "bikeId" to bikeId,
                        "paintIndex" to paintIndex.coerceIn(0, 7).toLong(),
                        "trackProgress" to progress.toDouble().coerceIn(0.0, 100000.0),
                        "lateralOffset" to lateral.toDouble().coerceIn(-15.0, 15.0),
                        "speedKmh" to speedKmh.toDouble().coerceIn(0.0, 600.0),
                        "leanAngle" to leanDeg.toDouble().coerceIn(-65.0, 65.0),
                        "nitroActive" to nitroActive,
                        "finished" to finished,
                        "finishTimeMs" to finishTimeMs.coerceIn(0L, 3_600_000L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }
}
