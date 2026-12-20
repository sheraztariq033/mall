package com.example.game

import android.graphics.Bitmap
import com.example.data.MallItemType
import com.example.data.MatchRole
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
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

enum class PickupType(val label: String, val shortTag: String, val rgb: FloatArray) {
    ESPRESSO_BOOST("Espresso Shot", "SPEED+", floatArrayOf(1.0f, 0.71f, 0.28f)),
    SMOKE_DECOY("Smoke Decoy", "CLOAK", floatArrayOf(0.30f, 0.64f, 1.0f)),
    VIP_PASS("VIP Lanyard", "VIP", floatArrayOf(0.17f, 0.90f, 0.65f))
}

data class SimPickup(
    val id: String,
    val type: PickupType,
    val x: Float,
    val z: Float,
    var active: Boolean = true,
    var respawnTimer: Float = 0f
)

class SimParticle {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var z: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var vz: Float = 0f
    var r: Float = 1f
    var g: Float = 1f
    var b: Float = 1f
    var size: Float = 0.14f
    var life: Float = 0f
    var maxLife: Float = 1f
}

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
    var alertTimer: Float = 0f,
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
    val isPaused: Boolean = false,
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
    val stamina: Float = 100f,
    val staminaExhausted: Boolean = false,
    val suspicionLevel: Float = 0f,
    val activeBuffLabel: String = "",
    val activeBuffSec: Int = 0,
    val sirenCooldownSec: Int = 0,
    val score: Int = 0,
    val comboCount: Int = 0,
    val maxCombo: Int = 0,
    val matchGrade: String = "B",
    val objectiveHint: String = "Steal a luxury item from an amber vault",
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
    val playerSegway: String = "segway_classic",
    val playerArrestFx: String = "fx_cuffs",
    private val audio: AudioFeedback? = null
) {
    val simLock = Any()

    val vaults: List<SimVault> = MallWorld.vaultSpots.map { SimVault(spot = it) }
    val npcs: MutableList<SimNpc> = mutableListOf()
    val bots: MutableList<SimBot> = mutableListOf()
    val pickups: MutableList<SimPickup> = mutableListOf()
    val particles: Array<SimParticle> = Array(120) { SimParticle() }
    private var nextParticleIdx = 0

    // Player physical state (real velocity, momentum, jump gravity, smooth body yaw)
    var playerX = 0f
    var playerZ = if (playerRole == MatchRole.MALL_COP) 2f else 20.5f
    var playerY = 0f
    var playerVx = 0f
    var playerVz = 0f
    var playerVy = 0f
    var playerGrounded = true
    var landingSquash = 0f

    @Volatile
    var playerYaw = 0f          // camera orbit yaw (radians, 0 looks toward -Z)
    var playerBodyYaw = 0f      // articulated character facing yaw (smoothly turns into velocity)
    @Volatile
    var playerPitch = 0.14f     // 3rd-person camera pitch elevation angle
    var playerSpeedNorm = 0f    // 0..1 normalized ground speed driving limb swing
    var playerLean = 0f         // forward lean pitch when accelerating/sprinting
    var playerTurnTilt = 0f     // subtle lateral roll when turning sharply
    var walkBobPhase = 0f

    // Smooth 3rd-person spring-arm camera distance & FOV
    var currentCamDist = 4.9f
    var currentFov = 56f

    var playerState: ActorState = ActorState.ROAMING
    var isBlending = false
    @Volatile
    var isSprinting = false
    @Volatile
    var isCrouching = false
    @Volatile
    var isPaused = false

    // Stamina, Suspicion, Buffs, Cooldowns
    var stamina = 100f
    var staminaExhausted = false
    var suspicionLevel = 0f
    private var copAlertSoundCooldown = 0f
    var screenShake = 0f
    var sirenFlash = 0f
    var speedBoostTimer = 0f
    var smokeCloakTimer = 0f
    var vipPassTimer = 0f
    var sirenBoostTimer = 0f
    var sirenCooldown = 0f

    // Scoring & Combos
    var score = 0
    var comboCount = 0
    var maxCombo = 0
    var comboTimer = 0f

    // Objective Guidance Beacon (for 3D pillar + HUD hint)
    var objectiveX: Float? = null
    var objectiveZ: Float? = null
    var objectiveKind: String = "VAULT"
    var objectiveHint: String = ""

    var carryingVaultId: String = ""
    var carryingItem: MallItemType? = null
    var carryingFake: ForgeryResult? = null
    val fakesMadeByPlayer = mutableListOf<ForgeryResult>()

    @Volatile
    var moveInputX = 0f
    @Volatile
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
    private var sprintDustAccum = 0f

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
        spawnPickups()
        updateObjectiveBeacon()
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

    val playerSegwayAccentRgb: FloatArray
        get() = when (playerSegway) {
            "segway_flamingo" -> floatArrayOf(1.0f, 0.37f, 0.77f)
            "segway_gold" -> floatArrayOf(1.0f, 0.78f, 0.24f)
            else -> floatArrayOf(0.30f, 0.64f, 1.0f)
        }

    private fun spawnPickups() {
        pickups.add(SimPickup("pu_espresso_w", PickupType.ESPRESSO_BOOST, -15.5f, 0f))
        pickups.add(SimPickup("pu_smoke_n", PickupType.SMOKE_DECOY, 0f, -18.5f))
        pickups.add(SimPickup("pu_vip_e", PickupType.VIP_PASS, 15.5f, 0f))
        pickups.add(SimPickup("pu_espresso_s", PickupType.ESPRESSO_BOOST, 6.5f, 11.5f))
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

    fun spawnParticleBurst(
        x: Float,
        y: Float,
        z: Float,
        count: Int,
        r: Float,
        g: Float,
        b: Float,
        speed: Float = 3.2f,
        upward: Float = 2.6f,
        size: Float = 0.14f,
        lifeSec: Float = 0.65f,
        multicolor: Boolean = false
    ) {
        val confettiColors = arrayOf(
            floatArrayOf(0.17f, 0.90f, 0.65f),
            floatArrayOf(1.0f, 0.78f, 0.24f),
            floatArrayOf(1.0f, 0.33f, 0.41f),
            floatArrayOf(0.30f, 0.64f, 1.0f)
        )
        for (i in 0 until count) {
            val p = particles[nextParticleIdx]
            nextParticleIdx = (nextParticleIdx + 1) % particles.size
            val angle = Random.nextFloat() * (2f * PI.toFloat())
            val spd = speed * (0.4f + Random.nextFloat() * 0.8f)
            p.active = true
            p.x = x + (Random.nextFloat() - 0.5f) * 0.25f
            p.y = y + Random.nextFloat() * 0.25f
            p.z = z + (Random.nextFloat() - 0.5f) * 0.25f
            p.vx = cos(angle) * spd
            p.vy = upward * (0.5f + Random.nextFloat() * 0.7f)
            p.vz = sin(angle) * spd
            if (multicolor) {
                val c = confettiColors[i % confettiColors.size]
                p.r = c[0]; p.g = c[1]; p.b = c[2]
            } else {
                p.r = r; p.g = g; p.b = b
            }
            p.size = size * (0.75f + Random.nextFloat() * 0.5f)
            p.maxLife = lifeSec * (0.7f + Random.nextFloat() * 0.5f)
            p.life = p.maxLife
        }
    }

    private fun updateParticles(dt: Float) {
        for (p in particles) {
            if (!p.active) continue
            p.life -= dt
            if (p.life <= 0f) {
                p.active = false
                continue
            }
            p.vy -= 8.5f * dt
            p.x += p.vx * dt
            p.y = (p.y + p.vy * dt).coerceAtLeast(0.04f)
            p.z += p.vz * dt
            p.vx *= (1f - dt * 1.8f).coerceAtLeast(0.5f)
            p.vz *= (1f - dt * 1.8f).coerceAtLeast(0.5f)
        }
    }

    private fun awardScore(basePoints: Int, incrementCombo: Boolean = true) {
        if (incrementCombo) {
            comboCount += 1
            if (comboCount > maxCombo) maxCombo = comboCount
            comboTimer = 18f
            if (comboCount >= 2) {
                audio?.playComboUp(comboCount)
            }
        }
        val mult = (1f + ((comboCount - 1).coerceAtLeast(0) * 0.25f)).coerceAtMost(2.5f)
        score += (basePoints * mult).toInt()
    }

    fun computeMatchGrade(): String = when {
        playerWon && score >= 1200 -> "S+"
        playerWon && score >= 850 -> "S"
        score >= 600 -> "A"
        score >= 300 -> "B"
        else -> "C"
    }

    fun requestJump() = synchronized(simLock) {
        if (isPaused || matchFinished) return@synchronized
        if (playerState == ActorState.DRAWING || playerState == ActorState.JAILED || pendingForgeryFor != null) return@synchronized
        if (playerGrounded) {
            playerVy = if (playerRole == MatchRole.MALL_COP) 5.8f else 7.4f
            playerGrounded = false
            landingSquash = -0.14f
            spawnParticleBurst(playerX, 0.08f, playerZ, 7, 0.85f, 0.88f, 0.94f, speed = 1.8f, upward = 1.1f, size = 0.11f, lifeSec = 0.35f)
            audio?.playJump()
        }
    }

    fun triggerSirenPulse() = synchronized(simLock) {
        if (isPaused || matchFinished || playerRole != MatchRole.MALL_COP) return@synchronized
        if (sirenCooldown > 0f) {
            statusFeed = "Siren recharging (${sirenCooldown.toInt() + 1}s)..."
            return@synchronized
        }
        sirenBoostTimer = 3.5f
        sirenCooldown = 10f
        sirenFlash = 0.75f
        activeCallout = "SIREN BOOST — SUSPECTS SCATTER!"
        calloutTimer = 2.8f
        audio?.playSirenBoost()
        spawnParticleBurst(playerX, 1.4f, playerZ, 16, 0.30f, 0.64f, 1.0f, speed = 4.2f, upward = 2.2f, size = 0.15f, lifeSec = 0.55f)

        // Startle nearby thief bots so they break cover and become easier to spot!
        var startled = 0
        for (bot in bots) {
            if (!bot.isCop && bot.state == ActorState.ROAMING) {
                val dist = hypot(bot.x - playerX, bot.z - playerZ)
                if (dist < 14f) {
                    bot.lastBubble = "Whoa! Cop!"
                    bot.bubbleTimer = 2.8f
                    startled++
                }
            }
        }
        statusFeed = if (startled > 0) {
            "Siren boost! Startled $startled suspect(s) nearby."
        } else {
            "Siren boost active — speed surged!"
        }
    }

    fun step(dtRaw: Float): Boolean = synchronized(simLock) {
        if (matchFinished) return false
        if (isPaused) return false
        val dt = dtRaw.coerceIn(0.001f, 0.05f)

        timeRemaining = (timeRemaining - dt).coerceAtLeast(0f)
        if (screenShake > 0f) screenShake = (screenShake - dt * 2.5f).coerceAtLeast(0f)
        if (sirenFlash > 0f) sirenFlash = (sirenFlash - dt * 0.6f).coerceAtLeast(0f)
        if (speedBoostTimer > 0f) speedBoostTimer = (speedBoostTimer - dt).coerceAtLeast(0f)
        if (smokeCloakTimer > 0f) smokeCloakTimer = (smokeCloakTimer - dt).coerceAtLeast(0f)
        if (vipPassTimer > 0f) vipPassTimer = (vipPassTimer - dt).coerceAtLeast(0f)
        if (sirenBoostTimer > 0f) sirenBoostTimer = (sirenBoostTimer - dt).coerceAtLeast(0f)
        if (sirenCooldown > 0f) sirenCooldown = (sirenCooldown - dt).coerceAtLeast(0f)
        if (copAlertSoundCooldown > 0f) copAlertSoundCooldown = (copAlertSoundCooldown - dt).coerceAtLeast(0f)
        if (calloutTimer > 0f) calloutTimer = (calloutTimer - dt).coerceAtLeast(0f)
        if (comboTimer > 0f) {
            comboTimer = (comboTimer - dt).coerceAtLeast(0f)
            if (comboTimer <= 0f) comboCount = 0
        }
        landingSquash += (0f - landingSquash) * (1f - exp(-12f * dt))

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

        // --- Stamina Management ---
        val moving = hypot(moveInputX, moveInputY) > 0.1f
        val canMove = playerState != ActorState.DRAWING && playerState != ActorState.JAILED && pendingForgeryFor == null
        val activelySprinting = canMove && isSprinting && moving && !isBlending && !staminaExhausted
        if (activelySprinting && speedBoostTimer <= 0f && sirenBoostTimer <= 0f) {
            stamina = (stamina - 26f * dt).coerceAtLeast(0f)
            if (stamina <= 0.5f) {
                staminaExhausted = true
                isSprinting = false
                statusFeed = "Out of breath! Recovering stamina..."
            }
        } else {
            val regenRate = if (isBlending || !moving) 28f else 19f
            stamina = (stamina + regenRate * dt).coerceAtMost(100f)
            if (staminaExhausted && stamina >= 24f) {
                staminaExhausted = false
            }
        }

        // --- Player Physics (momentum, friction, jump gravity, smooth body yaw) ---
        if (canMove) {
            val effectiveSprint = isSprinting && !staminaExhausted
            val maxSpeed = when {
                playerRole == MatchRole.MALL_COP -> if (effectiveSprint) 8.6f else 6.0f
                isBlending -> 2.3f
                isCrouching -> 3.0f
                effectiveSprint -> 7.8f
                else -> 4.9f
            } * when {
                speedBoostTimer > 0f || sirenBoostTimer > 0f -> 1.32f
                else -> 1f
            }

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
            val blend = 1f - exp(-accelRate * dt)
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
                        spawnParticleBurst(playerX, 0.06f, playerZ, 8, 0.85f, 0.88f, 0.94f, speed = 2.0f, upward = 0.9f, size = 0.12f, lifeSec = 0.35f)
                        audio?.playLand()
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
                val turnStep = (1f - exp(-11.5f * dt)) * diff
                playerBodyYaw = normalizeAngle(playerBodyYaw + turnStep)
                playerTurnTilt += ((diff * 0.22f).coerceIn(-0.18f, 0.18f) - playerTurnTilt) * (1f - exp(-10f * dt))
                walkBobPhase += dt * (2.6f + speed * 1.45f)

                if (playerGrounded && (effectiveSprint || speedBoostTimer > 0f || sirenBoostTimer > 0f) && speed > 5.8f) {
                    sprintDustAccum += dt
                    if (sprintDustAccum >= 0.14f) {
                        sprintDustAccum = 0f
                        spawnParticleBurst(playerX, 0.06f, playerZ, 2, 0.84f, 0.87f, 0.92f, speed = 1.1f, upward = 0.7f, size = 0.09f, lifeSec = 0.3f)
                    }
                }
            } else {
                playerTurnTilt *= (1f - exp(-10f * dt))
                walkBobPhase += dt * 1.6f
            }
            val targetLean = if (playerRole == MatchRole.MALL_COP) {
                (speed / 9f) * 0.16f
            } else {
                (speed / 8f) * 0.18f
            }
            playerLean += (targetLean - playerLean) * (1f - exp(-9f * dt))

            // Smooth dynamic FOV kick on sprint/boost
            val targetFov = when {
                speedBoostTimer > 0f || sirenBoostTimer > 0f -> 64f
                effectiveSprint && speed > 5.5f -> 61f
                else -> 56f
            }
            currentFov += (targetFov - currentFov) * (1f - exp(-7f * dt))
        } else {
            playerVx = 0f
            playerVz = 0f
            playerSpeedNorm = 0f
            playerLean = 0f
            currentFov += (56f - currentFov) * (1f - exp(-7f * dt))
        }

        updatePickups(dt)
        updateNpcs(dt)
        updateBots(dt)
        updateParticles(dt)
        resolveCharacterSeparations(dt)
        updateContextAction()
        updateObjectiveBeacon()
        checkEndConditions()

        hudTickAccum += dt
        if (hudTickAccum >= 0.08f) {
            hudTickAccum = 0f
            return true
        }
        return false
    }

    private fun updatePickups(dt: Float) {
        for (pu in pickups) {
            if (!pu.active) {
                pu.respawnTimer -= dt
                if (pu.respawnTimer <= 0f) {
                    pu.active = true
                }
                continue
            }
            if (playerState == ActorState.ROAMING && hypot(playerX - pu.x, playerZ - pu.z) < 1.55f) {
                pu.active = false
                pu.respawnTimer = 24f
                audio?.playPowerUp()
                spawnParticleBurst(pu.x, 0.9f, pu.z, 14, pu.type.rgb[0], pu.type.rgb[1], pu.type.rgb[2], speed = 3.2f, upward = 2.4f, size = 0.14f, lifeSec = 0.6f)
                awardScore(60, incrementCombo = false)
                when (pu.type) {
                    PickupType.ESPRESSO_BOOST -> {
                        stamina = 100f
                        staminaExhausted = false
                        speedBoostTimer = 5.5f
                        statusFeed = "Espresso Shot! Stamina full + 5.5s speed surge."
                    }
                    PickupType.SMOKE_DECOY -> {
                        smokeCloakTimer = 6.0f
                        suspicionLevel = 0f
                        spawnParticleBurst(playerX, 0.8f, playerZ, 20, 0.75f, 0.86f, 0.98f, speed = 3.6f, upward = 1.6f, size = 0.24f, lifeSec = 0.9f)
                        statusFeed = "Smoke Decoy! Cloaked from Security for 6s."
                    }
                    PickupType.VIP_PASS -> {
                        vipPassTimer = 8.0f
                        suspicionLevel = 0f
                        statusFeed = "VIP Lanyard! Cops ignore your loot for 8s."
                    }
                }
            }
        }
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

    fun triggerPanicStampede(originX: Float, originZ: Float, reason: String) = synchronized(simLock) {
        strikes = (strikes + 1).coerceAtMost(3)
        panicTimer = 9.5f
        sirenFlash = 1.0f
        screenShake = 1.0f
        statusFeed = "STRIKE $strikes/3 — $reason"
        audio?.playWrongArrestSiren()
        spawnParticleBurst(originX, 1.4f, originZ, 22, 1.0f, 0.33f, 0.41f, speed = 4.6f, upward = 2.8f, size = 0.16f, lifeSec = 0.75f)

        for (npc in npcs) {
            val dist = hypot(npc.x - originX, npc.z - originZ)
            if (dist < 22f) {
                npc.behavior = if (Random.nextBoolean()) NpcBehavior.PANIC_RECORDING else NpcBehavior.STAMPEDE
                npc.panicTimer = 8f + Random.nextFloat() * 4f
                val awayX = (npc.x - originX) / (dist.coerceAtLeast(0.5f))
                val awayZ = (npc.z - originZ) / (dist.coerceAtLeast(0.5f))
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

            val blend = 1f - exp(-4.5f * dt)
            npc.vx += (desVx - npc.vx) * blend
            npc.vz += (desVz - npc.vz) * blend

            val (rx, rz) = MallWorld.resolveCollision(npc.x + npc.vx * dt, npc.z + npc.vz * dt, 0.40f)
            npc.x = rx
            npc.z = rz
            val curSpd = hypot(npc.vx, npc.vz)
            npc.speedNorm = (curSpd / 4.2f).coerceIn(0f, 1.2f)
            if (curSpd > 0.22f) {
                val targetYaw = atan2(-npc.vx, -npc.vz)
                npc.yaw = normalizeAngle(npc.yaw + normalizeAngle(targetYaw - npc.yaw) * (1f - exp(-7f * dt)))
                npc.walkPhase += dt * (2.2f + curSpd * 1.65f)
            } else {
                npc.walkPhase += dt * 1.2f
            }
        }
    }

    private fun updateBots(dt: Float) {
        var anyCopSpottedPlayer = false

        for (bot in bots) {
            if (bot.bubbleTimer > 0f) bot.bubbleTimer -= dt
            if (bot.actionCooldown > 0f) bot.actionCooldown -= dt
            if (bot.alertTimer > 0f) bot.alertTimer -= dt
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
                val playerSuspicious = playerRole == MatchRole.BOOTLEGGER &&
                    playerState == ActorState.ROAMING &&
                    !isBlending &&
                    smokeCloakTimer <= 0f &&
                    vipPassTimer <= 0f &&
                    (carryingItem != null || isSprinting)

                val pDist = hypot(playerX - bot.x, playerZ - bot.z)
                val detectRange = if (isSprinting) 11.5f else 8.5f
                if (playerSuspicious && pDist < detectRange && bot.actionCooldown <= 0f) {
                    anyCopSpottedPlayer = true
                    bot.alertTimer = 2.6f
                    bot.targetX = playerX
                    bot.targetZ = playerZ
                    val heatRate = (1.25f - (pDist / detectRange)).coerceIn(0.35f, 1.25f)
                    suspicionLevel = (suspicionLevel + dt * heatRate * 0.72f).coerceAtMost(1f)
                    if (suspicionLevel > 0.35f && copAlertSoundCooldown <= 0f) {
                        copAlertSoundCooldown = 3.2f
                        audio?.playCopAlert()
                        bot.lastBubble = "Hey! Drop the bag!"
                        bot.bubbleTimer = 2.4f
                    }
                }

                val isChasing = bot.alertTimer > 0f && playerSuspicious
                val spd = if (isChasing) 5.5f else 4.5f
                val dx = bot.targetX - bot.x
                val dz = bot.targetZ - bot.z
                val d = hypot(dx, dz)
                val desVx: Float
                val desVz: Float
                if (d < 1.3f && !isChasing) {
                    val vSpot = MallWorld.vaultSpots.random()
                    bot.targetX = vSpot.x + (Random.nextFloat() - 0.5f) * 3f
                    bot.targetZ = vSpot.z + (Random.nextFloat() - 0.5f) * 3f
                    desVx = 0f
                    desVz = 0f
                } else if (d > 0.1f) {
                    desVx = (dx / d) * spd
                    desVz = (dz / d) * spd
                } else {
                    desVx = 0f
                    desVz = 0f
                }
                val blend = 1f - exp(-6.5f * dt)
                bot.vx += (desVx - bot.vx) * blend
                bot.vz += (desVz - bot.vz) * blend
                val (rx, rz) = MallWorld.resolveCollision(bot.x + bot.vx * dt, bot.z + bot.vz * dt, 0.52f)
                bot.x = rx; bot.z = rz
                val curSpd = hypot(bot.vx, bot.vz)
                bot.speedNorm = (curSpd / 5f).coerceIn(0f, 1.1f)
                if (curSpd > 0.2f) {
                    val targetYaw = atan2(-bot.vx, -bot.vz)
                    bot.yaw = normalizeAngle(bot.yaw + normalizeAngle(targetYaw - bot.yaw) * (1f - exp(-8f * dt)))
                    bot.walkPhase += dt * 4f
                }

                if (playerSuspicious && bot.actionCooldown <= 0f) {
                    if (pDist < 2.5f && playerY < 1.0f) {
                        jailPlayer()
                        bot.actionCooldown = 12f
                        bot.alertTimer = 0f
                        bot.lastBubble = "Freeze! Caught ya!"
                        bot.bubbleTimer = 3f
                    }
                }
                if (strikes < 2 && bot.actionCooldown <= 0f && !isChasing && Random.nextFloat() < dt * 0.012f) {
                    bot.actionCooldown = 20f
                    bot.lastBubble = "Hey, stop right there!"
                    bot.bubbleTimer = 3f
                    triggerPanicStampede(bot.x, bot.z, "${bot.name} tackled an innocent shopper!")
                }
            } else {
                // AI Thief Bot: Flee if player is a nearby Mall Cop!
                val copNearby = playerRole == MatchRole.MALL_COP &&
                    hypot(bot.x - playerX, bot.z - playerZ) < 7.8f
                val spd = if (copNearby) 5.1f else 3.7f
                var desVx = 0f
                var desVz = 0f

                if (copNearby) {
                    val awayX = bot.x - playerX
                    val awayZ = bot.z - playerZ
                    val ad = hypot(awayX, awayZ).coerceAtLeast(0.1f)
                    desVx = (awayX / ad) * spd
                    desVz = (awayZ / ad) * spd
                } else {
                    val dx = bot.targetX - bot.x
                    val dz = bot.targetZ - bot.z
                    val d = hypot(dx, dz)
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
                }
                val blend = 1f - exp(-6.5f * dt)
                bot.vx += (desVx - bot.vx) * blend
                bot.vz += (desVz - bot.vz) * blend
                val (rx, rz) = MallWorld.resolveCollision(bot.x + bot.vx * dt, bot.z + bot.vz * dt, 0.48f)
                bot.x = rx; bot.z = rz
                val curSpd = hypot(bot.vx, bot.vz)
                bot.speedNorm = (curSpd / 4.2f).coerceIn(0f, 1.15f)
                if (curSpd > 0.22f) {
                    val targetYaw = atan2(-bot.vx, -bot.vz)
                    bot.yaw = normalizeAngle(bot.yaw + normalizeAngle(targetYaw - bot.yaw) * (1f - exp(-8f * dt)))
                    bot.walkPhase += dt * (2.5f + curSpd * 1.6f)
                }
            }
        }

        if (!anyCopSpottedPlayer) {
            val coolRate = if (isBlending || smokeCloakTimer > 0f) 0.9f else 0.38f
            suspicionLevel = (suspicionLevel - dt * coolRate).coerceAtLeast(0f)
        }
    }

    private fun updateObjectiveBeacon() {
        if (playerRole == MatchRole.BOOTLEGGER) {
            val swapped = vaults.count { it.state == VaultState.SWAPPED || it.state == VaultState.EXPOSED }
            when {
                carryingItem != null && carryingFake == null -> {
                    val nearestFit = MallWorld.fittingRooms.minByOrNull { hypot(it.x - playerX, it.z - playerZ) }
                    objectiveX = nearestFit?.x
                    objectiveZ = nearestFit?.z
                    objectiveKind = "FIT"
                    objectiveHint = "Duck into ${nearestFit?.label ?: "a Fitting Room"} to sketch a fake"
                }
                carryingFake != null -> {
                    val target = vaults.firstOrNull { it.spot.id == carryingVaultId }
                        ?: vaults.firstOrNull { it.state == VaultState.REAL }
                    objectiveX = target?.spot?.x
                    objectiveZ = target?.spot?.z
                    objectiveKind = "SWAP"
                    objectiveHint = "Return to ${target?.spot?.label ?: "a Vault"} to swap your fake"
                }
                activeEvent == MallEvent.LOCKDOWN || swapped >= 3 || swapsByPlayer >= 1 -> {
                    val nearestExit = MallWorld.exitGates.minByOrNull { hypot(it.x - playerX, it.z - playerZ) }
                    objectiveX = nearestExit?.x
                    objectiveZ = nearestExit?.z
                    objectiveKind = "EXIT"
                    objectiveHint = "Extract at ${nearestExit?.label ?: "an Exit Gate"} or swap more vaults!"
                }
                else -> {
                    val nearestVault = vaults.filter { it.state == VaultState.REAL }
                        .minByOrNull { hypot(it.spot.x - playerX, it.spot.z - playerZ) }
                    objectiveX = nearestVault?.spot?.x
                    objectiveZ = nearestVault?.spot?.z
                    objectiveKind = "VAULT"
                    objectiveHint = "Steal from ${nearestVault?.spot?.label ?: "a Luxury Vault"}"
                }
            }
        } else {
            val swappedVault = vaults.filter { it.state == VaultState.SWAPPED }
                .minByOrNull { hypot(it.spot.x - playerX, it.spot.z - playerZ) }
            if (swappedVault != null) {
                objectiveX = swappedVault.spot.x
                objectiveZ = swappedVault.spot.z
                objectiveKind = "INSPECT"
                objectiveHint = "Inspect tampered case at ${swappedVault.spot.label}"
            } else {
                val activeThief = bots.filter { !it.isCop && it.state == ActorState.ROAMING }
                    .minByOrNull { hypot(it.x - playerX, it.z - playerZ) }
                objectiveX = activeThief?.x
                objectiveZ = activeThief?.z
                objectiveKind = "COP"
                objectiveHint = "Patrol vaults & catch suspicious thieves (${3 - arrestsByPlayer} left)"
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
            if (activeEvent == MallEvent.LOCKDOWN || swapped >= 3 || swapsByPlayer >= 1) {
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

    fun triggerAction() = synchronized(simLock) {
        if (isPaused || matchFinished) return@synchronized
        val action = lastContext
        when (action.type) {
            ContextActionType.STEAL -> {
                val vault = vaults.firstOrNull { it.spot.id == action.targetId } ?: return@synchronized
                vault.state = VaultState.STOLEN_EMPTY
                carryingVaultId = vault.spot.id
                carryingItem = vault.spot.itemType
                isBlending = false
                awardScore(120, incrementCombo = false)
                spawnParticleBurst(vault.spot.x, 1.8f, vault.spot.z, 16, 1.0f, 0.78f, 0.24f, speed = 3.0f, upward = 2.6f, size = 0.14f, lifeSec = 0.65f)
                audio?.playVaultSteal()
                statusFeed = "Stole ${vault.spot.label}. Head to a fitting room."
            }
            ContextActionType.DRAW_FAKE -> {
                val item = carryingItem ?: return@synchronized
                playerState = ActorState.DRAWING
                pendingForgeryFor = carryingVaultId to item
                audio?.playQuickChatPing()
            }
            ContextActionType.SWAP_FAKE -> {
                val vault = vaults.firstOrNull { it.spot.id == action.targetId } ?: return@synchronized
                val fake = carryingFake ?: return@synchronized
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
                val gradeBonus = if (fake.matchScore >= 80) 150 else if (fake.matchScore >= 55) 75 else 25
                awardScore(260 + gradeBonus, incrementCombo = true)
                spawnParticleBurst(vault.spot.x, 1.9f, vault.spot.z, 22, 0.17f, 0.90f, 0.65f, speed = 3.6f, upward = 3.0f, size = 0.15f, lifeSec = 0.75f, multicolor = true)
                audio?.playSwapSuccess()
                statusFeed = "Swapped (${fake.grade})! +${260 + gradeBonus} pts — Blend or extract!"
            }
            ContextActionType.INSPECT_CASE -> {
                val vault = vaults.firstOrNull { it.spot.id == action.targetId } ?: return@synchronized
                vault.state = VaultState.EXPOSED
                inspectingVault = vault
                awardScore(150, incrementCombo = true)
                spawnParticleBurst(vault.spot.x, 1.9f, vault.spot.z, 14, 1.0f, 0.33f, 0.41f, speed = 2.8f, upward = 2.2f, size = 0.13f, lifeSec = 0.55f)
                audio?.playShutterBurst()
                statusFeed = "Exposed fake: ${vault.forgeryGrade}!"
            }
            ContextActionType.ARREST -> {
                if (action.targetId.startsWith("npc_")) {
                    triggerPanicStampede(playerX, playerZ, "Innocent shopper arrested!")
                } else {
                    val bot = bots.firstOrNull { it.id == action.targetId } ?: return@synchronized
                    val catchX = bot.x
                    val catchZ = bot.z
                    bot.state = ActorState.JAILED
                    bot.x = MallWorld.JAIL_X
                    bot.z = MallWorld.JAIL_Z
                    bot.actionCooldown = 14f
                    arrestsByPlayer += 1
                    awardScore(320, incrementCombo = true)
                    when (playerArrestFx) {
                        "fx_confetti" -> spawnParticleBurst(catchX, 1.4f, catchZ, 30, 1f, 1f, 1f, speed = 4.6f, upward = 3.8f, size = 0.16f, lifeSec = 0.95f, multicolor = true)
                        "fx_selfie" -> {
                            spawnParticleBurst(catchX, 1.5f, catchZ, 24, 0.98f, 0.99f, 1.0f, speed = 4.2f, upward = 2.8f, size = 0.18f, lifeSec = 0.55f)
                            audio?.playShutterBurst()
                        }
                        else -> spawnParticleBurst(catchX, 1.3f, catchZ, 16, 0.30f, 0.64f, 1.0f, speed = 3.2f, upward = 2.4f, size = 0.14f, lifeSec = 0.6f)
                    }
                    audio?.playArrestCatch()
                    statusFeed = "Caught ${bot.name} ($arrestsByPlayer/3 arrested)!"
                }
            }
            ContextActionType.RESCUE -> {
                val bot = bots.firstOrNull { it.id == action.targetId } ?: return@synchronized
                bot.state = ActorState.ROAMING
                bot.x = -12f
                bot.z = 12f
                awardScore(180, incrementCombo = true)
                spawnParticleBurst(-12f, 1.2f, 12f, 18, 0.17f, 0.90f, 0.65f, speed = 3.2f, upward = 2.5f, size = 0.14f, lifeSec = 0.65f)
                audio?.playJailbreakEscape()
                statusFeed = "Rescued ${bot.name} from Security!"
            }
            ContextActionType.EXTRACT -> {
                escapedByPlayer = true
                playerState = ActorState.ESCAPED
                awardScore(350 + (timeRemaining.toInt() * 2), incrementCombo = false)
                finishMatch("BOOTLEGGERS", "Clean extraction with the loot!")
            }
            ContextActionType.NONE -> Unit
        }
        updateContextAction()
        updateObjectiveBeacon()
        checkEndConditions()
    }

    fun submitForgery(result: ForgeryResult) = synchronized(simLock) {
        carryingFake = result
        fakesMadeByPlayer.add(result)
        pendingForgeryFor = null
        playerState = ActorState.ROAMING
        awardScore(80 + result.matchScore, incrementCombo = false)
        audio?.playSwapSuccess()
        statusFeed = "Fake ready (${result.grade}). Return to the vault!"
        updateObjectiveBeacon()
    }

    fun toggleBlend() = synchronized(simLock) {
        if (isPaused || matchFinished || playerRole == MatchRole.MALL_COP || playerState == ActorState.JAILED) return@synchronized
        isBlending = !isBlending
        if (isBlending) isSprinting = false
        audio?.playBlendToggle(isBlending)
        statusFeed = if (isBlending) "Blending with crowd shoppers." else "Full speed restored."
    }

    fun jailPlayer() = synchronized(simLock) {
        playerState = ActorState.JAILED
        isBlending = false
        isSprinting = false
        suspicionLevel = 0f
        comboCount = 0
        comboTimer = 0f
        playerX = MallWorld.JAIL_X
        playerZ = MallWorld.JAIL_Z
        playerVx = 0f
        playerVz = 0f
        screenShake = 0.85f
        audio?.playArrestCatch()
        statusFeed = "Caught! Pick the lock to escape."
    }

    fun completeJailbreak() = synchronized(simLock) {
        playerState = ActorState.ROAMING
        playerX = -12.2f
        playerZ = 12.2f
        speedBoostTimer = 3.5f
        stamina = 100f
        staminaExhausted = false
        jailbreaksByPlayer += 1
        awardScore(200, incrementCombo = true)
        spawnParticleBurst(playerX, 1.1f, playerZ, 20, 0.17f, 0.90f, 0.65f, speed = 3.5f, upward = 2.6f, size = 0.14f, lifeSec = 0.7f)
        audio?.playJailbreakEscape()
        statusFeed = "Jailbreak! 3.5s sprint boost active."
    }

    fun triggerQuickChat(text: String) = synchronized(simLock) {
        activeCallout = text
        calloutTimer = 3.5f
        audio?.playQuickChatPing()
    }

    fun dismissInspect() = synchronized(simLock) {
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
        if (playerWon) {
            score += 250
            audio?.playVictory()
        } else {
            audio?.playDefeat()
        }
    }

    private fun normalizeAngle(a: Float): Float {
        var r = a % (2f * PI.toFloat())
        if (r > PI.toFloat()) r -= 2f * PI.toFloat()
        if (r < -PI.toFloat()) r += 2f * PI.toFloat()
        return r
    }

    fun snapshotHud(): MatchHudState = synchronized(simLock) {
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
        for (pu in pickups) {
            if (pu.active) blips.add(RadarBlip(pu.x, pu.z, "PICKUP"))
        }
        blips.add(RadarBlip(MallWorld.JAIL_X, MallWorld.JAIL_Z, "JAIL"))
        for (b in bots) {
            blips.add(RadarBlip(b.x, b.z, if (b.isCop) "COP" else "BOT_THIEF"))
        }
        npcs.take(28).forEach { blips.add(RadarBlip(it.x, it.z, "NPC")) }

        val activeBuffLabel: String
        val activeBuffSec: Int
        when {
            smokeCloakTimer > 0f -> {
                activeBuffLabel = "CLOAK"
                activeBuffSec = smokeCloakTimer.toInt() + 1
            }
            vipPassTimer > 0f -> {
                activeBuffLabel = "VIP PASS"
                activeBuffSec = vipPassTimer.toInt() + 1
            }
            sirenBoostTimer > 0f -> {
                activeBuffLabel = "SIREN+"
                activeBuffSec = sirenBoostTimer.toInt() + 1
            }
            speedBoostTimer > 0f -> {
                activeBuffLabel = "SPEED+"
                activeBuffSec = speedBoostTimer.toInt() + 1
            }
            else -> {
                activeBuffLabel = ""
                activeBuffSec = 0
            }
        }

        val bucks = (if (playerWon) 320 else 140) +
            (swapsByPlayer * 90) +
            (jailbreaksByPlayer * 75) +
            (arrestsByPlayer * 110) +
            (score / 25)
        val rpDelta = (if (playerWon) 45 else 10) + (swapsByPlayer * 14) + (arrestsByPlayer * 18) + (maxCombo * 4)

        MatchHudState(
            running = !matchFinished && !isPaused,
            isPaused = isPaused,
            timeRemainingSec = timeRemaining.toInt(),
            role = playerRole,
            strikes = strikes,
            swappedCount = swapped,
            totalVaults = vaults.size,
            playerState = playerState,
            isBlending = isBlending,
            isSprinting = isSprinting && !staminaExhausted,
            isCrouching = isCrouching,
            isGrounded = playerGrounded,
            stamina = stamina,
            staminaExhausted = staminaExhausted,
            suspicionLevel = suspicionLevel,
            activeBuffLabel = activeBuffLabel,
            activeBuffSec = activeBuffSec,
            sirenCooldownSec = if (sirenCooldown > 0f) sirenCooldown.toInt() + 1 else 0,
            score = score,
            comboCount = comboCount,
            maxCombo = maxCombo,
            matchGrade = computeMatchGrade(),
            objectiveHint = objectiveHint,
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
            noiseRadius = if (isSprinting && !staminaExhausted) 9.5f else if (isBlending || smokeCloakTimer > 0f) 1.5f else 4.2f,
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
