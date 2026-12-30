package com.example.game

import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

data class Vec3(val x: Float, val y: Float, val z: Float)

data class BikeSpec(
    val id: String,
    val name: String,
    val classLabel: String,
    val price: Int,
    val baseTopSpeedKmh: Float,
    val baseAccel: Float,
    val baseHandling: Float,
    val baseNitroPower: Float,
    val baseBrake: Float,
    val defaultPaintIndex: Int,
    val fairingScaleX: Float = 1f,
    val fairingScaleZ: Float = 1f,
    val hasRearWing: Boolean = false,
    val description: String
)

data class PaintSwatch(
    val index: Int,
    val name: String,
    val primaryHex: Vec3,
    val accentHex: Vec3,
    val composeColor: Color,
    val clearCoatStrength: Float = 1.0f
)

enum class WeatherType {
    CLEAR, RAIN, SNOW, DUST, EMBERS, NEON_MIST, STORM
}

data class MapBiome(
    val index: Int,
    val name: String,
    val subtitle: String,
    val difficultyLabel: String,
    val accentColor: Color,
    val skyZenith: Vec3,
    val skyHorizon: Vec3,
    val sunColor: Vec3,
    val sunDir: Vec3,
    val fogColor: Vec3,
    val fogDensity: Float,
    val roadTint: Vec3,
    val curbA: Vec3,
    val curbB: Vec3,
    val terrainA: Vec3,
    val terrainB: Vec3,
    val propColor: Vec3,
    val wetness: Float,         // 0 = dry matte, 1 = mirror wet planar reflection
    val roughnessBase: Float,   // asphalt roughness
    val displacementAmp: Float, // road/terrain bump amplitude
    val gradeTint: Vec3,        // color grading tint multiplier
    val gradeContrast: Float,
    val gradeSaturation: Float,
    val weather: WeatherType,
    val propStyle: Int          // 0=pine/tree, 1=skyscraper, 2=mesa/cactus, 3=ice spire, 4=volcanic pillar, 5=stadium tower
)

enum class UpgradeStat(val label: String, val shortLabel: String) {
    ENGINE("Engine Power", "ENG"),
    TIRES("Grip Tires", "GRP"),
    AERO("Aero Frame", "AER"),
    NITRO("Nitro Core", "NOS"),
    BRAKES("Carbon Brakes", "BRK")
}

data class UpgradeState(
    val engineLevel: Int = 0,
    val tiresLevel: Int = 0,
    val aeroLevel: Int = 0,
    val nitroLevel: Int = 0,
    val brakesLevel: Int = 0,
    val paintIndex: Int = 0
) {
    fun levelOf(stat: UpgradeStat): Int = when (stat) {
        UpgradeStat.ENGINE -> engineLevel
        UpgradeStat.TIRES -> tiresLevel
        UpgradeStat.AERO -> aeroLevel
        UpgradeStat.NITRO -> nitroLevel
        UpgradeStat.BRAKES -> brakesLevel
    }

    fun nextCost(stat: UpgradeStat, bikeTierPrice: Int): Int {
        val lvl = levelOf(stat)
        if (lvl >= 5) return 0
        val base = 350 + (bikeTierPrice / 25)
        return (base * (1.0 + lvl * 0.72)).toInt()
    }
}

object GameCatalog {
    const val TOTAL_MAPS = 10
    const val LEVELS_PER_MAP = 100

    val paintSwatches = listOf(
        PaintSwatch(0, "Apex Orange", Vec3(0.98f, 0.32f, 0.08f), Vec3(0.0f, 0.90f, 1.0f), Color(0xFFFF5E1A), 1.0f),
        PaintSwatch(1, "Glacier Cyan", Vec3(0.02f, 0.78f, 0.98f), Vec3(1.0f, 0.95f, 0.9f), Color(0xFF00E5FF), 1.15f),
        PaintSwatch(2, "Crimson Corsa", Vec3(0.90f, 0.08f, 0.16f), Vec3(1.0f, 0.85f, 0.2f), Color(0xFFE6142A), 1.2f),
        PaintSwatch(3, "Emerald Viper", Vec3(0.04f, 0.80f, 0.38f), Vec3(0.9f, 1.0f, 0.2f), Color(0xFF0ACC62), 1.05f),
        PaintSwatch(4, "Solar Gold", Vec3(0.96f, 0.72f, 0.08f), Vec3(0.12f, 0.14f, 0.20f), Color(0xFFF5B814), 1.25f),
        PaintSwatch(5, "Ultra Violet", Vec3(0.56f, 0.16f, 0.95f), Vec3(0.0f, 0.95f, 0.85f), Color(0xFF9029F2), 1.1f),
        PaintSwatch(6, "Carbon Stealth", Vec3(0.14f, 0.17f, 0.23f), Vec3(1.0f, 0.37f, 0.10f), Color(0xFF2B3344), 0.9f),
        PaintSwatch(7, "Arctic Pearl", Vec3(0.92f, 0.95f, 0.98f), Vec3(0.05f, 0.45f, 0.95f), Color(0xFFEBF2FA), 1.3f)
    )

