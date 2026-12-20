package com.example.game

import com.example.data.ItemRarity
import com.example.data.LuxuryCatalog
import com.example.data.MallItemType
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class WallBox(
    val minX: Float,
    val maxX: Float,
    val minZ: Float,
    val maxZ: Float,
    val height: Float,
    val colorRgb: FloatArray,
    val isGlass: Boolean = false
)

data class VaultSpot(
    val id: String,
    val itemId: String,
    val label: String,
    val itemType: MallItemType,
    val rarity: ItemRarity,
    val valueDollars: Int,
    val x: Float,
    val z: Float,
    val accentRgb: FloatArray
)

data class FittingRoomSpot(
    val id: String,
    val label: String,
    val x: Float,
    val z: Float,
    val colorRgb: FloatArray
)

data class ExitGateSpot(
    val id: String,
    val label: String,
    val x: Float,
    val z: Float,
    val facingAxisZ: Boolean = true
)

data class StashSpot(
    val id: String,
    val label: String,
    val x: Float,
    val z: Float
)

data class NeonSign(
    val x: Float,
    val y: Float,
    val z: Float,
    val width: Float,
    val height: Float,
    val facingAxisZ: Boolean,
    val colorRgb: FloatArray
)

data class FlowerBedProp(
    val x: Float,
    val z: Float,
    val w: Float,
    val d: Float,
    val primaryPetalRgb: FloatArray,
    val accentPetalRgb: FloatArray
)

data class TreeProp(
    val x: Float,
    val z: Float,
    val height: Float,
    val isCypress: Boolean = false
)

data class StatueProp(
    val x: Float,
    val z: Float,
    val goldAccent: Boolean = false
)

data class BenchProp(
    val x: Float,
    val z: Float,
    val yawDeg: Float
)

data class CarpetProp(
    val x: Float,
    val z: Float,
    val w: Float,
    val d: Float,
    val colorRgb: FloatArray
)

data class StanchionProp(
    val x1: Float,
    val z1: Float,
    val x2: Float,
    val z2: Float
)

data class NavNode(
    val id: Int,
    val x: Float,
    val z: Float,
    val neighbors: List<Int>
)

object MallWorld {
    const val HALF_SIZE = 38f
    const val WALL_HEIGHT = 9.2f
    const val FOUNTAIN_X = 0f
    const val FOUNTAIN_Z = 0f
    const val FOUNTAIN_RADIUS = 3.2f
    const val JAIL_X = -21f
    const val JAIL_Z = 27.2f
    const val JAIL_DOOR_X = -21f
    const val JAIL_DOOR_Z = 20.6f
    const val JAIL_RADIUS = 4.2f

    private fun hexToRgb(hex: Long): FloatArray = floatArrayOf(
        ((hex shr 16) and 0xFF) / 255f,
        ((hex shr 8) and 0xFF) / 255f,
        (hex and 0xFF) / 255f
    )

