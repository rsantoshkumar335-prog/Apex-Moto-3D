package com.example.ui.tabs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.MultiplayerRoomDoc
import com.example.game.GameCatalog
import com.example.ui.theme.ApexOrange
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.EmeraldReady
import com.example.ui.theme.IceCyan
import com.example.ui.theme.NitroGold
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun MultiplayerTab(
    currentUserId: String,
    activeRoom: MultiplayerRoomDoc?,
    openRooms: List<MultiplayerRoomDoc>,
    onCreateRoom: (mapIndex: Int, levelNumber: Int) -> Unit,
    onJoinRoom: (roomCode: String) -> Unit,
    onStartRoom: () -> Unit,
    onLeaveRoom: () -> Unit,
    onUiClick: () -> Unit
) {
    var joinCode by remember { mutableStateOf("") }
    var hostMapIndex by remember { mutableIntStateOf(0) }
    var hostLevel by remember { mutableIntStateOf(1) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (activeRoom != null) {
            item {
                val isHost = activeRoom.hostId == currentUserId
                val mapBiome = GameCatalog.mapByIndex(activeRoom.mapIndex.toInt())
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(CarbonSurface)
                        .border(1.5.dp, IceCyan, RoundedCornerShape(20.dp))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("LIVE GLOBAL LOBBY", style = MaterialTheme.typography.labelSmall, color = IceCyan)
                            Text(
                                text = activeRoom.roomCode,
                                style = MaterialTheme.typography.displaySmall.copy(letterSpacing = 5.sp),
                                color = NitroGold
                            )
                        }
                        TagChip(activeRoom.status, EmeraldReady)
                    }
                    Text(
                        text = "${mapBiome.name} · Level ${activeRoom.levelNumber}",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "Share code ${activeRoom.roomCode} with friends worldwide to join this live race.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Groups, contentDescription = null, tint = ApexOrange, modifier = Modifier.size(18.dp))
                        Text(
                            text = "${activeRoom.participantUids.size} / ${activeRoom.maxPlayers} RACERS JOINED",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        if (isHost && activeRoom.status == "WAITING") {
                            Button(
                                onClick = {
                                    onUiClick()
                                    onStartRoom()
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ApexOrange, contentColor = ObsidianVoid),
                                modifier = Modifier.weight(1f).height(50.dp).testTag("mp_start_race_button")
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("START RACE", style = MaterialTheme.typography.labelLarge)
                            }
                        } else {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(CarbonElevated)
                            ) {
                                Text("WAITING FOR HOST...", style = MaterialTheme.typography.labelMedium, color = IceCyan)
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                onUiClick()
                                onLeaveRoom()
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(50.dp).testTag("mp_leave_room_button")
                        ) {
                            Text("LEAVE", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                        }
                    }
                }
            }
        } else {
            // CREATE ROOM CARD
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(CarbonSurface)
                        .border(1.dp, CarbonBorder, RoundedCornerShape(20.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Public, contentDescription = null, tint = IceCyan, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("CREATE GLOBAL ROOM", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(GameCatalog.maps) { m ->
                            val sel = m.index == hostMapIndex
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) m.accentColor.copy(alpha = 0.25f) else CarbonElevated)
                                    .border(1.dp, if (sel) m.accentColor else CarbonBorder, RoundedCornerShape(10.dp))
                                    .clickable {
                                        onUiClick()
                                        hostMapIndex = m.index
                                    }
                                    .padding(horizontal = 12.dp)
                            ) {
                                Text("${m.index + 1}. ${m.name}", style = MaterialTheme.typography.labelSmall, color = if (sel) m.accentColor else TextSecondary)
                            }
                        }
                    }
                    Button(
                        onClick = {
                            onUiClick()
                            onCreateRoom(hostMapIndex, hostLevel)
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ApexOrange, contentColor = ObsidianVoid),
                        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("mp_create_room_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("HOST ROOM & GET CODE", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            // JOIN BY CODE CARD
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CarbonSurface)
                        .border(1.dp, CarbonBorder, RoundedCornerShape(16.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("JOIN FRIEND BY CODE", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = joinCode,
                            onValueChange = { joinCode = it.uppercase().take(6) },
                            placeholder = { Text("E.G. APX789", color = TextMuted) },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("mp_join_code_input")
                        )
                        Button(
                            onClick = {
                                onUiClick()
                                onJoinRoom(joinCode)
                            },
                            enabled = joinCode.length == 6,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = IceCyan, contentColor = ObsidianVoid),
                            modifier = Modifier.height(52.dp).testTag("mp_join_code_button")
                        ) {
                            Text("JOIN", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            // OPEN LOBBIES STREAM
            item {
                Text("OPEN WORLDWIDE LOBBIES", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            }

            if (openRooms.isEmpty()) {
                item {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(CarbonSurface)
                            .border(1.dp, CarbonBorder, RoundedCornerShape(14.dp))
                            .padding(24.dp)
                    ) {
                        Text(
                            text = "No open rooms right now. Host a room above and share the 6-digit code with friends!",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                }
            } else {
                items(openRooms) { room ->
                    val mapBiome = GameCatalog.mapByIndex(room.mapIndex.toInt())
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(CarbonSurface)
                            .border(1.dp, CarbonBorder, RoundedCornerShape(14.dp))
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(room.roomCode, style = MaterialTheme.typography.labelLarge, color = NitroGold)
                                Text(room.hostName, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            }
                            Text(
                                "${mapBiome.name} · ${room.participantUids.size}/${room.maxPlayers} racers",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }
                        Button(
                            onClick = {
                                onUiClick()
                                onJoinRoom(room.roomCode)
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = IceCyan, contentColor = ObsidianVoid),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("JOIN", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                        }
                    }
                }
            }
        }
    }
}