    val bikes = listOf(
        BikeSpec(
            id = "valkyrie_600",
            name = "Valkyrie R6",
            classLabel = "600CC SPORT",
            price = 0,
            baseTopSpeedKmh = 278f,
            baseAccel = 1.00f,
            baseHandling = 1.05f,
            baseNitroPower = 1.00f,
            baseBrake = 1.00f,
            defaultPaintIndex = 0,
            description = "Balanced supersport with razor-sharp cornering."
        ),
        BikeSpec(
            id = "kuro_750",
            name = "Kuro S750",
            classLabel = "750CC STREET",
            price = 2800,
            baseTopSpeedKmh = 298f,
            baseAccel = 1.10f,
            baseHandling = 1.12f,
            baseNitroPower = 1.06f,
            baseBrake = 1.08f,
            defaultPaintIndex = 1,
            fairingScaleX = 1.04f,
            description = "High-torque midweight tuned for wet drift recovery."
        ),
        BikeSpec(
            id = "torrente_900",
            name = "Torrente V4",
            classLabel = "900CC SUPER",
            price = 6500,
            baseTopSpeedKmh = 320f,
            baseAccel = 1.20f,
            baseHandling = 1.18f,
            baseNitroPower = 1.14f,
            baseBrake = 1.16f,
            defaultPaintIndex = 2,
            hasRearWing = true,
            description = "V4 screamer featuring sculpted aero winglets."
        ),
        BikeSpec(
            id = "shiden_1000",
            name = "Shiden ZX-10",
            classLabel = "1000CC TRACK",
            price = 12000,
            baseTopSpeedKmh = 342f,
            baseAccel = 1.30f,
            baseHandling = 1.24f,
            baseNitroPower = 1.22f,
            baseBrake = 1.25f,
            defaultPaintIndex = 3,
            fairingScaleX = 1.06f,
            hasRearWing = true,
            description = "Homologated track weapon with carbon brake ducts."
        ),
        BikeSpec(
            id = "apex_gp",
            name = "Apex GP-RR",
            classLabel = "PROTOTYPE",
            price = 21000,
            baseTopSpeedKmh = 365f,
            baseAccel = 1.40f,
            baseHandling = 1.30f,
            baseNitroPower = 1.32f,
            baseBrake = 1.32f,
            defaultPaintIndex = 6,
            fairingScaleZ = 1.06f,
            hasRearWing = true,
            description = "Factory carbon prototype built for extreme lean angles."
        ),
        BikeSpec(
            id = "helios_h2",
            name = "Helios Hyper-X",
            classLabel = "HYPERBIKE",
            price = 34000,
            baseTopSpeedKmh = 392f,
            baseAccel = 1.52f,
            baseHandling = 1.36f,
            baseNitroPower = 1.45f,
            baseBrake = 1.40f,
            defaultPaintIndex = 4,
            fairingScaleX = 1.08f,
            fairingScaleZ = 1.09f,
            hasRearWing = true,
            description = "Supercharged apex monster pushing past 390 km/h."
        )
    )

