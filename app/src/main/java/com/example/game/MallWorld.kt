package com.example.game

import com.example.data.MallItemType
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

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
    val label: String,
    val itemType: MallItemType,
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

object MallWorld {
    const val HALF_SIZE = 26f
    const val WALL_HEIGHT = 8.5f
    const val JAIL_X = -19.5f
    const val JAIL_Z = 18.5f
    const val JAIL_RADIUS = 3.2f

    val walls: List<WallBox> = buildList {
        val creamWall = floatArrayOf(0.88f, 0.85f, 0.80f)
        val darkTrim = floatArrayOf(0.14f, 0.17f, 0.23f)
        val pillar = floatArrayOf(0.92f, 0.90f, 0.86f)
        val goldTrim = floatArrayOf(0.96f, 0.78f, 0.24f)
        val glass = floatArrayOf(0.55f, 0.86f, 0.95f)
        val booth = floatArrayOf(0.18f, 0.22f, 0.30f)

        // Outer mall perimeter
        add(WallBox(-HALF_SIZE - 1f, HALF_SIZE + 1f, -HALF_SIZE - 1f, -HALF_SIZE, WALL_HEIGHT, creamWall))
        add(WallBox(-HALF_SIZE - 1f, HALF_SIZE + 1f, HALF_SIZE, HALF_SIZE + 1f, WALL_HEIGHT, creamWall))
        add(WallBox(-HALF_SIZE - 1f, -HALF_SIZE, -HALF_SIZE - 1f, HALF_SIZE + 1f, WALL_HEIGHT, creamWall))
        add(WallBox(HALF_SIZE, HALF_SIZE + 1f, -HALF_SIZE - 1f, HALF_SIZE + 1f, WALL_HEIGHT, creamWall))

        // Grand Atrium marble columns (4 corners)
        val colOffsets = listOf(-8.5f, 8.5f)
        for (cx in colOffsets) {
            for (cz in colOffsets) {
                add(WallBox(cx - 0.9f, cx + 0.9f, cz - 0.9f, cz + 0.9f, WALL_HEIGHT, pillar))
                add(WallBox(cx - 1.05f, cx + 1.05f, cz - 1.05f, cz + 1.05f, 0.65f, darkTrim))
            }
        }

        // Boutique divider counters creating cover and sightlines
        // NW Sneaker Vault partition
        add(WallBox(-14.5f, -13.5f, -24f, -16f, 4.2f, darkTrim))
        add(WallBox(-24f, -17f, -12.5f, -11.5f, 3.8f, goldTrim))
        // NE Hype Bags partition
        add(WallBox(13.5f, 14.5f, -24f, -16f, 4.2f, darkTrim))
        add(WallBox(17f, 24f, -12.5f, -11.5f, 3.8f, floatArrayOf(0.08f, 0.85f, 0.65f)))
        // SE Crown Watches partition
        add(WallBox(13.5f, 14.5f, 16f, 24f, 4.2f, darkTrim))
        add(WallBox(17f, 24f, 11.5f, 12.5f, 3.8f, floatArrayOf(0.0f, 0.82f, 0.98f)))

        // Central promo kiosk island
        add(WallBox(-2.8f, 2.8f, -2.0f, 2.0f, 1.35f, darkTrim))
        add(WallBox(-2.5f, 2.5f, -1.7f, 1.7f, 2.6f, glass, isGlass = true))

        // Fitting room privacy walls (4 corners around central cross corridors)
        add(WallBox(-12.2f, -11.8f, -2.4f, 2.4f, 3.4f, booth))
        add(WallBox(11.8f, 12.2f, -2.4f, 2.4f, 3.4f, booth))
        add(WallBox(-2.4f, 2.4f, -13.2f, -12.8f, 3.4f, booth))
        add(WallBox(-2.4f, 2.4f, 12.8f, 13.2f, 3.4f, booth))

        // Security Holding Cell (SW corner) — glass & dark steel frame
        add(WallBox(-24f, -15f, 14.5f, 15.0f, 4.5f, glass, isGlass = true))
        add(WallBox(-15.0f, -14.5f, 14.5f, 24f, 4.5f, glass, isGlass = true))
        // Steel bars along cell front
        for (bx in listOf(-23f, -21.5f, -20f, -18.5f, -17f, -15.5f)) {
            add(WallBox(bx - 0.12f, bx + 0.12f, 14.4f, 14.9f, 4.5f, darkTrim))
        }
    }

    val vaultSpots: List<VaultSpot> = listOf(
        VaultSpot("vault_1", "Air Vault High", MallItemType.SNEAKER, -20.5f, -20.5f, floatArrayOf(1.0f, 0.78f, 0.24f)),
        VaultSpot("vault_2", "Volt Runner 01", MallItemType.SNEAKER, -18.0f, -16.0f, floatArrayOf(0.78f, 1.0f, 0.0f)),
        VaultSpot("vault_3", "Emerald Mini Tote", MallItemType.HANDBAG, 20.5f, -20.5f, floatArrayOf(0.18f, 0.9f, 0.54f)),
        VaultSpot("vault_4", "Obsidian Clutch", MallItemType.HANDBAG, 18.0f, -16.0f, floatArrayOf(1.0f, 0.23f, 0.36f)),
        VaultSpot("vault_5", "Crown Tourbillon", MallItemType.WATCH, 20.5f, 20.5f, floatArrayOf(0.0f, 0.90f, 1.0f)),
        VaultSpot("vault_6", "Sapphire Chrono", MallItemType.WATCH, 18.0f, 16.0f, floatArrayOf(0.70f, 0.42f, 1.0f))
    )

