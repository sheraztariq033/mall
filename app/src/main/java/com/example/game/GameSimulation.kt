package com.example.game

import android.graphics.Bitmap
import com.example.data.MallItemType
import com.example.data.MatchRole
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

enum class VaultState { REAL, STOLEN_EMPTY, SWAPPED, EXPOSED }
enum class ActorState { ROAMING, BLENDING, DRAWING, JAILED, ESCAPED }
enum class NpcBehavior { BROWSING, SELFIE, PANIC_RECORDING, STAMPEDE }
enum class MallEvent(val banner: String) {
    NONE(""),
    FLASH_SALE("FLASH SALE SWARM — FREE COVER"),
    SELFIE_WALL("VIP SELFIE WAVE — LIGHTS FLASHING"),
    LOCKDOWN("LOCKDOWN — EXTRACT AT EXIT GATES")
}
enum class ContextActionType { NONE, STEAL, DRAW_FAKE, SWAP_FAKE, INSPECT_CASE, ARREST, RESCUE, EXTRACT }

data class ContextAction(
    val type: ContextActionType = ContextActionType.NONE,
    val targetId: String = "",
    val label: String = ""
)

data class SimVault(
    val spot: VaultSpot,
    var state: VaultState = VaultState.REAL,
    var thiefId: String = "",
    var forgeryGrade: String = "",
    var forgeryTitle: String = "",
    var matchScore: Int = 0,
    var fakeBitmap: Bitmap? = null,
    var fakeBase64: String = "",
    var textureDirty: Boolean = false
)

data class SimNpc(
    val id: Int,
    var x: Float,
    var z: Float,
    var vx: Float = 0f,
    var vz: Float = 0f,
    var yaw: Float,
    var targetX: Float,
    var targetZ: Float,
    var speed: Float,
    var walkPhase: Float,
    var speedNorm: Float = 0f,
    var heightScale: Float = 1f,
    val skinRgb: FloatArray,
    val hairRgb: FloatArray,
    val hoodieRgb: FloatArray,
    val pantsRgb: FloatArray,
    val shoeRgb: FloatArray,
    val hasBag: Boolean,
    val bagRgb: FloatArray,
    var behavior: NpcBehavior = NpcBehavior.BROWSING,
    var panicTimer: Float = 0f,
    var flashCooldown: Float = 0f,
    var isFlashing: Boolean = false
)

data class SimBot(
    val id: String,
    val name: String,
    val isCop: Boolean,
    var x: Float,
    var z: Float,
    var vx: Float = 0f,
    var vz: Float = 0f,
    var yaw: Float,
    var targetX: Float,
    var targetZ: Float,
    var state: ActorState = ActorState.ROAMING,
    var walkPhase: Float = 0f,
    var speedNorm: Float = 0f,
    var carryingRealType: MallItemType? = null,
    var carryingFake: Boolean = false,
    var actionCooldown: Float = 0f,
    val skinRgb: FloatArray,
    val hairRgb: FloatArray,
    val outfitRgb: FloatArray,
    val hatId: String,
    var lastBubble: String = "",
    var bubbleTimer: Float = 0f
)

data class RadarBlip(
    val x: Float,
    val z: Float,
    val kind: String
)

data class MatchHudState(
    val running: Boolean = false,
    val timeRemainingSec: Int = 240,
    val role: MatchRole = MatchRole.BOOTLEGGER,
    val strikes: Int = 0,
    val maxStrikes: Int = 3,
    val swappedCount: Int = 0,
    val totalVaults: Int = 6,
    val playerState: ActorState = ActorState.ROAMING,
    val isBlending: Boolean = false,
    val isSprinting: Boolean = false,
    val isCrouching: Boolean = false,
    val isGrounded: Boolean = true,
    val carryingItem: MallItemType? = null,
    val carryingFake: Boolean = false,
    val activeEvent: MallEvent = MallEvent.NONE,
    val panicActive: Boolean = false,
    val sirenFlash: Float = 0f,
    val contextAction: ContextAction = ContextAction(),
    val statusFeed: String = "Swipe a luxury vault item, then duck into a fitting room.",
    val activeCallout: String = "",
    val calloutTimer: Float = 0f,
    val playerX: Float = 0f,
    val playerZ: Float = 18f,
    val playerYaw: Float = 0f,
    val noiseRadius: Float = 0f,
    val radarBlips: List<RadarBlip> = emptyList(),
    val inspectingVault: SimVault? = null,
    val showForgeryStudioFor: MallItemType? = null,
    val forgeryTargetVaultId: String = "",
    val showJailbreak: Boolean = false,
    val matchFinished: Boolean = false,
    val winnerLabel: String = "",
    val playerWon: Boolean = false,
    val swapsByPlayer: Int = 0,
    val jailbreaksByPlayer: Int = 0,
    val arrestsByPlayer: Int = 0,
    val earnedBucks: Int = 0,
    val rpDelta: Int = 0,
    val fakesMade: List<ForgeryResult> = emptyList()
)

