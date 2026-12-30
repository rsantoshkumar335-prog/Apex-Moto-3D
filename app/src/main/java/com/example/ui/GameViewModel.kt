package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BikeUpgradeDoc
import com.example.data.GameRepository
import com.example.data.LeaderboardEntryDoc
import com.example.data.MapProgressDoc
import com.example.data.MultiplayerRoomDoc
import com.example.data.RacerTelemetryDoc
import com.example.data.UserProfile
import com.example.game.GameCatalog
import com.example.game.UpgradeStat
import com.example.game.UpgradeState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ActiveRaceConfig(
    val mapIndex: Int,
    val levelNumber: Int,
    val roomCode: String? = null,
    val isMultiplayer: Boolean = false
)

class GameViewModel(
    private val repository: GameRepository,
    val currentUserId: String,
    initialDisplayName: String
) : ViewModel() {

    private companion object {
        const val TAG = "GameViewModel"
        const val STOP_MS = 5000L
    }

    val profile: StateFlow<UserProfile?> = repository.observeProfile(currentUserId)
        .catch { e -> handleFlowError(e, "profile") }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), null)

    val bikeUpgrades: StateFlow<List<BikeUpgradeDoc>> = repository.observeBikeUpgrades(currentUserId)
        .catch { e -> handleFlowError(e, "bikes") }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    val mapProgress: StateFlow<List<MapProgressDoc>> = repository.observeMapProgress(currentUserId)
        .catch { e -> handleFlowError(e, "mapProgress") }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    val openRooms: StateFlow<List<MultiplayerRoomDoc>> = repository.observeOpenRooms()
        .catch { e -> handleFlowError(e, "openRooms") }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    private val _selectedLeaderboardMap = MutableStateFlow(0)
    val selectedLeaderboardMap: StateFlow<Int> = _selectedLeaderboardMap.asStateFlow()

    private val _leaderboardEntries = MutableStateFlow<List<LeaderboardEntryDoc>>(emptyList())
    val leaderboardEntries: StateFlow<List<LeaderboardEntryDoc>> = _leaderboardEntries.asStateFlow()
    private var leaderboardJob: Job? = null

    private val _activeRoom = MutableStateFlow<MultiplayerRoomDoc?>(null)
    val activeRoom: StateFlow<MultiplayerRoomDoc?> = _activeRoom.asStateFlow()
    private var roomJob: Job? = null

    private val _peerTelemetry = MutableStateFlow<Map<String, RacerTelemetryDoc>>(emptyMap())
    val peerTelemetry: StateFlow<Map<String, RacerTelemetryDoc>> = _peerTelemetry.asStateFlow()
    private val peerJobs = HashMap<String, Job>()

    private val _activeRace = MutableStateFlow<ActiveRaceConfig?>(null)
    val activeRace: StateFlow<ActiveRaceConfig?> = _activeRace.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    private val _selectedTab = MutableStateFlow(0)
    val selectedTab: StateFlow<Int> = _selectedTab.asStateFlow()

    private val _selectedMapForBrowse = MutableStateFlow(0)
    val selectedMapForBrowse: StateFlow<Int> = _selectedMapForBrowse.asStateFlow()

    private var telemetryDocCreated = false

    init {
        viewModelScope.launch {
            repository.ensureProfileInitialized(initialDisplayName)
                .onFailure { _bannerMessage.value = "Could not sync cloud profile. Check connection." }
        }
        loadLeaderboard(0)
    }

    private fun handleFlowError(error: Throwable, label: String) {
        val fsErr = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsErr == null && error is CancellationException) throw error
        Log.w(TAG, "Stream error ($label)", fsErr ?: error)
        _bannerMessage.value = (fsErr ?: error).localizedMessage ?: "Cloud sync interrupted"
    }

    fun clearBanner() { _bannerMessage.value = null }
    fun selectTab(index: Int) { _selectedTab.value = index.coerceIn(0, 3) }
    fun selectBrowseMap(mapIndex: Int) { _selectedMapForBrowse.value = mapIndex.coerceIn(0, GameCatalog.TOTAL_MAPS - 1) }

    fun upgradeStateFor(bikeId: String): UpgradeState {
        val doc = bikeUpgrades.value.firstOrNull { it.bikeId == bikeId }
        val spec = GameCatalog.bikeById(bikeId)
        return UpgradeState(
            engineLevel = (doc?.engineLevel ?: 0L).toInt().coerceIn(0, 5),
            tiresLevel = (doc?.tiresLevel ?: 0L).toInt().coerceIn(0, 5),
            aeroLevel = (doc?.aeroLevel ?: 0L).toInt().coerceIn(0, 5),
            nitroLevel = (doc?.nitroLevel ?: 0L).toInt().coerceIn(0, 5),
            brakesLevel = (doc?.brakesLevel ?: 0L).toInt().coerceIn(0, 5),
            paintIndex = (doc?.paintIndex ?: spec.defaultPaintIndex.toLong()).toInt().coerceIn(0, 7)
        )
    }

    fun highestLevelDoneFor(mapIndex: Int): Int =
        (mapProgress.value.firstOrNull { it.mapIndex.toInt() == mapIndex }?.highestLevelCompleted ?: 0L).toInt()

    fun starsFor(mapIndex: Int): Int =
        (mapProgress.value.firstOrNull { it.mapIndex.toInt() == mapIndex }?.starsTotal ?: 0L).toInt()

    // Launch solo race
    fun launchSoloRace(mapIndex: Int, levelNumber: Int) {
        telemetryDocCreated = false
        _activeRace.value = ActiveRaceConfig(
            mapIndex = mapIndex.coerceIn(0, GameCatalog.TOTAL_MAPS - 1),
            levelNumber = levelNumber.coerceIn(1, GameCatalog.LEVELS_PER_MAP),
            isMultiplayer = false
        )
    }

    fun exitRace() {
        _activeRace.value = null
        clearPeerListeners()
    }

    // Garage actions
    fun equipOrBuyBike(bikeId: String, onSuccess: () -> Unit = {}) {
        val prof = profile.value ?: return
        val spec = GameCatalog.bikeById(bikeId)
        viewModelScope.launch {
            val result = if (bikeId in prof.unlockedBikeIds) {
                repository.updateSettings(selectedBikeId = bikeId)
            } else {
                if (prof.coins < spec.price) {
                    _bannerMessage.value = "Need ${spec.price - prof.coins} more coins to unlock ${spec.name}"
                    return@launch
                }
                repository.purchaseBike(prof, bikeId, spec.price)
            }
            result.onSuccess { onSuccess() }
                .onFailure { _bannerMessage.value = it.localizedMessage ?: "Bike action failed" }
        }
    }

    fun upgradeStat(bikeId: String, stat: UpgradeStat, onSuccess: () -> Unit = {}) {
        val prof = profile.value ?: return
        if (bikeId !in prof.unlockedBikeIds) {
            _bannerMessage.value = "Unlock this bike first"
            return
        }
        val doc = bikeUpgrades.value.firstOrNull { it.bikeId == bikeId }
        val state = upgradeStateFor(bikeId)
        val cost = state.nextCost(stat, GameCatalog.bikeById(bikeId).price)
        if (cost <= 0) return
        if (prof.coins < cost) {
            _bannerMessage.value = "Need ${cost - prof.coins} more coins"
            return
        }
        viewModelScope.launch {
            repository.upgradeBikeStat(prof, bikeId, doc, stat, cost)
                .onSuccess { onSuccess() }
                .onFailure { _bannerMessage.value = it.localizedMessage ?: "Upgrade failed" }
        }
    }

    fun selectPaint(bikeId: String, paintIndex: Int) {
        val doc = bikeUpgrades.value.firstOrNull { it.bikeId == bikeId }
        viewModelScope.launch {
            repository.selectBikePaint(bikeId, doc, paintIndex)
                .onFailure { _bannerMessage.value = it.localizedMessage ?: "Paint update failed" }
        }
    }

    fun updateSettings(
        displayName: String? = null,
        controlMode: String? = null,
        graphicsQuality: String? = null
    ) {
        viewModelScope.launch {
            repository.updateSettings(displayName, controlMode, graphicsQuality)
                .onSuccess { _bannerMessage.value = "Settings saved" }
                .onFailure { _bannerMessage.value = it.localizedMessage ?: "Failed to save settings" }
        }
    }

    fun recordFinish(
        mapIndex: Int,
        levelNumber: Int,
        position: Int,
        coinsEarned: Int,
        starsEarned: Int,
        topSpeedKmh: Int,
        finishTimeMs: Long,
        roomCode: String?
    ) {
        val prof = profile.value ?: return
        viewModelScope.launch {
            repository.recordRaceResult(
                profile = prof,
                mapIndex = mapIndex,
                levelNumber = levelNumber,
                won = position == 1,
                coinsEarned = coinsEarned,
                starsEarned = starsEarned,
                topSpeedKmh = topSpeedKmh,
                finishTimeMs = finishTimeMs
            )
            if (!roomCode.isNullOrBlank() && position == 1) {
                repository.finishRoomRace(roomCode, currentUserId, prof.displayName)
            }
        }
    }

    // Leaderboard
    fun loadLeaderboard(mapIndex: Int) {
        _selectedLeaderboardMap.value = mapIndex
        leaderboardJob?.cancel()
        leaderboardJob = viewModelScope.launch {
            repository.observeLeaderboard(mapIndex)
                .catch { e -> handleFlowError(e, "leaderboard") }
                .collect { entries -> _leaderboardEntries.value = entries }
        }
    }

    // Global Multiplayer Rooms
    fun createMultiplayerRoom(mapIndex: Int, levelNumber: Int) {
        val name = profile.value?.displayName ?: "RIDER"
        viewModelScope.launch {
            repository.createRoom(name, mapIndex, levelNumber)
                .onSuccess { code -> subscribeToRoom(code) }
                .onFailure { _bannerMessage.value = it.localizedMessage ?: "Could not create room" }
        }
    }

    fun joinMultiplayerRoom(codeRaw: String) {
        viewModelScope.launch {
            repository.joinRoomByCode(codeRaw)
                .onSuccess { code -> subscribeToRoom(code) }
                .onFailure { _bannerMessage.value = it.localizedMessage ?: "Could not join room" }
        }
    }

    fun leaveMultiplayerRoom() {
        roomJob?.cancel()
        roomJob = null
        clearPeerListeners()
        _activeRoom.value = null
    }

    fun hostStartMultiplayerRace() {
        val code = _activeRoom.value?.roomCode ?: return
        viewModelScope.launch {
            repository.startRoomRace(code)
                .onFailure { _bannerMessage.value = it.localizedMessage ?: "Could not start race" }
        }
    }

    private fun subscribeToRoom(roomCode: String) {
        roomJob?.cancel()
        telemetryDocCreated = false
        roomJob = viewModelScope.launch {
            repository.observeRoom(roomCode)
                .catch { e -> handleFlowError(e, "room") }
                .collect { room ->
                    _activeRoom.value = room
                    if (room != null) {
                        syncPeerTelemetryListeners(roomCode, room.participantUids)
                        if (room.status == "RACING" && _activeRace.value == null) {
                            _activeRace.value = ActiveRaceConfig(
                                mapIndex = room.mapIndex.toInt(),
                                levelNumber = room.levelNumber.toInt(),
                                roomCode = roomCode,
                                isMultiplayer = true
                            )
                        }
                    }
                }
        }
    }

    private fun syncPeerTelemetryListeners(roomCode: String, participantUids: List<String>) {
        val peers = participantUids.filter { it != currentUserId }
        val toRemove = peerJobs.keys.filter { it !in peers }
        for (uid in toRemove) {
            peerJobs.remove(uid)?.cancel()
        }
        for (peerUid in peers) {
            if (peerJobs.containsKey(peerUid)) continue
            peerJobs[peerUid] = viewModelScope.launch {
                repository.observeRacerTelemetry(roomCode, peerUid)
                    .catch { e -> handleFlowError(e, "peer_$peerUid") }
                    .collect { doc ->
                        if (doc != null) {
                            _peerTelemetry.value = _peerTelemetry.value + (peerUid to doc)
                        }
                    }
            }
        }
    }

    private fun clearPeerListeners() {
        peerJobs.values.forEach { it.cancel() }
        peerJobs.clear()
        _peerTelemetry.value = emptyMap()
    }

    fun publishLocalTelemetry(
        roomCode: String,
        progress: Float,
        lateral: Float,
        speedKmh: Float,
        leanDeg: Float,
        nitroActive: Boolean,
        finished: Boolean,
        finishTimeMs: Long
    ) {
        val prof = profile.value ?: return
        val bikeId = prof.selectedBikeId
        val paintIdx = upgradeStateFor(bikeId).paintIndex
        val exists = telemetryDocCreated
        viewModelScope.launch {
            repository.publishTelemetry(
                roomCode = roomCode,
                displayName = prof.displayName,
                bikeId = bikeId,
                paintIndex = paintIdx,
                progress = progress,
                lateral = lateral,
                speedKmh = speedKmh,
                leanDeg = leanDeg,
                nitroActive = nitroActive,
                finished = finished,
                finishTimeMs = finishTimeMs,
                existsAlready = exists
            ).onSuccess {
                telemetryDocCreated = true
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        roomJob?.cancel()
        leaderboardJob?.cancel()
        clearPeerListeners()
    }
}
