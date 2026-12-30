package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.audio.SoundEngine
import com.example.data.GameRepository
import com.example.data.signOutUser
import com.example.game.GameCatalog
import com.example.game.UpgradeState
import com.example.ui.ActiveRaceConfig
import com.example.ui.AuthScreen
import com.example.ui.GameViewModel
import com.example.ui.HomeHubScreen
import com.example.ui.RaceScreen
import com.example.ui.theme.ApexMotoTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    private val soundEngine = SoundEngine()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ApexMotoTheme {
                ApexMotoApp(soundEngine = soundEngine)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        soundEngine.start()
    }

    override fun onPause() {
        super.onPause()
        soundEngine.release()
    }
}

@Composable
private fun ApexMotoApp(soundEngine: SoundEngine) {
    val auth = Firebase.auth
    var currentUser by remember { mutableStateOf(auth.currentUser) }
    var offlineRaceConfig by remember { mutableStateOf<ActiveRaceConfig?>(null) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { a ->
            currentUser = a.currentUser
            if (a.currentUser != null) offlineRaceConfig = null
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    val offlineCfg = offlineRaceConfig
    if (user == null) {
        if (offlineCfg != null) {
            // Pure local offline practice race (zero Firestore, zero ViewModel)
            RaceScreen(
                config = offlineCfg,
                bikeSpec = GameCatalog.bikes.first(),
                upgrades = UpgradeState(),
                playerName = "GUEST RIDER",
                controlMode = "BUTTONS",
                graphicsQuality = "ULTRA",
                peerTelemetry = emptyMap(),
                soundEngine = soundEngine,
                onPublishTelemetry = { _, _, _, _, _, _, _ -> },
                onFinishRecorded = { _, _, _, _, _ -> },
                onNextLevel = { nextMap, nextLvl ->
                    offlineRaceConfig = ActiveRaceConfig(mapIndex = nextMap, levelNumber = nextLvl, isMultiplayer = false)
                },
                onExit = { offlineRaceConfig = null }
            )
        } else {
            AuthScreen(
                onAuthSuccess = { currentUser = auth.currentUser },
                onPlayOffline = {
                    offlineRaceConfig = ActiveRaceConfig(mapIndex = 0, levelNumber = 1, isMultiplayer = false)
                }
            )
        }
    } else {
        key(user.uid) {
            AuthenticatedGameRoot(
                userId = user.uid,
                userName = user.displayName ?: user.email?.substringBefore("@") ?: "RIDER",
                soundEngine = soundEngine
            )
        }
    }
}

@Composable
private fun AuthenticatedGameRoot(
    userId: String,
    userName: String,
    soundEngine: SoundEngine
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    val viewModel: GameViewModel = viewModel(
        key = userId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val dbId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(dbId)
                GameViewModel(
                    repository = GameRepository(db),
                    currentUserId = userId,
                    initialDisplayName = userName
                )
            }
        }
    )

    val activeRace by viewModel.activeRace.collectAsStateWithLifecycle()
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val peerTelemetry by viewModel.peerTelemetry.collectAsStateWithLifecycle()

    val raceConfig = activeRace
    if (raceConfig != null) {
        val bikeId = profile?.selectedBikeId ?: "valkyrie_600"
        val bikeSpec = GameCatalog.bikeById(bikeId)
        val upgrades = viewModel.upgradeStateFor(bikeId)
        RaceScreen(
            config = raceConfig,
            bikeSpec = bikeSpec,
            upgrades = upgrades,
            playerName = profile?.displayName ?: userName,
            controlMode = profile?.controlMode ?: "BUTTONS",
            graphicsQuality = profile?.graphicsQuality ?: "ULTRA",
            peerTelemetry = peerTelemetry,
            soundEngine = soundEngine,
            onPublishTelemetry = { prog, lat, spd, lean, nitro, fin, finMs ->
                raceConfig.roomCode?.let { code ->
                    viewModel.publishLocalTelemetry(code, prog, lat, spd, lean, nitro, fin, finMs)
                }
            },
            onFinishRecorded = { pos, coins, stars, topSpd, finMs ->
                viewModel.recordFinish(
                    mapIndex = raceConfig.mapIndex,
                    levelNumber = raceConfig.levelNumber,
                    position = pos,
                    coinsEarned = coins,
                    starsEarned = stars,
                    topSpeedKmh = topSpd,
                    finishTimeMs = finMs,
                    roomCode = raceConfig.roomCode
                )
            },
            onNextLevel = { nextMap, nextLvl ->
                viewModel.launchSoloRace(nextMap, nextLvl)
            },
            onExit = {
                viewModel.exitRace()
            }
        )
    } else {
        HomeHubScreen(
            viewModel = viewModel,
            soundEngine = soundEngine,
            onSignOut = {
                signOutUser(credentialManager, scope)
            }
        )
    }
}