    val walls: List<WallBox> = buildList {
        val creamWall = floatArrayOf(0.90f, 0.88f, 0.83f)
        val sageWall = floatArrayOf(0.80f, 0.86f, 0.81f)
        val darkTrim = floatArrayOf(0.14f, 0.17f, 0.24f)
        val pillar = floatArrayOf(0.93f, 0.91f, 0.87f)
        val goldTrim = floatArrayOf(0.95f, 0.76f, 0.24f)
        val glass = floatArrayOf(0.55f, 0.86f, 0.95f)
        val booth = floatArrayOf(0.17f, 0.21f, 0.29f)

        // Outer Botanical Gallery perimeter
        add(WallBox(-HALF_SIZE - 1f, HALF_SIZE + 1f, -HALF_SIZE - 1f, -HALF_SIZE, WALL_HEIGHT, sageWall))
        add(WallBox(-HALF_SIZE - 1f, HALF_SIZE + 1f, HALF_SIZE, HALF_SIZE + 1f, WALL_HEIGHT, creamWall))
        add(WallBox(-HALF_SIZE - 1f, -HALF_SIZE, -HALF_SIZE - 1f, HALF_SIZE + 1f, WALL_HEIGHT, creamWall))
        add(WallBox(HALF_SIZE, HALF_SIZE + 1f, -HALF_SIZE - 1f, HALF_SIZE + 1f, WALL_HEIGHT, creamWall))

        // Grand Atrium marble columns (4 grand corners)
        for (cx in listOf(-9.5f, 9.5f)) {
            for (cz in listOf(-9.5f, 9.5f)) {
                add(WallBox(cx - 0.9f, cx + 0.9f, cz - 0.9f, cz + 0.9f, WALL_HEIGHT, pillar))
                add(WallBox(cx - 1.1f, cx + 1.1f, cz - 1.1f, cz + 1.1f, 0.75f, darkTrim))
            }
        }

        // West Wing Divider Wall (wide arch openings at z in -5..5 and z in 11..18)
        add(WallBox(-15.5f, -14.5f, -16f, -5.5f, 5.2f, creamWall))
        add(WallBox(-15.5f, -14.5f, 5.5f, 10.5f, 5.2f, creamWall))
        add(WallBox(-15.5f, -14.5f, 18.5f, 22f, 5.2f, darkTrim))
        // West Wing interior alcove partition
        add(WallBox(-30f, -29f, -10f, -2f, 4.0f, goldTrim))
        add(WallBox(-30f, -22f, 6f, 7f, 3.8f, darkTrim))

        // East Wing Divider Wall (wide arch openings at z in -5..5 and z in 11..18)
        add(WallBox(14.5f, 15.5f, -16f, -5.5f, 5.2f, creamWall))
        add(WallBox(14.5f, 15.5f, 5.5f, 10.5f, 5.2f, creamWall))
        add(WallBox(14.5f, 15.5f, 18.5f, 22f, 5.2f, darkTrim))
        // East Wing interior VIP partition
        add(WallBox(29f, 30f, -10f, -2f, 4.0f, floatArrayOf(0.14f, 0.80f, 0.62f)))
        add(WallBox(22f, 30f, 6f, 7f, 3.8f, floatArrayOf(0.24f, 0.62f, 0.96f)))

        // North Courtyard Low Arch Wall (grand center arch x in -6..6 + wing side arches)
        add(WallBox(-19f, -6.5f, -16.5f, -15.5f, 4.4f, sageWall))
        add(WallBox(6.5f, 19f, -16.5f, -15.5f, 4.4f, sageWall))
        add(WallBox(-38f, -28f, -16.5f, -15.5f, 4.4f, sageWall))
        add(WallBox(28f, 38f, -16.5f, -15.5f, 4.4f, sageWall))

        // Courtyard pergola pillars
        for (px in listOf(-12f, 12f)) {
            for (pz in listOf(-24f, -31f)) {
                add(WallBox(px - 0.65f, px + 0.65f, pz - 0.65f, pz + 0.65f, 5.4f, pillar))
            }
        }

        // Espresso Kiosk in SE Atrium
        add(WallBox(6.8f, 10.8f, 13.0f, 15.8f, 1.3f, floatArrayOf(0.32f, 0.22f, 0.16f)))
        add(WallBox(7.2f, 10.4f, 13.4f, 15.4f, 2.5f, glass, isGlass = true))

        // Fitting room privacy walls (2 West, 2 East)
        add(WallBox(-18.8f, -18.3f, -14.2f, -10.2f, 3.5f, booth))
        add(WallBox(-18.8f, -18.3f, 11.2f, 15.2f, 3.5f, booth))
        add(WallBox(18.3f, 18.8f, -14.2f, -10.2f, 3.5f, booth))
        add(WallBox(18.3f, 18.8f, 11.2f, 15.2f, 3.5f, booth))

        // Fixed Security Jail Cell (SW corner — heavy steel bars + concrete walls)
        // Back South & West walls
        add(WallBox(-26.4f, -15.6f, 32.0f, 32.6f, 4.8f, darkTrim))
        add(WallBox(-26.4f, -25.8f, 22.0f, 32.6f, 4.8f, darkTrim))
        // East barred partition
        add(WallBox(-16.0f, -15.4f, 22.0f, 32.4f, 4.8f, glass, isGlass = true))
        for (bz in listOf(22.6f, 24.4f, 26.2f, 28.0f, 29.8f, 31.6f)) {
            add(WallBox(-15.9f, -15.5f, bz - 0.14f, bz + 0.14f, 4.8f, darkTrim))
        }
        // North front barred wall (low glass + thick steel bars)
        add(WallBox(-26.2f, -15.8f, 22.0f, 22.5f, 4.8f, glass, isGlass = true))
        for (bx in listOf(-25.4f, -24.1f, -22.8f, -21.5f, -20.2f, -18.9f, -17.6f, -16.3f)) {
            add(WallBox(bx - 0.14f, bx + 0.14f, 21.95f, 22.45f, 4.8f, darkTrim))
        }
        // Top jail beam header
        add(WallBox(-26.5f, -15.3f, 21.8f, 22.6f, 0.55f, darkTrim))
    }

