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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.LeaderboardEntryDoc
import com.example.data.UserProfile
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
fun RanksTab(
    profile: UserProfile?,
    selectedMapIndex: Int,
    entries: List<LeaderboardEntryDoc>,
    bgmEnabled: Boolean,
    sfxEnabled: Boolean,
    onSelectMap: (Int) -> Unit,
    onToggleBgm: (Boolean) -> Unit,
    onToggleSfx: (Boolean) -> Unit,
    onChangeControlMode: (String) -> Unit,
    onChangeGraphicsQuality: (String) -> Unit,
    onSignOut: () -> Unit,
    onUiClick: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = NitroGold, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text("GLOBAL LEADERBOARD", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(GameCatalog.maps) { m ->
                    val sel = m.index == selectedMapIndex
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) m.accentColor.copy(alpha = 0.24f) else CarbonSurface)
                            .border(1.dp, if (sel) m.accentColor else CarbonBorder, RoundedCornerShape(10.dp))
                            .clickable {
                                onUiClick()
                                onSelectMap(m.index)
                            }
                            .padding(horizontal = 12.dp)
                    ) {
                        Text(m.name, style = MaterialTheme.typography.labelSmall, color = if (sel) m.accentColor else TextSecondary)
                    }
                }
            }
        }

        if (entries.isEmpty()) {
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
                        text = "No times recorded on this circuit yet. Finish a race to claim #1!",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }
        } else {
            itemsIndexed(entries.take(20)) { idx, row ->
                val rankColor = when (idx) {
                    0 -> NitroGold
                    1 -> IceCyan
                    2 -> ApexOrange
                    else -> TextSecondary
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CarbonSurface)
                        .border(1.dp, if (row.userId == profile?.userId) ApexOrange else CarbonBorder, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("#${idx + 1}", style = MaterialTheme.typography.labelLarge, color = rankColor, modifier = Modifier.width(38.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(row.displayName, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(
                            "${GameCatalog.bikeById(row.bikeId).name} · ${row.topSpeedKmh} km/h · ${row.wins} wins",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                    Text(formatRaceTime(row.bestTimeMs), style = MaterialTheme.typography.labelMedium, color = EmeraldReady)
                }
            }
        }

        // SETTINGS PANEL
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(CarbonSurface)
                    .border(1.dp, CarbonBorder, RoundedCornerShape(18.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Settings, contentDescription = null, tint = IceCyan, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("CONTROLS, GRAPHICS & AUDIO", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                }

                // Touch Steering Mode
                Text("Touch Steering Mode", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("BUTTONS" to "Touch Buttons", "DRAG" to "Smooth Drag").forEach { (mode, label) ->
                        val active = (profile?.controlMode ?: "BUTTONS") == mode
                        Button(
                            onClick = { onUiClick(); onChangeControlMode(mode) },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (active) ApexOrange else CarbonElevated,
                                contentColor = if (active) ObsidianVoid else TextPrimary
                            ),
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Text(label, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                        }
                    }
                }

                // Graphics Quality
                Text("3D Shader Quality (DOF · Reflections · Color Grading)", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("ULTRA", "HIGH", "BALANCED").forEach { q ->
                        val active = (profile?.graphicsQuality ?: "ULTRA") == q
                        Button(
                            onClick = { onUiClick(); onChangeGraphicsQuality(q) },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (active) IceCyan else CarbonElevated,
                                contentColor = if (active) ObsidianVoid else TextPrimary
                            ),
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Text(q, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.MusicNote, contentDescription = null, tint = NitroGold, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Synthwave Racing BGM", style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                    }
                    Switch(checked = bgmEnabled, onCheckedChange = onToggleBgm)
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.VolumeUp, contentDescription = null, tint = EmeraldReady, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Engine & Race SFX", style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                    }
                    Switch(checked = sfxEnabled, onCheckedChange = onToggleSfx)
                }

                OutlinedButton(
                    onClick = { onUiClick(); onSignOut() },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("sign_out_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("SIGN OUT", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                }
            }
        }
    }
}

fun formatRaceTime(ms: Long): String {
    val safe = ms.coerceAtLeast(0L)
    val mins = (safe / 60000L)
    val secs = (safe % 60000L) / 1000L
    val tenths = (safe % 1000L) / 10L
    return "%d:%02d.%02d".format(mins, secs, tenths)
}
