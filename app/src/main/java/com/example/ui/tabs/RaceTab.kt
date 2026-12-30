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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.game.GameCatalog
import com.example.game.MapBiome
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RaceTab(
    highestUnlockedMap: Int,
    selectedMapIndex: Int,
    levelCompletedForMap: (Int) -> Int,
    starsForMap: (Int) -> Int,
    onSelectMap: (Int) -> Unit,
    onLaunchLevel: (mapIndex: Int, levelNumber: Int) -> Unit,
    onUiClick: () -> Unit
) {
    var sheetMap by remember { mutableStateOf<MapBiome?>(null) }
    val activeMap = GameCatalog.mapByIndex(selectedMapIndex.coerceAtMost(highestUnlockedMap - 1))
    val nextLevel = (levelCompletedForMap(activeMap.index) + 1).coerceIn(1, GameCatalog.LEVELS_PER_MAP)

    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_hero_race_1798600892968)
    } else null

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // HERO QUICK-RACE BANNER
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(22.dp))
                    .border(1.dp, activeMap.accentColor.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
            ) {
                AsyncImage(
                    model = R.drawable.img_hero_race_1798600892968,
                    contentDescription = "Featured circuit",
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                0f to ObsidianVoid.copy(alpha = 0.90f),
                                0.58f to ObsidianVoid.copy(alpha = 0.52f),
                                1f to ObsidianVoid.copy(alpha = 0.16f)
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TagChip("MAP ${activeMap.index + 1} / 10", activeMap.accentColor)
                        TagChip("LVL $nextLevel / 100", IceCyan)
                    }
                    Column {
                        Text(
                            text = activeMap.name.uppercase(),
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = activeMap.subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    onUiClick()
                                    onLaunchLevel(activeMap.index, nextLevel)
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ApexOrange, contentColor = ObsidianVoid),
                                modifier = Modifier.height(48.dp).testTag("quick_race_button")
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("RACE LVL $nextLevel", style = MaterialTheme.typography.labelLarge)
                            }
                            Button(
                                onClick = {
                                    onUiClick()
                                    sheetMap = activeMap
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CarbonElevated.copy(alpha = 0.9f),
                                    contentColor = TextPrimary
                                ),
                                modifier = Modifier.height(48.dp).testTag("open_levels_button")
                            ) {
                                Text("100 LVLS", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "WORLD TOUR · 10 MAPS",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                Text(
                    text = "$highestUnlockedMap / 10 UNLOCKED",
                    style = MaterialTheme.typography.labelSmall,
                    color = IceCyan
                )
            }
        }

        itemsIndexed(GameCatalog.maps) { index, biome ->
            val unlocked = (index + 1) <= highestUnlockedMap
            val completed = levelCompletedForMap(index)
            val stars = starsForMap(index)
            val selected = index == selectedMapIndex
            MapCard(
                biome = biome,
                unlocked = unlocked,
                selected = selected,
                completedLevels = completed,
                stars = stars,
                onClick = {
                    onUiClick()
                    if (unlocked) {
                        onSelectMap(index)
                        sheetMap = biome
                    }
                }
            )
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    sheetMap?.let { biome ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val doneCount = levelCompletedForMap(biome.index)
        ModalBottomSheet(
            onDismissRequest = { sheetMap = null },
            sheetState = sheetState,
            containerColor = CarbonSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(biome.name.uppercase(), style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                        Text("Complete Level 100 to unlock Map ${minOf(10, biome.index + 2)}", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    }
                    TagChip("$doneCount/100", biome.accentColor)
                }
                Spacer(Modifier.height(12.dp))
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 56.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().height(380.dp)
                ) {
                    items((1..GameCatalog.LEVELS_PER_MAP).toList()) { lvl ->
                        val isCleared = lvl <= doneCount
                        val isPlayable = lvl <= doneCount + 1
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    when {
                                        isCleared -> EmeraldReady.copy(alpha = 0.18f)
                                        isPlayable -> ApexOrange.copy(alpha = 0.25f)
                                        else -> CarbonElevated.copy(alpha = 0.55f)
                                    }
                                )
                                .border(
                                    1.dp,
                                    when {
                                        isCleared -> EmeraldReady.copy(alpha = 0.7f)
                                        isPlayable -> ApexOrange
                                        else -> CarbonBorder
                                    },
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable(enabled = isPlayable) {
                                    onUiClick()
                                    sheetMap = null
                                    onLaunchLevel(biome.index, lvl)
                                }
                                .testTag("level_${biome.index}_$lvl")
                        ) {
                            if (isPlayable) {
                                Text(
                                    text = "$lvl",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (isCleared) EmeraldReady else TextPrimary
                                )
                            } else {
                                Icon(Icons.Filled.Lock, contentDescription = "Locked", tint = TextMuted, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MapCard(
    biome: MapBiome,
    unlocked: Boolean,
    selected: Boolean,
    completedLevels: Int,
    stars: Int,
    onClick: () -> Unit
) {
    val bgBrush = Brush.horizontalGradient(
        listOf(
            Color(biome.skyHorizon.x, biome.skyHorizon.y, biome.skyHorizon.z, if (unlocked) 0.28f else 0.08f),
            CarbonSurface
        )
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(bgBrush)
            .border(
                width = if (selected && unlocked) 1.5.dp else 1.dp,
                color = if (selected && unlocked) biome.accentColor else CarbonBorder,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(enabled = unlocked, onClick = onClick)
            .padding(14.dp)
            .testTag("map_card_${biome.index}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (unlocked) biome.accentColor.copy(alpha = 0.22f) else CarbonElevated)
                .border(1.dp, if (unlocked) biome.accentColor else CarbonBorder, RoundedCornerShape(12.dp))
        ) {
            if (unlocked) {
                Text("${biome.index + 1}", style = MaterialTheme.typography.headlineMedium, color = biome.accentColor)
            } else {
                Icon(Icons.Filled.Lock, contentDescription = "Locked map", tint = TextMuted, modifier = Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = biome.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (unlocked) TextPrimary else TextMuted
                )
                Text(
                    text = biome.difficultyLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (unlocked) biome.accentColor else TextMuted
                )
            }
            Text(
                text = if (unlocked) biome.subtitle else "Complete Map ${biome.index} (Lvl 100) to unlock",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LinearProgressIndicator(
                    progress = { completedLevels / 100f },
                    color = biome.accentColor,
                    trackColor = CarbonElevated,
                    modifier = Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp))
                )
                Text("$completedLevels/100", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.WaterDrop, contentDescription = null, tint = IceCyan, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("WET ${(biome.wetness * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Cloud, contentDescription = null, tint = TextMuted, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("FOG", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
                if (stars > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Star, contentDescription = null, tint = NitroGold, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(2.dp))
                        Text("$stars", style = MaterialTheme.typography.labelSmall, color = NitroGold)
                    }
                }
            }
        }
        if (unlocked) {
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Open levels", tint = biome.accentColor)
        }
    }
}

@Composable
fun TagChip(label: String, color: Color) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
        color = color,
        modifier = Modifier
            .background(ObsidianVoid.copy(alpha = 0.72f), RoundedCornerShape(6.dp))
            .border(1.dp, color.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    )
}