    // 14 Tiered Luxury Vaults across Atrium, West Wing, East Wing, and North Courtyard
    private val vaultCoords: List<Pair<Float, Float>> = listOf(
        // West Wing — Common & Epic Street/Pop-Art
        -33.5f to -11.5f,  // Air Vault High
        -24.0f to -12.0f,  // Volt Runner 01
        -33.5f to 2.0f,    // Chrome Shades
        -33.5f to 13.0f,   // Gold Vinyl LP
        // East Wing — Rare Couture
        24.0f to -12.0f,   // Emerald Mini Tote
        33.5f to -11.5f,   // Obsidian Clutch
        // Atrium Garden — Rare & Legendary Showcase
        -6.5f to -12.0f,   // Velvet Perfume Urn
        // West Wing Pop-Art Salon
        -25.0f to 14.0f,   // Pop-Art Portrait
        // North Courtyard — Epic Botanical Vase
        -19.5f to -27.5f,  // Botanical Vase
        // East Wing Watch Vault
        33.5f to 2.0f,     // Sapphire Chrono
        33.5f to 13.0f,    // Crown Tourbillon
        // Atrium Showcase
        6.5f to -12.0f,    // Golden Sneaker Trophy
        // North Courtyard Crown Pavilion
        0.0f to -27.5f,    // Imperial Ruby Crown
        19.5f to -27.5f    // Starlight Tiara
    )

    val vaultSpots: List<VaultSpot> = LuxuryCatalog.allItems.mapIndexed { idx, item ->
        val (vx, vz) = vaultCoords[idx]
        VaultSpot(
            id = "vault_${idx + 1}",
            itemId = item.id,
            label = item.name,
            itemType = item.itemType,
            rarity = item.rarity,
            valueDollars = item.valueDollars,
            x = vx,
            z = vz,
            accentRgb = hexToRgb(item.accentHex)
        )
    }

    val fittingRooms: List<FittingRoomSpot> = listOf(
        FittingRoomSpot("fit_wn", "West Fitting N", -20.5f, -12.2f, floatArrayOf(0.17f, 0.90f, 0.65f)),
        FittingRoomSpot("fit_ws", "West Fitting S", -20.5f, 13.2f, floatArrayOf(1.0f, 0.71f, 0.28f)),
        FittingRoomSpot("fit_en", "East Fitting N", 20.5f, -12.2f, floatArrayOf(0.30f, 0.64f, 1.0f)),
        FittingRoomSpot("fit_es", "East Fitting S", 20.5f, 13.2f, floatArrayOf(1.0f, 0.33f, 0.41f))
    )

    val exitGates: List<ExitGateSpot> = listOf(
        ExitGateSpot("exit_n", "NORTH EXIT", 0f, -36.4f, facingAxisZ = true),
        ExitGateSpot("exit_s", "SOUTH EXIT", 0f, 36.4f, facingAxisZ = true),
        ExitGateSpot("exit_w", "WEST EXIT", -36.4f, -4.0f, facingAxisZ = false),
        ExitGateSpot("exit_e", "EAST EXIT", 36.4f, -4.0f, facingAxisZ = false)
    )