    val maps = listOf(
        MapBiome(
            index = 0, name = "Sunset Coastline", subtitle = "Golden coastal highway",
            difficultyLabel = "ROOKIE", accentColor = Color(0xFFFF8C42),
            skyZenith = Vec3(0.10f, 0.22f, 0.48f), skyHorizon = Vec3(0.98f, 0.56f, 0.28f),
            sunColor = Vec3(1.0f, 0.85f, 0.55f), sunDir = Vec3(0.32f, 0.22f, -0.92f),
            fogColor = Vec3(0.88f, 0.56f, 0.36f), fogDensity = 0.0042f,
            roadTint = Vec3(0.15f, 0.16f, 0.19f),
            curbA = Vec3(0.95f, 0.22f, 0.12f), curbB = Vec3(0.95f, 0.94f, 0.92f),
            terrainA = Vec3(0.24f, 0.32f, 0.20f), terrainB = Vec3(0.56f, 0.46f, 0.32f),
            propColor = Vec3(0.12f, 0.28f, 0.14f),
            wetness = 0.28f, roughnessBase = 0.62f, displacementAmp = 1.0f,
            gradeTint = Vec3(1.06f, 0.99f, 0.92f), gradeContrast = 1.12f, gradeSaturation = 1.18f,
            weather = WeatherType.CLEAR, propStyle = 0
        ),
        MapBiome(
            index = 1, name = "Alpine Rain Pass", subtitle = "Wet switchbacks & mist",
            difficultyLabel = "AMATEUR", accentColor = Color(0xFF4FC3F7),
            skyZenith = Vec3(0.08f, 0.13f, 0.22f), skyHorizon = Vec3(0.38f, 0.48f, 0.58f),
            sunColor = Vec3(0.75f, 0.86f, 1.0f), sunDir = Vec3(-0.25f, 0.38f, -0.89f),
            fogColor = Vec3(0.36f, 0.44f, 0.54f), fogDensity = 0.0072f,
            roadTint = Vec3(0.10f, 0.12f, 0.16f),
            curbA = Vec3(0.10f, 0.72f, 0.95f), curbB = Vec3(0.92f, 0.94f, 0.98f),
            terrainA = Vec3(0.14f, 0.22f, 0.18f), terrainB = Vec3(0.28f, 0.32f, 0.36f),
            propColor = Vec3(0.10f, 0.20f, 0.16f),
            wetness = 0.86f, roughnessBase = 0.28f, displacementAmp = 1.3f,
            gradeTint = Vec3(0.90f, 0.98f, 1.08f), gradeContrast = 1.15f, gradeSaturation = 0.96f,
            weather = WeatherType.RAIN, propStyle = 0
        ),
        MapBiome(
            index = 2, name = "Neo Tokyo Express", subtitle = "Neon mirror night loop",
            difficultyLabel = "CLUB", accentColor = Color(0xFFFF3CAC),
            skyZenith = Vec3(0.03f, 0.02f, 0.10f), skyHorizon = Vec3(0.22f, 0.08f, 0.34f),
            sunColor = Vec3(1.0f, 0.26f, 0.68f), sunDir = Vec3(0.18f, 0.16f, -0.97f),
            fogColor = Vec3(0.16f, 0.07f, 0.26f), fogDensity = 0.0065f,
            roadTint = Vec3(0.08f, 0.09f, 0.14f),
            curbA = Vec3(0.0f, 0.92f, 1.0f), curbB = Vec3(1.0f, 0.15f, 0.62f),
            terrainA = Vec3(0.06f, 0.07f, 0.14f), terrainB = Vec3(0.14f, 0.09f, 0.24f),
            propColor = Vec3(0.12f, 0.14f, 0.28f),
            wetness = 0.92f, roughnessBase = 0.22f, displacementAmp = 0.8f,
            gradeTint = Vec3(1.02f, 0.92f, 1.12f), gradeContrast = 1.24f, gradeSaturation = 1.32f,
            weather = WeatherType.NEON_MIST, propStyle = 1
        ),
        MapBiome(
            index = 3, name = "Red Canyon Dunes", subtitle = "Sun-baked desert dust",
            difficultyLabel = "PRO", accentColor = Color(0xFFFFA726),
            skyZenith = Vec3(0.20f, 0.34f, 0.64f), skyHorizon = Vec3(0.96f, 0.62f, 0.30f),
            sunColor = Vec3(1.0f, 0.92f, 0.62f), sunDir = Vec3(-0.35f, 0.44f, -0.82f),
            fogColor = Vec3(0.86f, 0.56f, 0.30f), fogDensity = 0.0055f,
            roadTint = Vec3(0.20f, 0.16f, 0.14f),
            curbA = Vec3(0.98f, 0.65f, 0.12f), curbB = Vec3(0.92f, 0.88f, 0.82f),
            terrainA = Vec3(0.68f, 0.32f, 0.16f), terrainB = Vec3(0.86f, 0.54f, 0.26f),
            propColor = Vec3(0.58f, 0.26f, 0.14f),
            wetness = 0.08f, roughnessBase = 0.82f, displacementAmp = 1.55f,
            gradeTint = Vec3(1.10f, 0.98f, 0.86f), gradeContrast = 1.14f, gradeSaturation = 1.20f,
            weather = WeatherType.DUST, propStyle = 2
        ),
        MapBiome(
            index = 4, name = "Nordic Glacier", subtitle = "Sub-zero ice highway",
            difficultyLabel = "PRO+", accentColor = Color(0xFF00E5FF),
            skyZenith = Vec3(0.08f, 0.22f, 0.42f), skyHorizon = Vec3(0.68f, 0.86f, 0.98f),
            sunColor = Vec3(0.90f, 0.97f, 1.0f), sunDir = Vec3(0.40f, 0.26f, -0.88f),
            fogColor = Vec3(0.64f, 0.80f, 0.94f), fogDensity = 0.0068f,
            roadTint = Vec3(0.18f, 0.24f, 0.32f),
            curbA = Vec3(0.05f, 0.82f, 1.0f), curbB = Vec3(0.96f, 0.98f, 1.0f),
            terrainA = Vec3(0.74f, 0.86f, 0.96f), terrainB = Vec3(0.45f, 0.62f, 0.78f),
            propColor = Vec3(0.55f, 0.80f, 0.98f),
            wetness = 0.78f, roughnessBase = 0.32f, displacementAmp = 1.35f,
            gradeTint = Vec3(0.88f, 1.00f, 1.12f), gradeContrast = 1.16f, gradeSaturation = 1.05f,
            weather = WeatherType.SNOW, propStyle = 3
        ),
        MapBiome(
            index = 5, name = "Emerald Ridge", subtitle = "Misty mountain hairpins",
            difficultyLabel = "ELITE", accentColor = Color(0xFF00E676),
            skyZenith = Vec3(0.07f, 0.20f, 0.22f), skyHorizon = Vec3(0.42f, 0.68f, 0.56f),
            sunColor = Vec3(0.88f, 1.0f, 0.84f), sunDir = Vec3(0.28f, 0.34f, -0.89f),
            fogColor = Vec3(0.32f, 0.54f, 0.44f), fogDensity = 0.0076f,
            roadTint = Vec3(0.12f, 0.14f, 0.13f),
            curbA = Vec3(0.05f, 0.88f, 0.46f), curbB = Vec3(0.95f, 0.96f, 0.92f),
            terrainA = Vec3(0.08f, 0.32f, 0.16f), terrainB = Vec3(0.20f, 0.48f, 0.24f),
            propColor = Vec3(0.06f, 0.36f, 0.14f),
            wetness = 0.52f, roughnessBase = 0.48f, displacementAmp = 1.45f,
            gradeTint = Vec3(0.92f, 1.08f, 0.96f), gradeContrast = 1.15f, gradeSaturation = 1.14f,
            weather = WeatherType.RAIN, propStyle = 0
        ),
        MapBiome(
            index = 6, name = "Volcanic Obsidian", subtitle = "Ash & ember ridge",
            difficultyLabel = "MASTER", accentColor = Color(0xFFFF3D00),
            skyZenith = Vec3(0.08f, 0.03f, 0.03f), skyHorizon = Vec3(0.68f, 0.18f, 0.06f),
            sunColor = Vec3(1.0f, 0.42f, 0.12f), sunDir = Vec3(-0.18f, 0.20f, -0.96f),
            fogColor = Vec3(0.42f, 0.12f, 0.06f), fogDensity = 0.0068f,
            roadTint = Vec3(0.09f, 0.08f, 0.09f),
            curbA = Vec3(1.0f, 0.28f, 0.04f), curbB = Vec3(0.25f, 0.20f, 0.20f),
            terrainA = Vec3(0.14f, 0.09f, 0.08f), terrainB = Vec3(0.64f, 0.18f, 0.04f),
            propColor = Vec3(0.18f, 0.08f, 0.06f),
            wetness = 0.42f, roughnessBase = 0.55f, displacementAmp = 1.65f,
            gradeTint = Vec3(1.12f, 0.92f, 0.86f), gradeContrast = 1.26f, gradeSaturation = 1.28f,
            weather = WeatherType.EMBERS, propStyle = 4
        ),
        MapBiome(
            index = 7, name = "Marina Twilight", subtitle = "Harbor circuit reflections",
            difficultyLabel = "MASTER+", accentColor = Color(0xFFAB47BC),
            skyZenith = Vec3(0.08f, 0.10f, 0.30f), skyHorizon = Vec3(0.82f, 0.36f, 0.62f),
            sunColor = Vec3(1.0f, 0.72f, 0.56f), sunDir = Vec3(0.30f, 0.15f, -0.94f),
            fogColor = Vec3(0.48f, 0.28f, 0.46f), fogDensity = 0.0052f,
            roadTint = Vec3(0.11f, 0.12f, 0.18f),
            curbA = Vec3(0.98f, 0.45f, 0.12f), curbB = Vec3(0.0f, 0.88f, 1.0f),
            terrainA = Vec3(0.08f, 0.16f, 0.28f), terrainB = Vec3(0.22f, 0.20f, 0.36f),
            propColor = Vec3(0.18f, 0.20f, 0.34f),
            wetness = 0.90f, roughnessBase = 0.24f, displacementAmp = 0.9f,
            gradeTint = Vec3(1.04f, 0.95f, 1.08f), gradeContrast = 1.20f, gradeSaturation = 1.22f,
            weather = WeatherType.NEON_MIST, propStyle = 1
        ),
        MapBiome(
            index = 8, name = "Thunder Plateau", subtitle = "Storm-lashed skyway",
            difficultyLabel = "LEGEND", accentColor = Color(0xFF7C4DFF),
            skyZenith = Vec3(0.04f, 0.05f, 0.12f), skyHorizon = Vec3(0.22f, 0.26f, 0.42f),
            sunColor = Vec3(0.75f, 0.82f, 1.0f), sunDir = Vec3(-0.30f, 0.30f, -0.90f),
            fogColor = Vec3(0.18f, 0.22f, 0.34f), fogDensity = 0.0085f,
            roadTint = Vec3(0.08f, 0.09f, 0.13f),
            curbA = Vec3(0.58f, 0.38f, 1.0f), curbB = Vec3(0.95f, 0.96f, 1.0f),
            terrainA = Vec3(0.12f, 0.14f, 0.20f), terrainB = Vec3(0.24f, 0.26f, 0.36f),
            propColor = Vec3(0.14f, 0.16f, 0.24f),
            wetness = 0.95f, roughnessBase = 0.18f, displacementAmp = 1.4f,
            gradeTint = Vec3(0.92f, 0.95f, 1.12f), gradeContrast = 1.28f, gradeSaturation = 1.02f,
            weather = WeatherType.STORM, propStyle = 4
        ),
        MapBiome(
            index = 9, name = "Apex World Finals", subtitle = "Championship floodlit arena",
            difficultyLabel = "APEX", accentColor = Color(0xFFFFC82C),
            skyZenith = Vec3(0.02f, 0.04f, 0.12f), skyHorizon = Vec3(0.28f, 0.22f, 0.40f),
            sunColor = Vec3(1.0f, 0.84f, 0.38f), sunDir = Vec3(0.0f, 0.28f, -0.96f),
            fogColor = Vec3(0.18f, 0.16f, 0.28f), fogDensity = 0.0048f,
            roadTint = Vec3(0.09f, 0.10f, 0.14f),
            curbA = Vec3(1.0f, 0.78f, 0.14f), curbB = Vec3(0.96f, 0.24f, 0.12f),
            terrainA = Vec3(0.08f, 0.10f, 0.16f), terrainB = Vec3(0.20f, 0.18f, 0.26f),
            propColor = Vec3(0.22f, 0.22f, 0.30f),
            wetness = 0.74f, roughnessBase = 0.28f, displacementAmp = 1.0f,
            gradeTint = Vec3(1.06f, 1.02f, 0.98f), gradeContrast = 1.22f, gradeSaturation = 1.26f,
            weather = WeatherType.EMBERS, propStyle = 5
        )
    )