class GameSimulation(
    val playerRole: MatchRole,
    val playerHat: String = "hat_none",
    val playerOutfit: String = "outfit_street",
    private val audio: AudioFeedback? = null
) {
    val vaults: List<SimVault> = MallWorld.vaultSpots.map { SimVault(spot = it) }
    val npcs: MutableList<SimNpc> = mutableListOf()
    val bots: MutableList<SimBot> = mutableListOf()

    // Player physical state (real velocity, momentum, jump gravity, smooth body yaw)
    var playerX = 0f
    var playerZ = if (playerRole == MatchRole.MALL_COP) 2f else 20.5f
    var playerY = 0f
    var playerVx = 0f
    var playerVz = 0f
    var playerVy = 0f
    var playerGrounded = true
    var landingSquash = 0f

    var playerYaw = 0f          // camera orbit yaw (radians, 0 looks toward -Z)
    var playerBodyYaw = 0f      // articulated character facing yaw (smoothly turns into velocity)
    var playerPitch = 0.14f     // 3rd-person camera pitch elevation angle
    var playerSpeedNorm = 0f    // 0..1 normalized ground speed driving limb swing
    var playerLean = 0f         // forward lean pitch when accelerating/sprinting
    var playerTurnTilt = 0f     // subtle lateral roll when turning sharply
    var walkBobPhase = 0f

    // Smooth 3rd-person spring-arm camera distance
    var currentCamDist = 4.9f

    var playerState: ActorState = ActorState.ROAMING
    var isBlending = false
    var isSprinting = false
    var isCrouching = false
    var screenShake = 0f
    var sirenFlash = 0f
    var speedBoostTimer = 0f

    var carryingVaultId: String = ""
    var carryingItem: MallItemType? = null
    var carryingFake: ForgeryResult? = null
    val fakesMadeByPlayer = mutableListOf<ForgeryResult>()

    var moveInputX = 0f
    var moveInputY = 0f

    var timeRemaining = 240f
    var strikes = 0
    var activeEvent = MallEvent.NONE
    var eventTimer = 0f
    var nextEventAt = 185f
    var panicTimer = 0f

    var swapsByPlayer = 0
    var jailbreaksByPlayer = 0
    var arrestsByPlayer = 0
    var escapedByPlayer = false

    var statusFeed = if (playerRole == MatchRole.MALL_COP) {
        "Patrol the vaults on your Segway and inspect suspicious cases."
    } else {
        "Swipe a luxury vault item, then duck into a fitting room."
    }
    var activeCallout = ""
    var calloutTimer = 0f

    var matchFinished = false
    var winnerLabel = ""
    var playerWon = false
    var pendingForgeryFor: Pair<String, MallItemType>? = null
    var inspectingVault: SimVault? = null
    var lastContext = ContextAction()

    private var hudTickAccum = 0f

    // Palette of natural human skin tones and hair colors
    private val skinTones = listOf(
        floatArrayOf(0.95f, 0.80f, 0.69f),
        floatArrayOf(0.89f, 0.70f, 0.56f),
        floatArrayOf(0.76f, 0.55f, 0.40f),
        floatArrayOf(0.60f, 0.41f, 0.29f),
        floatArrayOf(0.45f, 0.29f, 0.20f)
    )
    private val hairColors = listOf(
        floatArrayOf(0.11f, 0.10f, 0.11f),
        floatArrayOf(0.28f, 0.18f, 0.12f),
        floatArrayOf(0.55f, 0.36f, 0.18f),
        floatArrayOf(0.78f, 0.62f, 0.36f),
        floatArrayOf(0.42f, 0.18f, 0.14f)
    )

    init {
        spawnCrowdNpcs(74)
        spawnMatchBots()
    }

    val playerOutfitRgb: FloatArray
        get() = when (playerOutfit) {
            "outfit_gold" -> floatArrayOf(0.95f, 0.76f, 0.24f)
            "outfit_ninja" -> floatArrayOf(0.18f, 0.17f, 0.25f)
            else -> if (playerRole == MatchRole.MALL_COP) {
                floatArrayOf(0.13f, 0.28f, 0.54f)
            } else {
                floatArrayOf(0.16f, 0.68f, 0.58f)
            }
        }

    private fun spawnCrowdNpcs(count: Int) {
        val hoodies = listOf(
            floatArrayOf(0.84f, 0.32f, 0.38f),
            floatArrayOf(0.20f, 0.56f, 0.80f),
            floatArrayOf(0.90f, 0.68f, 0.24f),
            floatArrayOf(0.55f, 0.40f, 0.82f),
            floatArrayOf(0.20f, 0.70f, 0.50f),
            floatArrayOf(0.88f, 0.88f, 0.90f),
            floatArrayOf(0.24f, 0.27f, 0.34f),
            floatArrayOf(0.88f, 0.46f, 0.22f),
            floatArrayOf(0.68f, 0.32f, 0.48f),
            floatArrayOf(0.36f, 0.52f, 0.44f)
        )
        val pants = listOf(
            floatArrayOf(0.16f, 0.18f, 0.24f),
            floatArrayOf(0.24f, 0.34f, 0.50f),
            floatArrayOf(0.34f, 0.31f, 0.28f),
            floatArrayOf(0.20f, 0.22f, 0.26f)
        )
        val shoes = listOf(
            floatArrayOf(0.92f, 0.92f, 0.94f),
            floatArrayOf(0.16f, 0.18f, 0.22f),
            floatArrayOf(0.84f, 0.32f, 0.34f),
            floatArrayOf(0.20f, 0.68f, 0.54f)
        )
        val bags = listOf(
            floatArrayOf(0.92f, 0.76f, 0.24f),
            floatArrayOf(0.90f, 0.34f, 0.40f),
            floatArrayOf(0.22f, 0.68f, 0.82f),
            floatArrayOf(0.24f, 0.74f, 0.56f)
        )
        for (i in 0 until count) {
            val wp = MallWorld.patrolWaypoints[i % MallWorld.patrolWaypoints.size]
            val sx = wp.first + (Random.nextFloat() - 0.5f) * 8f
            val sz = wp.second + (Random.nextFloat() - 0.5f) * 8f
            val (rx, rz) = MallWorld.resolveCollision(sx, sz, 0.45f)
            val nextWp = MallWorld.patrolWaypoints[(i + 3) % MallWorld.patrolWaypoints.size]
            npcs.add(
                SimNpc(
                    id = i,
                    x = rx,
                    z = rz,
                    yaw = Random.nextFloat() * 6.28f,
                    targetX = nextWp.first + (Random.nextFloat() - 0.5f) * 4f,
                    targetZ = nextWp.second + (Random.nextFloat() - 0.5f) * 4f,
                    speed = 1.6f + Random.nextFloat() * 1.15f,
                    walkPhase = Random.nextFloat() * 6.28f,
                    heightScale = 0.92f + (i % 7) * 0.025f,
                    skinRgb = skinTones[i % skinTones.size],
                    hairRgb = hairColors[(i * 3) % hairColors.size],
                    hoodieRgb = hoodies[i % hoodies.size],
                    pantsRgb = pants[i % pants.size],
                    shoeRgb = shoes[(i * 2) % shoes.size],
                    hasBag = i % 2 == 0,
                    bagRgb = bags[i % bags.size],
                    behavior = if (i % 7 == 0) NpcBehavior.SELFIE else NpcBehavior.BROWSING
                )
            )
        }
    }

    private fun spawnMatchBots() {
        val thiefCount = if (playerRole == MatchRole.BOOTLEGGER) 5 else 6
        val copCount = if (playerRole == MatchRole.MALL_COP) 1 else 2
        val thiefNames = listOf("VoltGhost", "ScribbleKid", "SwooshFan", "LaceBandit", "BoxSwapper", "HypeMime")
        val copNames = listOf("SargeSegway", "OfficerFlash")
        val hats = listOf("hat_none", "hat_cone", "hat_bucket", "hat_siren")

        for (i in 0 until thiefCount) {
            val wp = MallWorld.patrolWaypoints[(i * 2) % MallWorld.patrolWaypoints.size]
            bots.add(
                SimBot(
                    id = "bot_thief_$i",
                    name = thiefNames[i % thiefNames.size],
                    isCop = false,
                    x = wp.first + 1.2f,
                    z = wp.second - 1.2f,
                    yaw = Random.nextFloat() * 6.28f,
                    targetX = MallWorld.vaultSpots[i % MallWorld.vaultSpots.size].x,
                    targetZ = MallWorld.vaultSpots[i % MallWorld.vaultSpots.size].z,
                    skinRgb = skinTones[(i + 1) % skinTones.size],
                    hairRgb = hairColors[(i + 2) % hairColors.size],
                    outfitRgb = floatArrayOf(0.28f + (i % 3) * 0.22f, 0.36f + (i % 2) * 0.14f, 0.72f - (i % 2) * 0.30f),
                    hatId = hats[i % hats.size]
                )
            )
        }
        for (i in 0 until copCount) {
            bots.add(
                SimBot(
                    id = "bot_cop_$i",
                    name = copNames[i % copNames.size],
                    isCop = true,
                    x = if (i == 0) -6f else 6f,
                    z = if (i == 0) -4f else 4f,
                    yaw = 0f,
                    targetX = MallWorld.vaultSpots[i * 2].x,
                    targetZ = MallWorld.vaultSpots[i * 2].z,
                    skinRgb = skinTones[(i + 2) % skinTones.size],
                    hairRgb = hairColors[0],
                    outfitRgb = floatArrayOf(0.11f, 0.24f, 0.52f),
                    hatId = "hat_siren"
                )
            )
        }
    }

    fun requestJump() {
        if (playerState == ActorState.DRAWING || playerState == ActorState.JAILED || pendingForgeryFor != null) return
        if (playerGrounded) {
            playerVy = if (playerRole == MatchRole.MALL_COP) 5.8f else 7.4f
            playerGrounded = false
            landingSquash = -0.14f
            audio?.playQuickChatPing()
        }
    }

    fun step(dtRaw: Float): Boolean {
        if (matchFinished) return false
        val dt = dtRaw.coerceIn(0.001f, 0.05f)

        timeRemaining = (timeRemaining - dt).coerceAtLeast(0f)
        if (screenShake > 0f) screenShake = (screenShake - dt * 2.5f).coerceAtLeast(0f)
        if (sirenFlash > 0f) sirenFlash = (sirenFlash - dt * 0.6f).coerceAtLeast(0f)
        if (speedBoostTimer > 0f) speedBoostTimer = (speedBoostTimer - dt).coerceAtLeast(0f)
        if (calloutTimer > 0f) calloutTimer = (calloutTimer - dt).coerceAtLeast(0f)
        landingSquash += (0f - landingSquash) * (1f - kotlin.math.exp(-12f * dt))

        if (panicTimer > 0f) {
            panicTimer = (panicTimer - dt).coerceAtLeast(0f)
            if (panicTimer > 0f && Random.nextFloat() < dt * 2.5f) {
                audio?.playShutterBurst()
            }
        }

        // Dynamic Mall Events
        if (timeRemaining <= 60f && activeEvent != MallEvent.LOCKDOWN) {
            activeEvent = MallEvent.LOCKDOWN
            statusFeed = "LOCKDOWN! Exits glowing — extract now."
            audio?.playQuickChatPing()
        } else if (timeRemaining <= nextEventAt && timeRemaining > 65f) {
            activeEvent = if (Random.nextBoolean()) MallEvent.FLASH_SALE else MallEvent.SELFIE_WALL
            eventTimer = 22f
            nextEventAt -= 55f
            statusFeed = activeEvent.banner
            audio?.playQuickChatPing()
            triggerEventBehavior(activeEvent)
        }
        if (eventTimer > 0f && activeEvent != MallEvent.LOCKDOWN) {
            eventTimer -= dt
            if (eventTimer <= 0f) activeEvent = MallEvent.NONE
        }

        // --- Player Physics (momentum, friction, jump gravity, smooth body yaw) ---
        if (playerState != ActorState.DRAWING && playerState != ActorState.JAILED && pendingForgeryFor == null) {
            val maxSpeed = when {
                playerRole == MatchRole.MALL_COP -> if (isSprinting) 8.6f else 6.0f
                isBlending -> 2.3f
                isCrouching -> 3.0f
                isSprinting -> 7.8f
                else -> 4.9f
            } * if (speedBoostTimer > 0f) 1.32f else 1f

            val forwardX = -sin(playerYaw)
            val forwardZ = -cos(playerYaw)
            val rightX = cos(playerYaw)
            val rightZ = -sin(playerYaw)

            val rawLen = hypot(moveInputX, moveInputY).coerceAtMost(1f)
            val desiredVx: Float
            val desiredVz: Float
            if (rawLen > 0.06f) {
                val dirX = forwardX * (-moveInputY) + rightX * moveInputX
                val dirZ = forwardZ * (-moveInputY) + rightZ * moveInputX
                val nLen = hypot(dirX, dirZ).coerceAtLeast(0.001f)
                desiredVx = (dirX / nLen) * maxSpeed * rawLen
                desiredVz = (dirZ / nLen) * maxSpeed * rawLen
            } else {
                desiredVx = 0f
                desiredVz = 0f
            }

            // Smooth acceleration & ground friction (slightly slipperier in air)
            val accelRate = if (playerGrounded) {
                if (rawLen > 0.06f) 12.5f else 10.5f
            } else {
                3.2f
            }
            val blend = 1f - kotlin.math.exp(-accelRate * dt)
            playerVx += (desiredVx - playerVx) * blend
            playerVz += (desiredVz - playerVz) * blend

            // Integrate XZ position + world collision (bounce/slide stop)
            val nextX = playerX + playerVx * dt
            val nextZ = playerZ + playerVz * dt
            val (rx, rz) = MallWorld.resolveCollision(nextX, nextZ, 0.48f, allowJailExit = true)
            if (abs(rx - nextX) > 0.02f) playerVx *= 0.25f
            if (abs(rz - nextZ) > 0.02f) playerVz *= 0.25f
            playerX = rx
            playerZ = rz

            // Vertical Jump & Gravity Physics
            if (!playerGrounded || playerVy != 0f) {
                playerVy -= 19.5f * dt
                playerY += playerVy * dt
                if (playerY <= 0f) {
                    playerY = 0f
                    if (playerVy < -3.0f) {
                        landingSquash = 0.16f
                    }
                    playerVy = 0f
                    playerGrounded = true
                }
            }

            // Compute ground speed, gait cycle, lean, and smooth body turn
            val speed = hypot(playerVx, playerVz)
            playerSpeedNorm = (speed / 7.8f).coerceIn(0f, 1.15f)
            if (speed > 0.28f) {
                val targetYaw = atan2(-playerVx, -playerVz)
                val diff = normalizeAngle(targetYaw - playerBodyYaw)
                val turnStep = (1f - kotlin.math.exp(-11.5f * dt)) * diff
                playerBodyYaw = normalizeAngle(playerBodyYaw + turnStep)
                playerTurnTilt += ((diff * 0.22f).coerceIn(-0.18f, 0.18f) - playerTurnTilt) * (1f - kotlin.math.exp(-10f * dt))
                walkBobPhase += dt * (2.6f + speed * 1.45f)
            } else {
                playerTurnTilt *= (1f - kotlin.math.exp(-10f * dt))
                walkBobPhase += dt * 1.6f
            }
            val targetLean = if (playerRole == MatchRole.MALL_COP) {
                (speed / 9f) * 0.16f
            } else {
                (speed / 8f) * 0.18f
            }
            playerLean += (targetLean - playerLean) * (1f - kotlin.math.exp(-9f * dt))
        } else {
            playerVx = 0f
            playerVz = 0f
            playerSpeedNorm = 0f
            playerLean = 0f
        }

        updateNpcs(dt)
        updateBots(dt)
        resolveCharacterSeparations(dt)
        updateContextAction()
        checkEndConditions()

        hudTickAccum += dt
        if (hudTickAccum >= 0.08f) {
            hudTickAccum = 0f
            return true
        }
        return false
    }

    /**
     * Solid circle-vs-circle character separation with elastic pushback impulses
     * so humans physically bump and weave around each other instead of ghosting.
     */
    private fun resolveCharacterSeparations(dt: Float) {
        val playerRadius = 0.48f
        val npcRadius = 0.38f

        // Player vs NPCs (gentle crowd jostling)
        if (playerState != ActorState.JAILED && playerY < 1.2f) {
            for (npc in npcs) {
                val dx = playerX - npc.x
                val dz = playerZ - npc.z
                val minD = playerRadius + npcRadius
                val dSq = dx * dx + dz * dz
                if (dSq < minD * minD && dSq > 0.0001f) {
                    val d = sqrt(dSq)
                    val nx = dx / d
                    val nz = dz / d
                    val pen = minD - d
                    // Push player slightly, shove shopper more noticeably
                    playerX += nx * pen * 0.32f
                    playerZ += nz * pen * 0.32f
                    npc.x -= nx * pen * 0.68f
                    npc.z -= nz * pen * 0.68f
                    npc.vx -= nx * (pen * 4.5f + hypot(playerVx, playerVz) * 0.28f) * dt * 8f
                    npc.vz -= nz * (pen * 4.5f + hypot(playerVx, playerVz) * 0.28f) * dt * 8f
                }
            }
        }

        // Player vs Bots
        if (playerState != ActorState.JAILED && playerY < 1.3f) {
            for (bot in bots) {
                if (bot.state == ActorState.ESCAPED || bot.state == ActorState.JAILED) continue
                val dx = playerX - bot.x
                val dz = playerZ - bot.z
                val minD = playerRadius + 0.46f
                val dSq = dx * dx + dz * dz
                if (dSq < minD * minD && dSq > 0.0001f) {
                    val d = sqrt(dSq)
                    val nx = dx / d
                    val nz = dz / d
                    val pen = minD - d
                    playerX += nx * pen * 0.5f
                    playerZ += nz * pen * 0.5f
                    bot.x -= nx * pen * 0.5f
                    bot.z -= nz * pen * 0.5f
                    bot.vx -= nx * 1.8f
                    bot.vz -= nz * 1.8f
                }
            }
        }

        // NPC vs nearby NPC separation (keeps crowds natural and unstacked)
        val nCount = npcs.size
        for (i in 0 until nCount) {
            val a = npcs[i]
            for (j in i + 1 until nCount) {
                val b = npcs[j]
                val dx = a.x - b.x
                if (abs(dx) > 0.85f) continue
                val dz = a.z - b.z
                if (abs(dz) > 0.85f) continue
                val minD = npcRadius * 2f
                val dSq = dx * dx + dz * dz
                if (dSq < minD * minD && dSq > 0.0001f) {
                    val d = sqrt(dSq)
                    val nx = dx / d
                    val nz = dz / d
                    val push = (minD - d) * 0.42f
                    a.x += nx * push
                    a.z += nz * push
                    b.x -= nx * push
                    b.z -= nz * push
                }
            }
        }
    }

    private fun triggerEventBehavior(event: MallEvent) {
        val focus = MallWorld.vaultSpots.random()
        npcs.forEachIndexed { idx, npc ->
            if (event == MallEvent.FLASH_SALE && idx % 2 == 0) {
                npc.targetX = focus.x + (Random.nextFloat() - 0.5f) * 6f
                npc.targetZ = focus.z + (Random.nextFloat() - 0.5f) * 6f
            } else if (event == MallEvent.SELFIE_WALL && idx % 2 == 0) {
                npc.targetX = (Random.nextFloat() - 0.5f) * 8f
                npc.targetZ = (Random.nextFloat() - 0.5f) * 8f
                npc.behavior = NpcBehavior.SELFIE
            }
        }
    }

    fun triggerPanicStampede(originX: Float, originZ: Float, reason: String) {
        strikes = (strikes + 1).coerceAtMost(3)
        panicTimer = 9.5f
        sirenFlash = 1.0f
        screenShake = 1.0f
        statusFeed = "STRIKE $strikes/3 — $reason"
        audio?.playWrongArrestSiren()

        for (npc in npcs) {
            val dist = hypot(npc.x - originX, npc.z - originZ)
            if (dist < 22f) {
                npc.behavior = if (Random.nextBoolean()) NpcBehavior.PANIC_RECORDING else NpcBehavior.STAMPEDE
                npc.panicTimer = 8f + Random.nextFloat() * 4f
                val awayX = (npc.x - originX) / (dist.coerceAtLeast(0.5f))
                val awayZ = (npc.z - originZ) / (dist.coerceAtLeast(0.5f))
                // Physical knockback shockwave impulse!
                val impulse = ((1f - dist / 22f) * 7.5f).coerceAtLeast(2.0f)
                npc.vx += awayX * impulse
                npc.vz += awayZ * impulse
                npc.targetX = (npc.x + awayX * 14f).coerceIn(-23f, 23f)
                npc.targetZ = (npc.z + awayZ * 14f).coerceIn(-23f, 23f)
            }
        }

        if (strikes >= 3) {
            finishMatch("BOOTLEGGERS", "3 WRONG ARRESTS — LAWSUIT WIN!")
        }
    }

    private fun updateNpcs(dt: Float) {
        for (npc in npcs) {
            if (npc.panicTimer > 0f) {
                npc.panicTimer -= dt
                npc.flashCooldown -= dt
                if (npc.flashCooldown <= 0f) {
                    npc.isFlashing = npc.behavior == NpcBehavior.PANIC_RECORDING
                    npc.flashCooldown = 0.35f + Random.nextFloat() * 0.45f
                } else if (npc.flashCooldown < 0.2f) {
                    npc.isFlashing = false
                }
                if (npc.panicTimer <= 0f) {
                    npc.behavior = NpcBehavior.BROWSING
                    npc.isFlashing = false
                }
            } else {
                npc.isFlashing = npc.behavior == NpcBehavior.SELFIE && (sin(npc.walkPhase * 2f) > 0.96f)
            }

            val spd = if (npc.behavior == NpcBehavior.STAMPEDE) npc.speed * 2.4f else npc.speed
            val dx = npc.targetX - npc.x
            val dz = npc.targetZ - npc.z
            val d = hypot(dx, dz)
            val desVx: Float
            val desVz: Float
            if (d < 1.1f) {
                val wp = MallWorld.patrolWaypoints[Random.nextInt(MallWorld.patrolWaypoints.size)]
                npc.targetX = wp.first + (Random.nextFloat() - 0.5f) * 6f
                npc.targetZ = wp.second + (Random.nextFloat() - 0.5f) * 6f
                desVx = 0f
                desVz = 0f
            } else {
                desVx = (dx / d) * spd
                desVz = (dz / d) * spd
            }

            // Velocity smoothing preserves radial knockback impulses!
            val blend = 1f - kotlin.math.exp(-4.5f * dt)
            npc.vx += (desVx - npc.vx) * blend
            npc.vz += (desVz - npc.vz) * blend

            val (rx, rz) = MallWorld.resolveCollision(npc.x + npc.vx * dt, npc.z + npc.vz * dt, 0.40f)
            npc.x = rx
            npc.z = rz
            val curSpd = hypot(npc.vx, npc.vz)
            npc.speedNorm = (curSpd / 4.2f).coerceIn(0f, 1.2f)
            if (curSpd > 0.22f) {
                val targetYaw = atan2(-npc.vx, -npc.vz)
                npc.yaw = normalizeAngle(npc.yaw + normalizeAngle(targetYaw - npc.yaw) * (1f - kotlin.math.exp(-7f * dt)))
                npc.walkPhase += dt * (2.2f + curSpd * 1.65f)
            } else {
                npc.walkPhase += dt * 1.2f
            }
        }
    }

    private fun updateBots(dt: Float) {
        for (bot in bots) {
            if (bot.bubbleTimer > 0f) bot.bubbleTimer -= dt
            if (bot.actionCooldown > 0f) bot.actionCooldown -= dt
            if (bot.state == ActorState.ESCAPED) continue

            if (bot.state == ActorState.JAILED) {
                if (bot.actionCooldown <= 0f) {
                    bot.state = ActorState.ROAMING
                    bot.x = -12f
                    bot.z = 12f
                    bot.lastBubble = "Busted out!"
                    bot.bubbleTimer = 3f
                }
                continue
            }

            if (bot.isCop) {
                val spd = 4.6f
                val dx = bot.targetX - bot.x
                val dz = bot.targetZ - bot.z
                val d = hypot(dx, dz)
                val desVx: Float
                val desVz: Float
                if (d < 1.3f) {
                    val vSpot = MallWorld.vaultSpots.random()
                    bot.targetX = vSpot.x + (Random.nextFloat() - 0.5f) * 3f
                    bot.targetZ = vSpot.z + (Random.nextFloat() - 0.5f) * 3f
                    desVx = 0f
                    desVz = 0f
                } else {
                    desVx = (dx / d) * spd
                    desVz = (dz / d) * spd
                }
                val blend = 1f - kotlin.math.exp(-6.5f * dt)
                bot.vx += (desVx - bot.vx) * blend
                bot.vz += (desVz - bot.vz) * blend
                val (rx, rz) = MallWorld.resolveCollision(bot.x + bot.vx * dt, bot.z + bot.vz * dt, 0.52f)
                bot.x = rx; bot.z = rz
                val curSpd = hypot(bot.vx, bot.vz)
                bot.speedNorm = (curSpd / 5f).coerceIn(0f, 1.1f)
                if (curSpd > 0.2f) {
                    val targetYaw = atan2(-bot.vx, -bot.vz)
                    bot.yaw = normalizeAngle(bot.yaw + normalizeAngle(targetYaw - bot.yaw) * (1f - kotlin.math.exp(-8f * dt)))
                    bot.walkPhase += dt * 4f
                }

                if (playerRole == MatchRole.BOOTLEGGER && playerState == ActorState.ROAMING && !isBlending && bot.actionCooldown <= 0f) {
                    val pDist = hypot(playerX - bot.x, playerZ - bot.z)
                    if (pDist < 2.6f && playerY < 1.0f && (carryingItem != null || isSprinting)) {
                        jailPlayer()
                        bot.actionCooldown = 12f
                        bot.lastBubble = "Freeze! Caught ya!"
                        bot.bubbleTimer = 3f
                    }
                }
                if (strikes < 2 && bot.actionCooldown <= 0f && Random.nextFloat() < dt * 0.015f) {
                    bot.actionCooldown = 18f
                    bot.lastBubble = "Hey, stop right there!"
                    bot.bubbleTimer = 3f
                    triggerPanicStampede(bot.x, bot.z, "${bot.name} tackled an innocent shopper!")
                }
            } else {
                val spd = 3.7f
                val dx = bot.targetX - bot.x
                val dz = bot.targetZ - bot.z
                val d = hypot(dx, dz)
                var desVx = 0f
                var desVz = 0f
                if (d < 1.4f && bot.actionCooldown <= 0f) {
                    val realVault = vaults.firstOrNull { it.state == VaultState.REAL }
                    if (bot.carryingRealType == null && realVault != null && Random.nextFloat() < 0.35f) {
                        bot.carryingRealType = realVault.spot.itemType
                        bot.carryingFake = false
                        val fit = MallWorld.fittingRooms.random()
                        bot.targetX = fit.x
                        bot.targetZ = fit.z
                        bot.actionCooldown = 4f
                    } else if (bot.carryingRealType != null && !bot.carryingFake) {
                        bot.carryingFake = true
                        val targetVault = vaults.firstOrNull { it.state == VaultState.REAL }
                        if (targetVault != null) {
                            bot.targetX = targetVault.spot.x
                            bot.targetZ = targetVault.spot.z
                        }
                        bot.actionCooldown = 5f
                    } else if (bot.carryingFake && realVault != null) {
                        val res = ForgeryBitmapHelper.renderForgery(
                            realVault.spot.itemType,
                            listOf(
                                ForgeryStroke(
                                    listOf(0.2f to 0.5f, 0.45f to 0.3f, 0.72f to 0.62f, 0.32f to 0.65f),
                                    android.graphics.Color.parseColor("#2CE5A7"),
                                    0.06f,
                                    BrushStyle.SHARPIE
                                )
                            ),
                            listOf(ForgerySticker("😂", 0.52f, 0.48f))
                        )
                        realVault.state = VaultState.SWAPPED
                        realVault.thiefId = bot.id
                        realVault.forgeryGrade = res.grade
                        realVault.forgeryTitle = "${bot.name}'s ${res.title}"
                        realVault.matchScore = res.matchScore
                        realVault.fakeBitmap = res.bitmap
                        realVault.fakeBase64 = res.base64Jpeg
                        realVault.textureDirty = true
                        bot.carryingRealType = null
                        bot.carryingFake = false
                        bot.actionCooldown = 9f
                        bot.lastBubble = "Fake placed!"
                        bot.bubbleTimer = 2.5f
                        statusFeed = "${bot.name} swapped ${realVault.spot.label} with a fake."
                    } else {
                        val wp = MallWorld.patrolWaypoints.random()
                        bot.targetX = wp.first
                        bot.targetZ = wp.second
                        bot.actionCooldown = 2f
                    }
                } else if (d > 0.25f) {
                    desVx = (dx / d) * spd
                    desVz = (dz / d) * spd
                }
                val blend = 1f - kotlin.math.exp(-6.5f * dt)
                bot.vx += (desVx - bot.vx) * blend
                bot.vz += (desVz - bot.vz) * blend
                val (rx, rz) = MallWorld.resolveCollision(bot.x + bot.vx * dt, bot.z + bot.vz * dt, 0.48f)
                bot.x = rx; bot.z = rz
                val curSpd = hypot(bot.vx, bot.vz)
                bot.speedNorm = (curSpd / 4.2f).coerceIn(0f, 1.15f)
                if (curSpd > 0.22f) {
                    val targetYaw = atan2(-bot.vx, -bot.vz)
                    bot.yaw = normalizeAngle(bot.yaw + normalizeAngle(targetYaw - bot.yaw) * (1f - kotlin.math.exp(-8f * dt)))
                    bot.walkPhase += dt * (2.5f + curSpd * 1.6f)
                }
            }
        }
    }

    private fun updateContextAction() {
        if (playerState == ActorState.JAILED || playerState == ActorState.DRAWING) {
            lastContext = ContextAction()
            return
        }

        if (playerRole == MatchRole.BOOTLEGGER) {
            val swapped = vaults.count { it.state == VaultState.SWAPPED || it.state == VaultState.EXPOSED }
            if (activeEvent == MallEvent.LOCKDOWN || swapped >= 3 || carryingFake != null) {
                for (gate in MallWorld.exitGates) {
                    if (hypot(playerX - gate.x, playerZ - gate.z) < 4.2f) {
                        lastContext = ContextAction(ContextActionType.EXTRACT, gate.id, "ESCAPE MALL")
                        return
                    }
                }
            }
            if (carryingItem != null && carryingFake == null) {
                for (fit in MallWorld.fittingRooms) {
                    if (hypot(playerX - fit.x, playerZ - fit.z) < 3.8f) {
                        lastContext = ContextAction(ContextActionType.DRAW_FAKE, fit.id, "DRAW FAKE")
                        return
                    }
                }
            }
            if (carryingFake != null) {
                val targetVault = vaults.firstOrNull {
                    it.spot.id == carryingVaultId && hypot(playerX - it.spot.x, playerZ - it.spot.z) < 4.4f
                } ?: vaults.firstOrNull {
                    it.state == VaultState.REAL && hypot(playerX - it.spot.x, playerZ - it.spot.z) < 4.4f
                }
                if (targetVault != null) {
                    lastContext = ContextAction(ContextActionType.SWAP_FAKE, targetVault.spot.id, "SWAP FAKE")
                    return
                }
            }
            if (carryingItem == null) {
                val realVault = vaults.firstOrNull {
                    it.state == VaultState.REAL && hypot(playerX - it.spot.x, playerZ - it.spot.z) < 4.4f
                }
                if (realVault != null) {
                    lastContext = ContextAction(ContextActionType.STEAL, realVault.spot.id, "STEAL ${realVault.spot.itemType.priceLabel}")
                    return
                }
            }
            val jailedBot = bots.firstOrNull { it.state == ActorState.JAILED && hypot(playerX - it.x, playerZ - it.z) < 4.5f }
            if (jailedBot != null) {
                lastContext = ContextAction(ContextActionType.RESCUE, jailedBot.id, "RESCUE ${jailedBot.name}")
                return
            }
        } else {
            val nearVault = vaults.firstOrNull { hypot(playerX - it.spot.x, playerZ - it.spot.z) < 4.2f && it.state == VaultState.SWAPPED }
            if (nearVault != null) {
                lastContext = ContextAction(ContextActionType.INSPECT_CASE, nearVault.spot.id, "INSPECT CASE")
                return
            }
            val nearBot = bots.firstOrNull { !it.isCop && it.state != ActorState.JAILED && hypot(playerX - it.x, playerZ - it.z) < 3.4f }
            if (nearBot != null) {
                lastContext = ContextAction(ContextActionType.ARREST, nearBot.id, "ARREST ${nearBot.name}")
                return
            }
            val nearNpc = npcs.firstOrNull { hypot(playerX - it.x, playerZ - it.z) < 2.8f }
            if (nearNpc != null) {
                lastContext = ContextAction(ContextActionType.ARREST, "npc_${nearNpc.id}", "ARREST SHOPPER")
                return
            }
        }
        lastContext = ContextAction()
    }

    fun triggerAction() {
        val action = lastContext
        when (action.type) {
            ContextActionType.STEAL -> {
                val vault = vaults.firstOrNull { it.spot.id == action.targetId } ?: return
                vault.state = VaultState.STOLEN_EMPTY
                carryingVaultId = vault.spot.id
                carryingItem = vault.spot.itemType
                isBlending = false
                audio?.playVaultSteal()
                statusFeed = "Stole ${vault.spot.label}. Head to a fitting room."
            }
            ContextActionType.DRAW_FAKE -> {
                val item = carryingItem ?: return
                playerState = ActorState.DRAWING
                pendingForgeryFor = carryingVaultId to item
                audio?.playQuickChatPing()
            }
            ContextActionType.SWAP_FAKE -> {
                val vault = vaults.firstOrNull { it.spot.id == action.targetId } ?: return
                val fake = carryingFake ?: return
                vault.state = VaultState.SWAPPED
                vault.thiefId = "player"
                vault.forgeryGrade = fake.grade
                vault.forgeryTitle = fake.title
                vault.matchScore = fake.matchScore
                vault.fakeBitmap = fake.bitmap
                vault.fakeBase64 = fake.base64Jpeg
                vault.textureDirty = true
                carryingItem = null
                carryingFake = null
                carryingVaultId = ""
                swapsByPlayer += 1
                audio?.playSwapSuccess()
                statusFeed = "Swapped (${fake.grade}). Blend in and reach an exit."
            }
            ContextActionType.INSPECT_CASE -> {
                val vault = vaults.firstOrNull { it.spot.id == action.targetId } ?: return
                vault.state = VaultState.EXPOSED
                inspectingVault = vault
                audio?.playShutterBurst()
                statusFeed = "Exposed fake: ${vault.forgeryGrade}."
            }
            ContextActionType.ARREST -> {
                if (action.targetId.startsWith("npc_")) {
                    triggerPanicStampede(playerX, playerZ, "Innocent shopper arrested!")
                } else {
                    val bot = bots.firstOrNull { it.id == action.targetId } ?: return
                    bot.state = ActorState.JAILED
                    bot.x = MallWorld.JAIL_X
                    bot.z = MallWorld.JAIL_Z
                    bot.actionCooldown = 14f
                    arrestsByPlayer += 1
                    audio?.playArrestCatch()
                    statusFeed = "Caught ${bot.name} ($arrestsByPlayer arrested)."
                }
            }
            ContextActionType.RESCUE -> {
                val bot = bots.firstOrNull { it.id == action.targetId } ?: return
                bot.state = ActorState.ROAMING
                bot.x = -12f
                bot.z = 12f
                audio?.playJailbreakEscape()
                statusFeed = "Rescued ${bot.name} from Security."
            }
            ContextActionType.EXTRACT -> {
                escapedByPlayer = true
                playerState = ActorState.ESCAPED
                finishMatch("BOOTLEGGERS", "Clean extraction with the loot!")
            }
            ContextActionType.NONE -> Unit
        }
    }

    fun submitForgery(result: ForgeryResult) {
        carryingFake = result
        fakesMadeByPlayer.add(result)
        pendingForgeryFor = null
        playerState = ActorState.ROAMING
        audio?.playSwapSuccess()
        statusFeed = "Fake ready (${result.grade}). Return to the vault."
    }

    fun toggleBlend() {
        if (playerRole == MatchRole.MALL_COP || playerState == ActorState.JAILED) return
        isBlending = !isBlending
        if (isBlending) isSprinting = false
        audio?.playBlendToggle(isBlending)
        statusFeed = if (isBlending) "Blending with crowd shoppers." else "Full speed restored."
    }

    fun jailPlayer() {
        playerState = ActorState.JAILED
        isBlending = false
        isSprinting = false
        playerX = MallWorld.JAIL_X
        playerZ = MallWorld.JAIL_Z
        playerVx = 0f
        playerVz = 0f
        screenShake = 0.85f
        audio?.playArrestCatch()
        statusFeed = "Caught! Pick the lock to escape."
    }

    fun completeJailbreak() {
        playerState = ActorState.ROAMING
        playerX = -12.2f
        playerZ = 12.2f
        speedBoostTimer = 3.5f
        jailbreaksByPlayer += 1
        audio?.playJailbreakEscape()
        statusFeed = "Jailbreak! 3.5s sprint boost active."
    }

    fun triggerQuickChat(text: String) {
        activeCallout = text
        calloutTimer = 3.5f
        audio?.playQuickChatPing()
    }

    fun dismissInspect() {
        inspectingVault = null
    }

    private fun checkEndConditions() {
        val swapped = vaults.count { it.state == VaultState.SWAPPED || it.state == VaultState.EXPOSED }
        if (swapped >= 4 && playerRole == MatchRole.BOOTLEGGER && playerState == ActorState.ESCAPED) {
            finishMatch("BOOTLEGGERS", "Heist complete — 4+ fakes swapped!")
        } else if (timeRemaining <= 0f) {
            if (swapped >= 3) {
                finishMatch("BOOTLEGGERS", "Time up — Bootleggers stole $swapped vaults.")
            } else {
                finishMatch("MALL_COPS", "Mall secured — guards protected the expo.")
            }
        } else if (playerRole == MatchRole.MALL_COP && arrestsByPlayer >= 3) {
            finishMatch("MALL_COPS", "All suspects detained — clean sweep.")
        }
    }

    private fun finishMatch(winner: String, label: String) {
        if (matchFinished) return
        matchFinished = true
        winnerLabel = label
        playerWon = (winner == "BOOTLEGGERS" && playerRole == MatchRole.BOOTLEGGER) ||
            (winner == "MALL_COPS" && playerRole == MatchRole.MALL_COP)
        if (playerWon) audio?.playVictory() else audio?.playDefeat()
    }

    private fun normalizeAngle(a: Float): Float {
        var r = a % (2f * PI.toFloat())
        if (r > PI.toFloat()) r -= 2f * PI.toFloat()
        if (r < -PI.toFloat()) r += 2f * PI.toFloat()
        return r
    }

    fun snapshotHud(): MatchHudState {
        val swapped = vaults.count { it.state == VaultState.SWAPPED || it.state == VaultState.EXPOSED }
        val blips = mutableListOf<RadarBlip>()
        for (v in vaults) {
            val k = when (v.state) {
                VaultState.REAL -> "VAULT_REAL"
                VaultState.STOLEN_EMPTY -> "VAULT_EMPTY"
                VaultState.SWAPPED -> "VAULT_FAKE"
                VaultState.EXPOSED -> "VAULT_EXPOSED"
            }
            blips.add(RadarBlip(v.spot.x, v.spot.z, k))
        }
        for (f in MallWorld.fittingRooms) blips.add(RadarBlip(f.x, f.z, "FIT"))
        for (e in MallWorld.exitGates) blips.add(RadarBlip(e.x, e.z, "EXIT"))
        blips.add(RadarBlip(MallWorld.JAIL_X, MallWorld.JAIL_Z, "JAIL"))
        for (b in bots) {
            blips.add(RadarBlip(b.x, b.z, if (b.isCop) "COP" else "BOT_THIEF"))
        }
        npcs.take(28).forEach { blips.add(RadarBlip(it.x, it.z, "NPC")) }

        val bucks = (if (playerWon) 320 else 140) + (swapsByPlayer * 90) + (jailbreaksByPlayer * 75) + (arrestsByPlayer * 110)
        val rpDelta = (if (playerWon) 45 else 10) + (swapsByPlayer * 14) + (arrestsByPlayer * 18)

        return MatchHudState(
            running = !matchFinished,
            timeRemainingSec = timeRemaining.toInt(),
            role = playerRole,
            strikes = strikes,
            swappedCount = swapped,
            totalVaults = vaults.size,
            playerState = playerState,
            isBlending = isBlending,
            isSprinting = isSprinting,
            isCrouching = isCrouching,
            isGrounded = playerGrounded,
            carryingItem = carryingItem,
            carryingFake = carryingFake != null,
            activeEvent = activeEvent,
            panicActive = panicTimer > 0f,
            sirenFlash = sirenFlash,
            contextAction = lastContext,
            statusFeed = statusFeed,
            activeCallout = activeCallout,
            calloutTimer = calloutTimer,
            playerX = playerX,
            playerZ = playerZ,
            playerYaw = playerYaw,
            noiseRadius = if (isSprinting) 9.5f else if (isBlending) 1.5f else 4.2f,
            radarBlips = blips,
            inspectingVault = inspectingVault,
            showForgeryStudioFor = pendingForgeryFor?.second,
            forgeryTargetVaultId = pendingForgeryFor?.first.orEmpty(),
            showJailbreak = playerState == ActorState.JAILED,
            matchFinished = matchFinished,
            winnerLabel = winnerLabel,
            playerWon = playerWon,
            swapsByPlayer = swapsByPlayer,
            jailbreaksByPlayer = jailbreaksByPlayer,
            arrestsByPlayer = arrestsByPlayer,
            earnedBucks = bucks,
            rpDelta = rpDelta,
            fakesMade = fakesMadeByPlayer.toList()
        )
    }
}