    val stashSpots: List<StashSpot> = listOf(
        StashSpot("stash_1", "Planter N-W", -7.8f, -5.6f),
        StashSpot("stash_2", "Planter S-E", 7.8f, 5.6f),
        StashSpot("stash_3", "West Alcove", -27.5f, -4.5f),
        StashSpot("stash_4", "East Alcove", 27.5f, -4.5f),
        StashSpot("stash_5", "Rose Hedge W", -14.0f, -19.2f),
        StashSpot("stash_6", "Entrance Pot", 9.0f, 25.0f)
    )

    val neonSigns: List<NeonSign> = listOf(
        // West Wing / East Wing / Courtyard Signage
        NeonSign(-15.0f, 6.2f, 0f, 8.5f, 1.1f, false, floatArrayOf(1.0f, 0.71f, 0.28f)),
        NeonSign(15.0f, 6.2f, 0f, 8.5f, 1.1f, false, floatArrayOf(0.17f, 0.90f, 0.65f)),
        NeonSign(0f, 5.8f, -16.0f, 10f, 1.1f, true, floatArrayOf(0.95f, 0.50f, 0.72f)),
        NeonSign(-25f, 6.8f, -37.6f, 10f, 1.2f, true, floatArrayOf(0.24f, 0.85f, 0.62f)),
        NeonSign(25f, 6.8f, -37.6f, 10f, 1.2f, true, floatArrayOf(0.45f, 0.72f, 1.0f)),
        NeonSign(0f, 5.6f, -37.6f, 6.8f, 1.1f, true, floatArrayOf(0.17f, 0.90f, 0.65f)),
        NeonSign(0f, 5.6f, 37.6f, 6.8f, 1.1f, true, floatArrayOf(0.17f, 0.90f, 0.65f)),
        NeonSign(-37.6f, 6.8f, 0f, 12f, 1.0f, false, floatArrayOf(1.0f, 0.71f, 0.28f)),
        NeonSign(37.6f, 6.8f, 0f, 12f, 1.0f, false, floatArrayOf(0.30f, 0.64f, 1.0f))
    )

    // Lush Botanical Props (Flower beds, trees, statues, benches, carpets, velvet stanchions)
    val flowerBeds: List<FlowerBedProp> = listOf(
        // 4 Grand Atrium diagonal planter islands around fountain
        FlowerBedProp(-5.6f, -5.6f, 2.8f, 2.8f, floatArrayOf(0.96f, 0.30f, 0.45f), floatArrayOf(1.0f, 0.82f, 0.28f)),
        FlowerBedProp(5.6f, -5.6f, 2.8f, 2.8f, floatArrayOf(0.98f, 0.56f, 0.20f), floatArrayOf(0.98f, 0.88f, 0.30f)),
        FlowerBedProp(-5.6f, 5.6f, 2.8f, 2.8f, floatArrayOf(0.66f, 0.42f, 0.96f), floatArrayOf(0.96f, 0.62f, 0.84f)),
        FlowerBedProp(5.6f, 5.6f, 2.8f, 2.8f, floatArrayOf(0.96f, 0.40f, 0.64f), floatArrayOf(0.99f, 0.92f, 0.44f)),
        // North Courtyard long rose & lavender beds
        FlowerBedProp(-14f, -21.5f, 6.0f, 2.2f, floatArrayOf(0.95f, 0.24f, 0.38f), floatArrayOf(0.98f, 0.72f, 0.82f)),
        FlowerBedProp(14f, -21.5f, 6.0f, 2.2f, floatArrayOf(0.62f, 0.38f, 0.94f), floatArrayOf(0.84f, 0.68f, 0.98f)),
        FlowerBedProp(-14f, -33.0f, 6.5f, 2.4f, floatArrayOf(0.99f, 0.64f, 0.18f), floatArrayOf(0.99f, 0.90f, 0.28f)),
        FlowerBedProp(14f, -33.0f, 6.5f, 2.4f, floatArrayOf(0.96f, 0.36f, 0.52f), floatArrayOf(1.0f, 0.84f, 0.48f)),
        // Entrance & Wing floral borders
        FlowerBedProp(-6.5f, 25.0f, 3.8f, 2.0f, floatArrayOf(0.96f, 0.34f, 0.48f), floatArrayOf(0.98f, 0.80f, 0.28f)),
        FlowerBedProp(6.5f, 25.0f, 3.8f, 2.0f, floatArrayOf(0.58f, 0.42f, 0.96f), floatArrayOf(0.98f, 0.68f, 0.80f)),
        FlowerBedProp(-26f, -2.0f, 2.6f, 2.6f, floatArrayOf(0.98f, 0.72f, 0.22f), floatArrayOf(0.98f, 0.42f, 0.30f)),
        FlowerBedProp(26f, -2.0f, 2.6f, 2.6f, floatArrayOf(0.96f, 0.44f, 0.70f), floatArrayOf(0.72f, 0.52f, 0.98f))
    )