    fun bikeById(id: String): BikeSpec = bikes.firstOrNull { it.id == id } ?: bikes.first()
    fun mapByIndex(index: Int): MapBiome = maps[index.coerceIn(0, maps.lastIndex)]
    fun paintByIndex(index: Int): PaintSwatch = paintSwatches[index.coerceIn(0, paintSwatches.lastIndex)]
}

data class LevelSpec(
    val mapIndex: Int,
    val levelNumber: Int, // 1..100
    val trackLengthMeters: Float,
    val rivalCount: Int,
    val aiBaseSpeedKmh: Float,
    val curveFrequency: Float,
    val curveAmplitude: Float,
    val hillAmplitude: Float,
    val wetnessOverride: Float,
    val fogOverride: Float,
    val rewardCoinsWin: Int,
    val targetTimeSec: Float,
    val seed: Int
)

object LevelGenerator {
    fun buildSpec(mapIndex: Int, levelNumber: Int): LevelSpec {
        val biome = GameCatalog.mapByIndex(mapIndex)
        val lvl = levelNumber.coerceIn(1, GameCatalog.LEVELS_PER_MAP)
        val globalProgress = (mapIndex * 100 + lvl) / 1000f // 0.001..1.0
        val trackLen = 1450f + mapIndex * 240f + (lvl - 1) * 14f
        val rivals = if (mapIndex == 0 && lvl < 5) 3 else if (lvl % 10 == 0) 5 else 4
        val aiSpeed = 195f + mapIndex * 16.5f + lvl * 0.52f
        val curveFreq = 0.0034f + mapIndex * 0.00028f + (lvl % 17) * 0.00011f
        val curveAmp = 0.55f + mapIndex * 0.06f + (lvl / 100f) * 0.35f
        val hillAmp = (1.6f + mapIndex * 0.25f) * biome.displacementAmp
        val wetness = (biome.wetness + (lvl % 7 == 0).let { if (it) 0.14f else 0f }).coerceIn(0f, 1f)
        val fog = (biome.fogDensity * (0.92f + (lvl % 5) * 0.06f)).coerceIn(0.003f, 0.012f)
        val winCoins = 220 + mapIndex * 95 + lvl * 12 + (if (lvl % 10 == 0) 250 else 0)
        val targetSec = trackLen / ((aiSpeed * 0.90f) / 3.6f)
        val seed = mapIndex * 1009 + lvl * 37
        return LevelSpec(
            mapIndex = mapIndex,
            levelNumber = lvl,
            trackLengthMeters = trackLen,
            rivalCount = rivals,
            aiBaseSpeedKmh = aiSpeed,
            curveFrequency = curveFreq,
            curveAmplitude = curveAmp,
            hillAmplitude = hillAmp,
            wetnessOverride = wetness,
            fogOverride = fog,
            rewardCoinsWin = winCoins,
            targetTimeSec = targetSec,
            seed = seed
        )
    }