    val fittingRooms: List<FittingRoomSpot> = listOf(
        FittingRoomSpot("fit_w", "Fitting West", -10.3f, 0.0f, floatArrayOf(0.78f, 1.0f, 0.0f)),
        FittingRoomSpot("fit_e", "Fitting East", 10.3f, 0.0f, floatArrayOf(0.0f, 0.90f, 1.0f)),
        FittingRoomSpot("fit_n", "Fitting North", 0.0f, -11.2f, floatArrayOf(1.0f, 0.23f, 0.36f)),
        FittingRoomSpot("fit_s", "Fitting South", 0.0f, 11.2f, floatArrayOf(1.0f, 0.78f, 0.24f))
    )

    val exitGates: List<ExitGateSpot> = listOf(
        ExitGateSpot("exit_n", "NORTH EXIT", 0f, -24.8f),
        ExitGateSpot("exit_s", "SOUTH EXIT", 0f, 24.8f)
    )

    val neonSigns: List<NeonSign> = listOf(
        // Glowing store banners around the upper walls
        NeonSign(-19f, 6.4f, -25.8f, 9f, 1.2f, true, floatArrayOf(0.78f, 1.0f, 0.0f)),
        NeonSign(19f, 6.4f, -25.8f, 9f, 1.2f, true, floatArrayOf(0.18f, 0.9f, 0.54f)),
        NeonSign(19f, 6.4f, 25.8f, 9f, 1.2f, true, floatArrayOf(0.0f, 0.90f, 1.0f)),
        NeonSign(-19f, 6.4f, 25.8f, 9f, 1.2f, true, floatArrayOf(1.0f, 0.23f, 0.36f)),
        // North / South Exit arches
        NeonSign(0f, 5.4f, -25.7f, 6.5f, 1.1f, true, floatArrayOf(0.78f, 1.0f, 0.0f)),
        NeonSign(0f, 5.4f, 25.7f, 6.5f, 1.1f, true, floatArrayOf(0.78f, 1.0f, 0.0f)),
        // Atrium rings on sides
        NeonSign(-25.8f, 6.2f, 0f, 12f, 0.9f, false, floatArrayOf(0.0f, 0.90f, 1.0f)),
        NeonSign(25.8f, 6.2f, 0f, 12f, 0.9f, false, floatArrayOf(1.0f, 0.78f, 0.24f))
    )

    val patrolWaypoints: List<Pair<Float, Float>> = listOf(
        -16f to -16f, -6f to -18f, 6f to -18f, 16f to -16f,
        18f to -5f, 18f to 5f, 16f to 16f, 6f to 18f,
        -6f to 18f, -10f to 8f, -18f to -5f, -5f to -6f,
        5f to -6f, 5f to 6f, -5f to 6f
    )

    fun resolveCollision(x: Float, z: Float, radius: Float = 0.55f, allowJailExit: Boolean = true): Pair<Float, Float> {
        var nx = x.coerceIn(-HALF_SIZE + radius, HALF_SIZE - radius)
        var nz = z.coerceIn(-HALF_SIZE + radius, HALF_SIZE - radius)

        for (w in walls) {
            if (w.isGlass && w.maxZ > 14f && w.minX < -15f && allowJailExit) continue
            val closestX = max(w.minX, min(nx, w.maxX))
            val closestZ = max(w.minZ, min(nz, w.maxZ))
            val dx = nx - closestX
            val dz = nz - closestZ
            val distSq = dx * dx + dz * dz
            if (distSq < radius * radius) {
                val overlapX = min(abs(nx - w.minX), abs(w.maxX - nx))
                val overlapZ = min(abs(nz - w.minZ), abs(w.maxZ - nz))
                if (overlapX < overlapZ) {
                    nx = if (abs(nx - w.minX) < abs(w.maxX - nx)) w.minX - radius else w.maxX + radius
                } else {
                    nz = if (abs(nz - w.minZ) < abs(w.maxZ - nz)) w.minZ - radius else w.maxZ + radius
                }
            }
        }

        // Pedestal collision so player can't walk through glass cases
        for (v in vaultSpots) {
            val dx = nx - v.x
            val dz = nz - v.z
            val minD = 0.85f + radius
            val dSq = dx * dx + dz * dz
            if (dSq < minD * minD && dSq > 0.0001f) {
                val d = kotlin.math.sqrt(dSq)
                nx = v.x + (dx / d) * minD
                nz = v.z + (dz / d) * minD
            }
        }
        return nx to nz
    }

    /**
     * Steps along a 3D XZ ray from (originX, originZ) toward (dirX, dirZ) and returns
     * the maximum safe camera distance before hitting a solid wall or mall boundary.
     */
    fun raycastWallDistance(
        originX: Float,
        originZ: Float,
        dirX: Float,
        dirZ: Float,
        maxDist: Float,
        margin: Float = 0.45f
    ): Float {
        val step = 0.25f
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