    val trees: List<TreeProp> = listOf(
        // Atrium corners
        TreeProp(-12.2f, -12.2f, 4.4f),
        TreeProp(12.2f, -12.2f, 4.4f),
        TreeProp(-12.2f, 12.2f, 4.2f),
        TreeProp(12.2f, 18.2f, 4.2f),
        // Courtyard tall cypress trees
        TreeProp(-27f, -22f, 6.2f, isCypress = true),
        TreeProp(-27f, -32f, 6.4f, isCypress = true),
        TreeProp(27f, -22f, 6.2f, isCypress = true),
        TreeProp(27f, -32f, 6.4f, isCypress = true),
        TreeProp(-7.5f, -33.5f, 5.6f, isCypress = true),
        TreeProp(7.5f, -33.5f, 5.6f, isCypress = true),
        // Wing trees
        TreeProp(-34.5f, -14.5f, 4.0f),
        TreeProp(34.5f, -14.5f, 4.0f),
        TreeProp(-34.5f, 17.5f, 4.0f),
        TreeProp(34.5f, 17.5f, 4.0f),
        // South Entrance Avenue
        TreeProp(-9.5f, 33.5f, 4.5f),
        TreeProp(9.5f, 33.5f, 4.5f)
    )

    val statues: List<StatueProp> = listOf(
        StatueProp(-10.5f, -27.5f, goldAccent = true),
        StatueProp(10.5f, -27.5f, goldAccent = true),
        StatueProp(-10.5f, 0f, goldAccent = false),
        StatueProp(10.5f, 0f, goldAccent = false),
        StatueProp(-26.5f, -27.5f, goldAccent = false),
        StatueProp(26.5f, -27.5f, goldAccent = false)
    )

    val benches: List<BenchProp> = listOf(
        BenchProp(-5.6f, 0f, 90f),
        BenchProp(5.6f, 0f, 90f),
        BenchProp(0f, 5.8f, 0f),
        BenchProp(-14f, -26.5f, 0f),
        BenchProp(14f, -26.5f, 0f),
        BenchProp(0f, 20.5f, 0f)
    )

    val carpets: List<CarpetProp> = listOf(
        // Grand emerald & crimson runner carpets connecting every wing
        CarpetProp(0f, -22f, 4.4f, 24f, floatArrayOf(0.11f, 0.42f, 0.34f)),
        CarpetProp(0f, 19f, 4.4f, 28f, floatArrayOf(0.56f, 0.16f, 0.24f)),
        CarpetProp(-21f, 0f, 24f, 4.2f, floatArrayOf(0.11f, 0.38f, 0.32f)),
        CarpetProp(21f, 0f, 24f, 4.2f, floatArrayOf(0.54f, 0.16f, 0.24f)),
        CarpetProp(0f, -27.5f, 14f, 6.5f, floatArrayOf(0.46f, 0.14f, 0.22f))
    )

    val stanchions: List<StanchionProp> = listOf(
        // Around Legendary Crown in North Courtyard
        StanchionProp(-2.4f, -25.1f, 2.4f, -25.1f),
        StanchionProp(-2.4f, -29.9f, 2.4f, -29.9f),
        // Around Golden Sneaker & Tourbillon
        StanchionProp(4.6f, -10.2f, 8.4f, -10.2f),
        StanchionProp(-8.4f, -10.2f, -4.6f, -10.2f)
    )

