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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.engine.RaceRenderer
import com.example.engine.RaceSurfaceView
import com.example.game.GameCatalog
import com.example.game.UpgradeStat
import com.example.game.UpgradeState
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
fun GarageTab(
    equippedBikeId: String,
    unlockedBikeIds: List<String>,
    coins: Long,
    graphicsQuality: String,
    upgradeStateFor: (String) -> UpgradeState,
    onEquipOrBuy: (String) -> Unit,
    onUpgrade: (bikeId: String, stat: UpgradeStat) -> Unit,
    onSelectPaint: (bikeId: String, paintIndex: Int) -> Unit,
    onUiClick: () -> Unit
) {
    var previewBikeId by remember(equippedBikeId) { mutableStateOf(equippedBikeId) }
    val bike = GameCatalog.bikeById(previewBikeId)
    val unlocked = previewBikeId in unlockedBikeIds
    val equipped = previewBikeId == equippedBikeId
    val upState = upgradeStateFor(previewBikeId)

    val garageRenderer = remember { RaceRenderer(garageMode = true) }
    LaunchedEffect(bike, upState.paintIndex, graphicsQuality) {
        garageRenderer.garageBikeSpec = bike
        garageRenderer.garagePaintIndex = upState.paintIndex
        garageRenderer.graphicsQuality = graphicsQuality
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // LIVE 3D CLEAR-COAT SHOWCASE
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(265.dp)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .border(1.dp, IceCyan.copy(alpha = 0.4f), RoundedCornerShape(22.dp))
            ) {
                RaceSurfaceView(
                    renderer = garageRenderer,
                    enableOrbitDrag = true,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(92.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(listOf(ObsidianVoid.copy(alpha = 0f), ObsidianVoid.copy(alpha = 0.90f)))
                        )
                )
                Row(
                    modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TagChip(bike.classLabel, IceCyan)
                    TagChip("DRAG TO ORBIT 3D", ApexOrange)
                }
                Column(
                    modifier = Modifier.align(Alignment.BottomStart).padding(14.dp)
                ) {
                    Text(bike.name.uppercase(), style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                    Text(bike.description, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                }
                val topSpeedEst = (bike.baseTopSpeedKmh + upState.engineLevel * 12f + upState.aeroLevel * 4.5f).toInt()
                Column(
                    horizontalAlignment = Alignment.End,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(14.dp)
                ) {
                    Text("$topSpeedEst", style = MaterialTheme.typography.headlineMedium, color = NitroGold)
                    Text("MAX KM/H", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                }
            }
        }

        // BUY / EQUIP BAR
        item {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Button(
                    onClick = {
                        onUiClick()
                        onEquipOrBuy(bike.id)
                    },
                    enabled = !equipped,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (unlocked) IceCyan else ApexOrange,
                        contentColor = ObsidianVoid,
                        disabledContainerColor = EmeraldReady.copy(alpha = 0.22f),
                        disabledContentColor = EmeraldReady
                    ),
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("garage_equip_buy_button")
                ) {
                    if (equipped) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("EQUIPPED", style = MaterialTheme.typography.labelLarge)
                    } else if (unlocked) {
                        Text("EQUIP ${bike.name.uppercase()}", style = MaterialTheme.typography.labelLarge)
                    } else {
                        Icon(Icons.Filled.MonetizationOn, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("UNLOCK · ${bike.price} COINS", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // BIKE CAROUSEL
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(GameCatalog.bikes) { item ->
                    val isOwned = item.id in unlockedBikeIds
                    val isSel = item.id == previewBikeId
                    val isEq = item.id == equippedBikeId
                    Column(
                        modifier = Modifier
                            .width(138.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isSel) CarbonElevated else CarbonSurface)
                            .border(
                                width = if (isSel) 1.5.dp else 1.dp,
                                color = if (isSel) ApexOrange else if (isEq) EmeraldReady.copy(alpha = 0.6f) else CarbonBorder,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable {
                                onUiClick()
                                previewBikeId = item.id
                            }
                            .padding(12.dp)
                            .testTag("bike_card_${item.id}")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(item.classLabel.take(6), style = MaterialTheme.typography.labelSmall, color = IceCyan)
                            if (!isOwned) {
                                Icon(Icons.Filled.Lock, contentDescription = "Locked", tint = TextMuted, modifier = Modifier.size(14.dp))
                            } else if (isEq) {
                                Icon(Icons.Filled.Check, contentDescription = "Equipped", tint = EmeraldReady, modifier = Modifier.size(14.dp))
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(item.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(
                            text = if (isOwned) "${item.baseTopSpeedKmh.toInt()} km/h" else "${item.price} coins",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isOwned) TextSecondary else NitroGold
                        )
                    }
                }
            }
        }

        // CLEAR-COAT LIVERY PAINT PICKER
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(CarbonSurface)
                    .border(1.dp, CarbonBorder, RoundedCornerShape(16.dp))
                    .padding(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Palette, contentDescription = null, tint = IceCyan, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("CLEAR-COAT LIVERY PAINT", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                }
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(GameCatalog.paintSwatches) { sw ->
                        val active = upState.paintIndex == sw.index
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(sw.composeColor)
                                .border(
                                    width = if (active) 3.dp else 1.5.dp,
                                    color = if (active) TextPrimary else CarbonBorder,
                                    shape = CircleShape
                                )
                                .clickable(enabled = unlocked) {
                                    onUiClick()
                                    onSelectPaint(bike.id, sw.index)
                                }
                                .testTag("paint_${sw.index}")
                        ) {
                            if (active) {
                                Icon(Icons.Filled.Check, contentDescription = "Active paint", tint = ObsidianVoid, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
        }

        // UPGRADES PANEL
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(CarbonSurface)
                    .border(1.dp, CarbonBorder, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Build, contentDescription = null, tint = ApexOrange, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("PERFORMANCE UPGRADES", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                }

                for (stat in UpgradeStat.entries) {
                    val lvl = upState.levelOf(stat)
                    val cost = upState.nextCost(stat, bike.price)
                    val canBuy = unlocked && lvl < 5 && coins >= cost
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(stat.label, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Text("LV $lvl/5", style = MaterialTheme.typography.labelSmall, color = IceCyan)
                            }
                            Spacer(Modifier.height(5.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                for (step in 1..5) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(7.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(if (step <= lvl) ApexOrange else CarbonElevated)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Button(
                            onClick = {
                                onUiClick()
                                onUpgrade(bike.id, stat)
                            },
                            enabled = canBuy,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NitroGold,
                                contentColor = ObsidianVoid,
                                disabledContainerColor = CarbonElevated,
                                disabledContentColor = TextMuted
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.height(48.dp).testTag("upgrade_${stat.name.lowercase()}")
                        ) {
                            Text(
                                text = if (lvl >= 5) "MAX" else "$cost",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }
            }
        }
    }
}
