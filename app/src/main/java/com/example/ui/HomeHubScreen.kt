package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Garage
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.SportsMotorsports
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audio.SoundEngine
import com.example.ui.tabs.GarageTab
import com.example.ui.tabs.MultiplayerTab
import com.example.ui.tabs.RaceTab
import com.example.ui.tabs.RanksTab
import com.example.ui.theme.ApexOrange
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.IceCyan
import com.example.ui.theme.NitroGold
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private data class HubTab(val label: String, val icon: ImageVector, val tag: String)

@Composable
fun HomeHubScreen(
    viewModel: GameViewModel,
    soundEngine: SoundEngine,
    onSignOut: () -> Unit
) {
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val mapProgress by viewModel.mapProgress.collectAsStateWithLifecycle()
    val bikeUpgrades by viewModel.bikeUpgrades.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val selectedMapForBrowse by viewModel.selectedMapForBrowse.collectAsStateWithLifecycle()
    val openRooms by viewModel.openRooms.collectAsStateWithLifecycle()
    val activeRoom by viewModel.activeRoom.collectAsStateWithLifecycle()
    val lbEntries by viewModel.leaderboardEntries.collectAsStateWithLifecycle()
    val lbMap by viewModel.selectedLeaderboardMap.collectAsStateWithLifecycle()
    val banner by viewModel.bannerMessage.collectAsStateWithLifecycle()

    var bgmEnabled by remember { mutableStateOf(soundEngine.bgmEnabled) }
    var sfxEnabled by remember { mutableStateOf(soundEngine.sfxEnabled) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(banner) {
        banner?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearBanner()
        }
    }

    val tabs = remember {
        listOf(
            HubTab("RACE", Icons.Filled.SportsMotorsports, "tab_race"),
            HubTab("GARAGE", Icons.Filled.Garage, "tab_garage"),
            HubTab("MULTI", Icons.Filled.Public, "tab_multiplayer"),
            HubTab("RANKS", Icons.Filled.EmojiEvents, "tab_ranks")
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(ObsidianVoid)) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = ObsidianVoid,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CarbonSurface)
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("APEX MOTO 3D", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                        Text(
                            text = profile?.displayName ?: "LOADING...",
                            style = MaterialTheme.typography.labelSmall,
                            color = IceCyan
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(CarbonElevated)
                                .border(1.dp, NitroGold.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Filled.MonetizationOn, contentDescription = "Coins", tint = NitroGold, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("${profile?.coins ?: 0}", style = MaterialTheme.typography.labelMedium, color = NitroGold)
                        }
                        IconButton(
                            onClick = {
                                val next = !(bgmEnabled || sfxEnabled)
                                bgmEnabled = next
                                sfxEnabled = next
                                soundEngine.bgmEnabled = next
                                soundEngine.sfxEnabled = next
                            },
                            modifier = Modifier.background(CarbonElevated, CircleShape).testTag("header_audio_toggle")
                        ) {
                            Icon(
                                imageVector = if (bgmEnabled || sfxEnabled) Icons.Filled.VolumeUp else Icons.Filled.VolumeOff,
                                contentDescription = "Toggle music & sound",
                                tint = TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(containerColor = CarbonSurface, tonalElevation = 0.dp) {
                        tabs.forEachIndexed { idx, tab ->
                            NavigationBarItem(
                                selected = selectedTab == idx,
                                onClick = {
                                    soundEngine.triggerClick()
                                    viewModel.selectTab(idx)
                                },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = ObsidianVoid,
                                    selectedTextColor = ApexOrange,
                                    indicatorColor = ApexOrange,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextMuted
                                ),
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                if (useRail) {
                    NavigationRail(
                        containerColor = CarbonSurface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(Modifier.weight(1f))
                        tabs.forEachIndexed { idx, tab ->
                            NavigationRailItem(
                                selected = selectedTab == idx,
                                onClick = {
                                    soundEngine.triggerClick()
                                    viewModel.selectTab(idx)
                                },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                        Spacer(Modifier.weight(1f))
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    // Touch mapProgress & bikeUpgrades to ensure recomposition on updates
                    val _mp = mapProgress.size
                    val _bu = bikeUpgrades.size
                    when (selectedTab) {
                        0 -> RaceTab(
                            highestUnlockedMap = (profile?.highestUnlockedMap ?: 1L).toInt().coerceIn(1, 10),
                            selectedMapIndex = selectedMapForBrowse,
                            levelCompletedForMap = { viewModel.highestLevelDoneFor(it) },
                            starsForMap = { viewModel.starsFor(it) },
                            onSelectMap = { viewModel.selectBrowseMap(it) },
                            onLaunchLevel = { mapIdx, lvl -> viewModel.launchSoloRace(mapIdx, lvl) },
                            onUiClick = { soundEngine.triggerClick() }
                        )
                        1 -> GarageTab(
                            equippedBikeId = profile?.selectedBikeId ?: "valkyrie_600",
                            unlockedBikeIds = profile?.unlockedBikeIds ?: listOf("valkyrie_600"),
                            coins = profile?.coins ?: 0L,
                            graphicsQuality = profile?.graphicsQuality ?: "ULTRA",
                            upgradeStateFor = { viewModel.upgradeStateFor(it) },
                            onEquipOrBuy = { id ->
                                viewModel.equipOrBuyBike(id) { soundEngine.triggerUpgrade() }
                            },
                            onUpgrade = { id, stat ->
                                viewModel.upgradeStat(id, stat) { soundEngine.triggerUpgrade() }
                            },
                            onSelectPaint = { id, paintIdx -> viewModel.selectPaint(id, paintIdx) },
                            onUiClick = { soundEngine.triggerClick() }
                        )
                        2 -> MultiplayerTab(
                            currentUserId = viewModel.currentUserId,
                            activeRoom = activeRoom,
                            openRooms = openRooms,
                            onCreateRoom = { m, l -> viewModel.createMultiplayerRoom(m, l) },
                            onJoinRoom = { c -> viewModel.joinMultiplayerRoom(c) },
                            onStartRoom = { viewModel.hostStartMultiplayerRace() },
                            onLeaveRoom = { viewModel.leaveMultiplayerRoom() },
                            onUiClick = { soundEngine.triggerClick() }
                        )
                        3 -> RanksTab(
                            profile = profile,
                            selectedMapIndex = lbMap,
                            entries = lbEntries,
                            bgmEnabled = bgmEnabled,
                            sfxEnabled = sfxEnabled,
                            onSelectMap = { viewModel.loadLeaderboard(it) },
                            onToggleBgm = {
                                bgmEnabled = it
                                soundEngine.bgmEnabled = it
                            },
                            onToggleSfx = {
                                sfxEnabled = it
                                soundEngine.sfxEnabled = it
                            },
                            onChangeControlMode = { mode -> viewModel.updateSettings(controlMode = mode) },
                            onChangeGraphicsQuality = { q -> viewModel.updateSettings(graphicsQuality = q) },
                            onSignOut = onSignOut,
                            onUiClick = { soundEngine.triggerClick() }
                        )
                    }
                    // Suppress unused warnings cleanly
                    if (_mp < 0 && _bu < 0) Unit
                }
            }
        }
    }
}