    // Connected Waypoint Navigation Graph covering Atrium, Both Wings, Courtyard, and South Lobby
    val navNodes: List<NavNode> = listOf(
        // Atrium ring around fountain (0..7)
        NavNode(0, 0f, -8.5f, listOf(1, 7, 8, 12)),
        NavNode(1, 8.5f, -8.5f, listOf(0, 2, 18)),
        NavNode(2, 11.5f, 0f, listOf(1, 3, 19)),
        NavNode(3, 8.5f, 8.5f, listOf(2, 4, 20)),
        NavNode(4, 0f, 8.5f, listOf(3, 5, 24)),
        NavNode(5, -8.5f, 8.5f, listOf(4, 6, 15)),
        NavNode(6, -11.5f, 0f, listOf(5, 7, 14)),
        NavNode(7, -8.5f, -8.5f, listOf(6, 0, 13)),
        // North Courtyard (8..12)
        NavNode(8, 0f, -18.5f, listOf(0, 9, 10)),
        NavNode(9, -15f, -24.5f, listOf(8, 11, 13)),
        NavNode(10, 15f, -24.5f, listOf(8, 12, 18)),
        NavNode(11, -18f, -31.5f, listOf(9, 12)),
        NavNode(12, 0f, -32.5f, listOf(0, 11, 10)),
        // West Wing (13..17)
        NavNode(13, -23f, -18.5f, listOf(7, 9, 16)),
        NavNode(14, -18f, 0f, listOf(6, 16, 17)),
        NavNode(15, -18f, 14f, listOf(5, 17, 25)),
        NavNode(16, -26f, -9f, listOf(13, 14, 17)),
        NavNode(17, -28f, 12f, listOf(14, 15, 16)),
        // East Wing (18..22)
        NavNode(18, 23f, -18.5f, listOf(1, 10, 21)),
        NavNode(19, 18f, 0f, listOf(2, 21, 22)),
        NavNode(20, 18f, 14f, listOf(3, 22, 26)),
        NavNode(21, 26f, -9f, listOf(18, 19, 22)),
        NavNode(22, 28f, 12f, listOf(19, 20, 21)),
        // South Entrance & Lobby (23..26)
        NavNode(23, 0f, 30f, listOf(24, 25, 26)),
        NavNode(24, 0f, 19f, listOf(4, 23, 25, 26)),
        NavNode(25, -11f, 22f, listOf(15, 23, 24)),
        NavNode(26, 14f, 22f, listOf(20, 23, 24))
    )

    val patrolWaypoints: List<Pair<Float, Float>> = navNodes.map { it.x to it.z }

    fun nearestNavNodeId(x: Float, z: Float): Int {
        var bestId = 0
        var bestD = Float.MAX_VALUE
        for (n in navNodes) {
            val d = (n.x - x) * (n.x - x) + (n.z - z) * (n.z - z)
            if (d < bestD) {
                bestD = d
                bestId = n.id
            }
        }
        return bestId
    }