    /** Continuous deterministic road curvature (-1.4..1.4) at track distance zMeters. */
    fun roadCurvature(spec: LevelSpec, zMeters: Float): Float {
        if (zMeters < 90f) return 0f
        val rampIn = ((zMeters - 90f) / 80f).coerceIn(0f, 1f)
        val phase = spec.seed * 0.13f
        val c1 = sin(zMeters * spec.curveFrequency + phase)
        val c2 = cos(zMeters * spec.curveFrequency * 2.15f + phase * 1.7f) * 0.55f
        val c3 = sin(zMeters * spec.curveFrequency * 0.48f - phase * 0.6f) * 0.4f
        val endStraight = ((spec.trackLengthMeters - zMeters) / 90f).coerceIn(0f, 1f)
        return (c1 + c2 + c3) * spec.curveAmplitude * 0.62f * rampIn * endStraight
    }

    /** Continuous deterministic road elevation at track distance zMeters. */
    fun roadHeight(spec: LevelSpec, zMeters: Float): Float {
        val phase = spec.seed * 0.09f
        val h1 = sin(zMeters * 0.0052f + phase) * spec.hillAmplitude
        val h2 = cos(zMeters * 0.0115f + phase * 2.1f) * spec.hillAmplitude * 0.35f
        return h1 + h2
    }

    /** Horizontal road center offset relative to a straight line (used by renderer). */
    fun roadLateralWave(spec: LevelSpec, zMeters: Float): Float {
        val phase = spec.seed * 0.13f
        return (sin(zMeters * spec.curveFrequency + phase) * 18f +
            sin(zMeters * spec.curveFrequency * 1.85f + phase * 1.3f) * 7f) *
            spec.curveAmplitude.coerceAtMost(1.25f) *
            ((zMeters / 120f).coerceIn(0f, 1f))
    }
}