    /**
     * BFS shortest next-hop through connected gallery doorways so NPCs & Guards
     * route smoothly across wings and never slam straight into divider walls.
     */
    fun nextWaypointToward(fromX: Float, fromZ: Float, goalX: Float, goalZ: Float): Pair<Float, Float> {
        val start = nearestNavNodeId(fromX, fromZ)
        val goal = nearestNavNodeId(goalX, goalZ)
        if (start == goal) return goalX to goalZ

        val visited = BooleanArray(navNodes.size)
        val firstHop = IntArray(navNodes.size) { -1 }
        val queue = ArrayDeque<Int>()
        visited[start] = true
        for (nb in navNodes[start].neighbors) {
            if (!visited[nb]) {
                visited[nb] = true
                firstHop[nb] = nb
                queue.add(nb)
            }
        }
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            if (cur == goal) {
                val hop = firstHop[cur]
                return if (hop in navNodes.indices) navNodes[hop].x to navNodes[hop].z else goalX to goalZ
            }
            for (nb in navNodes[cur].neighbors) {
                if (!visited[nb]) {
                    visited[nb] = true
                    firstHop[nb] = firstHop[cur]
                    queue.add(nb)
                }
            }
        }
        return goalX to goalZ
    }

    fun resolveCollision(x: Float, z: Float, radius: Float = 0.55f, allowJailExit: Boolean = true): Pair<Float, Float> {
        var nx = x.coerceIn(-HALF_SIZE + radius, HALF_SIZE - radius)
        var nz = z.coerceIn(-HALF_SIZE + radius, HALF_SIZE - radius)

        for (w in walls) {
            if (w.isGlass && w.minX < -16f && w.maxZ > 22f && allowJailExit) continue
            val closestX = max(w.minX, min(nx, w.maxX))
            val closestZ = max(w.minZ, min(nz, w.maxZ))
            val dx = nx - closestX
            val dz = nz - closestZ
            if (dx * dx + dz * dz < radius * radius) {
                val overlapX = min(abs(nx - w.minX), abs(w.maxX - nx))
                val overlapZ = min(abs(nz - w.minZ), abs(w.maxZ - nz))
                if (overlapX < overlapZ) {
                    nx = if (abs(nx - w.minX) < abs(w.maxX - nx)) w.minX - radius else w.maxX + radius
                } else {
                    nz = if (abs(nz - w.minZ) < abs(w.maxZ - nz)) w.minZ - radius else w.maxZ + radius
                }
            }
        }

        // Fountain circular collision
        run {
            val dx = nx - FOUNTAIN_X
            val dz = nz - FOUNTAIN_Z
            val minD = FOUNTAIN_RADIUS + radius
            val dSq = dx * dx + dz * dz
            if (dSq < minD * minD && dSq > 0.0001f) {
                val d = sqrt(dSq)
                nx = FOUNTAIN_X + (dx / d) * minD
                nz = FOUNTAIN_Z + (dz / d) * minD
            }
        }

        // Flower bed planters
        for (fb in flowerBeds) {
            val hx = fb.w * 0.5f
            val hz = fb.d * 0.5f
            val closestX = max(fb.x - hx, min(nx, fb.x + hx))
            val closestZ = max(fb.z - hz, min(nz, fb.z + hz))
            val dx = nx - closestX
            val dz = nz - closestZ
            if (dx * dx + dz * dz < radius * radius) {
                val overlapX = min(abs(nx - (fb.x - hx)), abs((fb.x + hx) - nx))
                val overlapZ = min(abs(nz - (fb.z - hz)), abs((fb.z + hz) - nz))
                if (overlapX < overlapZ) {
                    nx = if (nx < fb.x) fb.x - hx - radius else fb.x + hx + radius
                } else {
                    nz = if (nz < fb.z) fb.z - hz - radius else fb.z + hz + radius
                }
            }
        }

        // Pedestal collision
        for (v in vaultSpots) {
            val dx = nx - v.x
            val dz = nz - v.z
            val minD = 0.85f + radius
            val dSq = dx * dx + dz * dz
            if (dSq < minD * minD && dSq > 0.0001f) {
                val d = sqrt(dSq)
                nx = v.x + (dx / d) * minD
                nz = v.z + (dz / d) * minD
            }
        }
        return nx to nz
    }

    fun hasLineOfSight(x1: Float, z1: Float, x2: Float, z2: Float): Boolean {
        val dist = hypot(x2 - x1, z2 - z1)
        if (dist < 0.5f) return true
        val dx = (x2 - x1) / dist
        val dz = (z2 - z1) / dist
        val clearDist = raycastWallDistance(x1, z1, dx, dz, dist, margin = 0.25f)
        return clearDist >= dist - 0.6f
    }

    fun raycastWallDistance(
        originX: Float,
        originZ: Float,
        dirX: Float,
        dirZ: Float,
        maxDist: Float,
        margin: Float = 0.45f
    ): Float {
        val step = 0.35f
        var d = step
        while (d <= maxDist) {
            val px = originX + dirX * d
            val pz = originZ + dirZ * d
            if (px <= -HALF_SIZE + margin || px >= HALF_SIZE - margin ||
                pz <= -HALF_SIZE + margin || pz >= HALF_SIZE - margin
            ) {
                return (d - step).coerceAtLeast(1.1f)
            }
            for (w in walls) {
                if (w.isGlass || w.height < 1.8f) continue
                if (px >= w.minX - margin && px <= w.maxX + margin &&
                    pz >= w.minZ - margin && pz <= w.maxZ + margin
                ) {
                    return (d - step).coerceAtLeast(1.1f)
                }
            }
            d += step
        }
        return maxDist
    }
}
