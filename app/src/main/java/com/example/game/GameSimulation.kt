package com.example.game

import com.example.data.ItemRarity
import com.example.data.MallItemType
import com.example.data.MatchRole
import com.example.data.PlayerEmote
import com.example.data.RoomPlayer
import com.example.data.VaultCaseDoc
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class GameSimulation(
    val playerRole: MatchRole,
    val playerHat: String = "hat_none",
    val playerOutfit: String = "outfit_street",
    val maxTeamSize: Int = 6,
    val guardTargetCount: Int = 2,
    val botBackfill: Boolean = true,
    private val audio: AudioFeedback? = null,
    private val onVaultChanged: ((SimVault) -> Unit)? = null,
    private val onAlarmTriggered: ((Boolean, Float, Float) -> Unit)? = null
) {
    val vaults: List<SimVault> = MallWorld.vaultSpots.map { SimVault(spot = it) }
    val stashes: List<SimStash> = MallWorld.stashSpots.map { SimStash(spot = it) }
    val npcs: MutableList<SimNpc> = mutableListOf()
    val bots: MutableList<SimBot> = mutableListOf()
    val remoteHumans: MutableMap<String, RemoteHuman> = mutableMapOf()
    val decoys: MutableList<DecoyGadget> = mutableListOf()
    val flares: MutableList<FlashFlareFx> = mutableListOf()
    val pings: MutableList<TeamPingBeacon> = mutableListOf()

    @Volatile var worldMarkers: List<WorldMarker> = emptyList()

    data class TossArc(
        val startX: Float,
        val startY: Float,
        val startZ: Float,
        val endX: Float,
        val endZ: Float,
        var elapsed: Float = 0f,
        val duration: Float = 0.85f
    )
    private val botTossArcs: MutableMap<String, TossArc> = mutableMapOf()
    private var playerTossArc: TossArc? = null
    var carriedByBotId: String = ""
    var playerCarryingBotId: String = ""
    var isConcealingPackage: Boolean = false
    var playerThrowAnimTimer: Float = 0f

    // Player physical state
    var playerX = 0f
    var playerZ = if (playerRole == MatchRole.MALL_COP) 7f else 28f
    var playerY = 0f
    var playerVx = 0f
    var playerVz = 0f
    var playerVy = 0f
    var playerGrounded = true
    var landingSquash = 0f

    var playerYaw = 0f
    var playerBodyYaw = 0f
    var playerPitch = 0.16f
    var playerSpeedNorm = 0f
    var playerLean = 0f
    var playerTurnTilt = 0f
    var walkBobPhase = 0f
    var currentCamDist = 5.1f

    var playerState: ActorState = ActorState.ROAMING
    var isBlending = false
    var isSprinting = false
    var isCrouching = false
    var isDisguised = false
    var copiedSkinRgb: FloatArray? = null
    var copiedHairRgb: FloatArray? = null
    var copiedShirtRgb: FloatArray? = null
    var copiedPantsRgb: FloatArray? = null
    var copiedShoeRgb: FloatArray? = null

    var activeEmote: PlayerEmote = PlayerEmote.NONE
    var emoteTimer = 0f

    var screenShake = 0f
    var sirenFlash = 0f
    var flashBlindAlpha = 0f
    var speedBoostTimer = 0f
    var decoyCooldown = 0f
    var flareCooldown = 0f

    var alarmActiveTimer = 0f
    var alarmX = 0f
    var alarmZ = 0f
    var unlockState: AlarmUnlockState? = null

    var carryingVaultId: String = ""
    var carryingItem: MallItemType? = null
    var carryingItemId: String = ""
    var carryingItemLabel: String = ""
    var carryingFake: ForgeryResult? = null
    val fakesMadeByPlayer = mutableListOf<ForgeryResult>()

    var moveInputX = 0f
    var moveInputY = 0f

    var timeRemaining = 270f
    var strikes = 0
    var activeEvent = MallEvent.NONE
    var eventTimer = 0f
    var nextEventAt = 210f
    var panicTimer = 0f

    var swapsByPlayer = 0
    var jailbreaksByPlayer = 0
    var arrestsByPlayer = 0
    var totalLootValue = 0
    var escapedByPlayer = false

    var statusFeed = if (playerRole == MatchRole.MALL_COP) {
        "Patrol both wings & Courtyard. Watch line-of-sight suspicion."
    } else {
        "Copy a disguise, crack rare cases, or distract Guards with decoys."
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
    private var maxPlayerSuspicion = 0f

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
        spawnCrowdNpcs(84)
        if (botBackfill) spawnMatchBots()
    }

    val playerOutfitRgb: FloatArray
        get() = copiedShirtRgb ?: when (playerOutfit) {
            "outfit_gold" -> floatArrayOf(0.95f, 0.76f, 0.24f)
            "outfit_ninja" -> floatArrayOf(0.18f, 0.17f, 0.25f)
            else -> if (playerRole == MatchRole.MALL_COP) {
                floatArrayOf(0.13f, 0.32f, 0.62f)
            } else {
                floatArrayOf(0.16f, 0.72f, 0.56f)
            }
        }

    val playerOutfitHex: String
        get() {
            val c = playerOutfitRgb
            val r = (c[0].coerceIn(0f, 1f) * 255).toInt()
            val g = (c[1].coerceIn(0f, 1f) * 255).toInt()
            val b = (c[2].coerceIn(0f, 1f) * 255).toInt()
            return "#%02X%02X%02X".format(r, g, b)
        }

    private fun spawnCrowdNpcs(count: Int) {
        val hoodies = listOf(
            floatArrayOf(0.84f, 0.32f, 0.38f),
            floatArrayOf(0.20f, 0.56f, 0.80f),
            floatArrayOf(0.90f, 0.68f, 0.24f),
            floatArrayOf(0.55f, 0.40f, 0.82f),
            floatArrayOf(0.20f, 0.70f, 0.50f),
            floatArrayOf(0.88f, 0.88f, 0.90f),
            floatArrayOf(0.26f, 0.30f, 0.38f),
            floatArrayOf(0.88f, 0.46f, 0.22f),
            floatArrayOf(0.68f, 0.32f, 0.48f),
            floatArrayOf(0.36f, 0.56f, 0.44f),
            floatArrayOf(0.92f, 0.54f, 0.66f)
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
            val node = MallWorld.navNodes[i % MallWorld.navNodes.size]
            val sx = node.x + (Random.nextFloat() - 0.5f) * 3.5f
            val sz = node.z + (Random.nextFloat() - 0.5f) * 3.5f
            val (rx, rz) = MallWorld.resolveCollision(sx, sz, 0.42f)
            val goalNode = MallWorld.navNodes[(i * 5 + 3) % MallWorld.navNodes.size]
            npcs.add(
                SimNpc(
                    id = i,
                    x = rx,
                    z = rz,
                    yaw = Random.nextFloat() * 6.28f,
                    goalX = goalNode.x,
                    goalZ = goalNode.z,
                    speed = 1.65f + Random.nextFloat() * 1.15f,
                    walkPhase = Random.nextFloat() * 6.28f,
                    heightScale = 0.92f + (i % 7) * 0.025f,
                    skinRgb = skinTones[i % skinTones.size],
                    hairRgb = hairColors[(i * 3) % hairColors.size],
                    hoodieRgb = hoodies[i % hoodies.size],
                    pantsRgb = pants[i % pants.size],
                    shoeRgb = shoes[(i * 2) % shoes.size],
                    hasBag = i % 2 == 0,
                    bagRgb = bags[i % bags.size],
                    behavior = when {
                        i % 8 == 0 -> NpcBehavior.SELFIE
                        i % 7 == 0 -> NpcBehavior.FOUNTAIN_LOOP
                        else -> NpcBehavior.STROLLING
                    },
                    lastProgressX = rx,
                    lastProgressZ = rz
                )
            )
        }
    }

    private fun spawnMatchBots() {
        val totalGuards = guardTargetCount.coerceIn(1, (maxTeamSize - 1).coerceAtLeast(1))
        val totalThieves = (maxTeamSize - totalGuards).coerceIn(1, 7)
        val copCount = (totalGuards - if (playerRole == MatchRole.MALL_COP) 1 else 0).coerceAtLeast(0)
        val thiefCount = (totalThieves - if (playerRole == MatchRole.BOOTLEGGER) 1 else 0).coerceAtLeast(0)

        val thiefNames = listOf("VoltGhost", "ScribbleKid", "SwooshFan", "LaceBandit", "BoxSwapper", "HypeMime", "ArtRogue")
        val copNames = listOf("SargeSegway", "OfficerFlash", "SgtPetal", "GuardPulse")
        val hats = listOf("hat_none", "hat_cone", "hat_bucket", "hat_siren")

        for (i in 0 until thiefCount) {
            val node = MallWorld.navNodes[(i * 4 + 8) % MallWorld.navNodes.size]
            val target = MallWorld.vaultSpots[(i * 2) % MallWorld.vaultSpots.size]
            bots.add(
                SimBot(
                    id = "bot_thief_$i",
                    name = thiefNames[i % thiefNames.size],
                    isCop = false,
                    x = node.x,
                    z = node.z,
                    yaw = Random.nextFloat() * 6.28f,
                    goalX = target.x,
                    goalZ = target.z,
                    lastCheckX = node.x,
                    lastCheckZ = node.z,
                    skinRgb = skinTones[(i + 1) % skinTones.size],
                    hairRgb = hairColors[(i + 2) % hairColors.size],
                    outfitRgb = floatArrayOf(0.28f + (i % 3) * 0.22f, 0.36f + (i % 2) * 0.14f, 0.72f - (i % 2) * 0.30f),
                    hatId = hats[i % hats.size]
                )
            )
        }
        val copSpawns = listOf(-8f to -4f, 8f to -4f, -8f to 10f, 8f to 10f)
        for (i in 0 until copCount) {
            val sp = copSpawns[i % copSpawns.size]
            val target = MallWorld.vaultSpots[(i * 3) % MallWorld.vaultSpots.size]
            bots.add(
                SimBot(
                    id = "bot_cop_$i",
                    name = copNames[i % copNames.size],
                    isCop = true,
                    x = sp.first,
                    z = sp.second,
                    yaw = 0f,
                    goalX = target.x,
                    goalZ = target.z,
                    lastCheckX = sp.first,
                    lastCheckZ = sp.second,
                    skinRgb = skinTones[(i + 2) % skinTones.size],
                    hairRgb = hairColors[0],
                    outfitRgb = floatArrayOf(0.11f, 0.24f, 0.54f),
                    hatId = "hat_siren"
                )
            )
        }
    }

    fun syncRemotePlayers(players: List<RoomPlayer>, localUid: String) {
        val activeIds = mutableSetOf<String>()
        for (p in players) {
            if (p.userId == localUid || p.userId.isBlank()) continue
            activeIds.add(p.userId)
            val parsedColor = parseHexColor(p.outfitHex)
            val existing = remoteHumans[p.userId]
            val isCop = p.team == "GUARD" || p.role == "MALL_COP"
            val st = ActorState.entries.firstOrNull { it.name == p.playerState } ?: ActorState.ROAMING
            val em = PlayerEmote.fromRaw(p.emote)
            if (existing == null) {
                remoteHumans[p.userId] = RemoteHuman(
                    userId = p.userId,
                    displayName = p.displayName,
                    isCop = isCop,
                    x = p.posX.toFloat(),
                    z = p.posZ.toFloat(),
                    yaw = p.yaw.toFloat(),
                    targetX = p.posX.toFloat(),
                    targetZ = p.posZ.toFloat(),
                    targetYaw = p.yaw.toFloat(),
                    state = st,
                    hatId = p.equippedHat,
                    outfitRgb = parsedColor,
                    isDisguised = p.isDisguised,
                    carryingLoot = p.carryingItemId.isNotBlank() && !p.carryingFake,
                    carryingFake = p.carryingFake,
                    emote = em,
                    lastCallout = p.lastCallout,
                    bubbleTimer = if (p.lastCallout.isNotBlank()) 3.5f else 0f
                )
            } else {
                existing.targetX = p.posX.toFloat()
                existing.targetZ = p.posZ.toFloat()
                existing.targetYaw = p.yaw.toFloat()
                existing.state = st
                existing.hatId = p.equippedHat
                existing.outfitRgb = parsedColor
                existing.isDisguised = p.isDisguised
                existing.carryingLoot = p.carryingItemId.isNotBlank() && !p.carryingFake
                existing.carryingFake = p.carryingFake
                existing.emote = em
                if (p.lastCallout != existing.lastCallout && p.lastCallout.isNotBlank()) {
                    existing.lastCallout = p.lastCallout
                    existing.bubbleTimer = 3.5f
                }
            }
        }
        remoteHumans.keys.retainAll(activeIds)
    }

    fun syncRemoteVaults(docs: List<VaultCaseDoc>) {
        for (doc in docs) {
            val v = vaults.firstOrNull { it.spot.id == doc.vaultId } ?: continue
            val nextState = VaultState.entries.firstOrNull { it.name == doc.vaultStatus } ?: VaultState.REAL
            if (v.state != nextState || (doc.fakeImageBase64.isNotBlank() && doc.fakeImageBase64 != v.fakeBase64)) {
                v.state = nextState
                v.thiefId = doc.thiefUid
                v.forgeryGrade = doc.forgeryGrade
                v.alarmTriggered = doc.alarmTriggered
                if (doc.fakeImageBase64.isNotBlank() && doc.fakeImageBase64 != v.fakeBase64) {
                    v.fakeBase64 = doc.fakeImageBase64
                    v.fakeBitmap = ForgeryBitmapHelper.decodeBase64(doc.fakeImageBase64)
                    v.textureDirty = v.fakeBitmap != null
                }
            }
        }
    }

    private fun parseHexColor(hex: String): FloatArray {
        return try {
            val c = android.graphics.Color.parseColor(hex)
            floatArrayOf(
                android.graphics.Color.red(c) / 255f,
                android.graphics.Color.green(c) / 255f,
                android.graphics.Color.blue(c) / 255f
            )
        } catch (_: Exception) {
            floatArrayOf(0.17f, 0.90f, 0.65f)
        }
    }

    fun requestJump() {
        if (playerState == ActorState.DRAWING || playerState == ActorState.JAILED || pendingForgeryFor != null || unlockState != null) return
        if (playerGrounded) {
            playerVy = if (playerRole == MatchRole.MALL_COP) 6.0f else 7.6f
            playerGrounded = false
            landingSquash = -0.14f
            audio?.playQuickChatPing()
        }
    }

    fun tossDecoy() {
        if (decoyCooldown > 0f || playerState == ActorState.JAILED || playerState == ActorState.DRAWING) return
        val dirX = -sin(playerYaw)
        val dirZ = -cos(playerYaw)
        val (dx, dz) = MallWorld.resolveCollision(playerX + dirX * 4.5f, playerZ + dirZ * 4.5f, 0.35f)
        decoys.add(DecoyGadget(dx, dz, timeLeft = 9.5f))
        decoyCooldown = 14f
        audio?.playQuickChatPing()
        statusFeed = "Decoy tossed! Guards & crowd pulling toward noise."
        // Alert nearby AI guards and curious shoppers
        for (bot in bots) {
            if (bot.isCop && hypot(bot.x - dx, bot.z - dz) < 22f) {
                bot.goalX = dx
                bot.goalZ = dz
                bot.investigateTimer = 8f
                bot.lastBubble = "What was that noise?"
                bot.bubbleTimer = 2.6f
            }
        }
        for (npc in npcs) {
            if (hypot(npc.x - dx, npc.z - dz) < 12f && npc.panicTimer <= 0f) {
                npc.goalX = dx + (Random.nextFloat() - 0.5f) * 3f
                npc.goalZ = dz + (Random.nextFloat() - 0.5f) * 3f
                npc.pauseTimer = 0f
            }
        }
    }

    fun popFlashFlare() {
        if (flareCooldown > 0f || playerState == ActorState.JAILED || playerState == ActorState.DRAWING) return
        flares.add(FlashFlareFx(playerX, playerZ, timeLeft = 1.4f))
        flareCooldown = 18f
        flashBlindAlpha = 0.55f
        screenShake = 0.4f
        audio?.playShutterBurst()
        var stunned = 0
        for (bot in bots) {
            if (bot.isCop && hypot(bot.x - playerX, bot.z - playerZ) < 10.5f) {
                bot.stunTimer = 4.5f
                bot.suspicionOnPlayer = (bot.suspicionOnPlayer - 35f).coerceAtLeast(0f)
                bot.lastBubble = "ARGH! My eyes!"
                bot.bubbleTimer = 3f
                stunned++
            }
        }
        statusFeed = if (stunned > 0) "Flash flare dazzled $stunned Guard(s)!" else "Camera flash flare popped!"
    }

    fun copyNearestShopperDisguise(): Boolean {
        if (playerRole == MatchRole.MALL_COP || playerState == ActorState.JAILED) return false
        val nearest = npcs
            .filter { it.panicTimer <= 0f && hypot(it.x - playerX, it.z - playerZ) < 4.5f }
            .minByOrNull { hypot(it.x - playerX, it.z - playerZ) } ?: return false

        copiedSkinRgb = nearest.skinRgb.clone()
        copiedHairRgb = nearest.hairRgb.clone()
        copiedShirtRgb = nearest.hoodieRgb.clone()
        copiedPantsRgb = nearest.pantsRgb.clone()
        copiedShoeRgb = nearest.shoeRgb.clone()
        isDisguised = true
        isBlending = true
        audio?.playBlendToggle(true)
        statusFeed = "Disguise copied! Blend slows Guard suspicion."
        return true
    }

    fun triggerEmote(emote: PlayerEmote) {
        activeEmote = emote
        emoteTimer = 3.5f
        audio?.playQuickChatPing()
    }

    fun addTeamPing(x: Float, z: Float, label: String, isGuardTeam: Boolean) {
        pings.add(TeamPingBeacon(x, z, label, isGuardTeam, timeLeft = 9f))
        if (pings.size > 6) pings.removeAt(0)
        // Guards also route to teammate pings
        if (isGuardTeam) {
            for (bot in bots) {
                if (bot.isCop && hypot(bot.x - x, bot.z - z) < 28f) {
                    bot.goalX = x
                    bot.goalZ = z
                    bot.investigateTimer = 7f
                }
            }
        }
    }

    fun step(dtRaw: Float): Boolean {
        if (matchFinished) return false
        val dt = dtRaw.coerceIn(0.001f, 0.05f)

        timeRemaining = (timeRemaining - dt).coerceAtLeast(0f)
        if (screenShake > 0f) screenShake = (screenShake - dt * 2.5f).coerceAtLeast(0f)
        if (sirenFlash > 0f) sirenFlash = (sirenFlash - dt * 0.6f).coerceAtLeast(0f)
        if (flashBlindAlpha > 0f) flashBlindAlpha = (flashBlindAlpha - dt * 1.4f).coerceAtLeast(0f)
        if (speedBoostTimer > 0f) speedBoostTimer = (speedBoostTimer - dt).coerceAtLeast(0f)
        if (decoyCooldown > 0f) decoyCooldown = (decoyCooldown - dt).coerceAtLeast(0f)
        if (flareCooldown > 0f) flareCooldown = (flareCooldown - dt).coerceAtLeast(0f)
        if (alarmActiveTimer > 0f) alarmActiveTimer = (alarmActiveTimer - dt).coerceAtLeast(0f)
        if (calloutTimer > 0f) calloutTimer = (calloutTimer - dt).coerceAtLeast(0f)
        if (playerThrowAnimTimer > 0f) playerThrowAnimTimer = (playerThrowAnimTimer - dt).coerceAtLeast(0f)
        if (emoteTimer > 0f) {
            emoteTimer -= dt
            if (emoteTimer <= 0f) activeEmote = PlayerEmote.NONE
        }
        landingSquash += (0f - landingSquash) * (1f - kotlin.math.exp(-12f * dt))

        // Tick gadgets & pings
        decoys.forEach { it.timeLeft -= dt }
        decoys.removeAll { it.timeLeft <= 0f }
        flares.forEach { it.timeLeft -= dt }
        flares.removeAll { it.timeLeft <= 0f }
        pings.forEach { it.timeLeft -= dt }
        pings.removeAll { it.timeLeft <= 0f }

        // Tick timing-ring alarm lock minigame
        unlockState?.let { lock ->
            lock.needleAngle = (lock.needleAngle + dt * lock.speed) % (2f * PI.toFloat())
        }

        if (panicTimer > 0f) {
            panicTimer = (panicTimer - dt).coerceAtLeast(0f)
            if (panicTimer > 0f && Random.nextFloat() < dt * 2.4f) {
                audio?.playShutterBurst()
            }
        }

        // Dynamic Gallery Events
        if (timeRemaining <= 60f && activeEvent != MallEvent.LOCKDOWN) {
            activeEvent = MallEvent.LOCKDOWN
            statusFeed = "LOCKDOWN! Gates open — extract now!"
            audio?.playQuickChatPing()
        } else if (timeRemaining <= nextEventAt && timeRemaining > 65f) {
            activeEvent = if (Random.nextBoolean()) MallEvent.FLASH_SALE else MallEvent.SELFIE_WALL
            eventTimer = 24f
            nextEventAt -= 60f
            statusFeed = activeEvent.banner
            audio?.playQuickChatPing()
            triggerEventBehavior(activeEvent)
        }
        if (eventTimer > 0f && activeEvent != MallEvent.LOCKDOWN) {
            eventTimer -= dt
            if (eventTimer <= 0f) activeEvent = MallEvent.NONE
        }

        // Player Movement & Physics (including CARRIED overhead & THROWN arc to Jail!)
        if (playerState == ActorState.CARRIED) {
            val carrier = bots.firstOrNull { it.id == carriedByBotId }
            if (carrier != null) {
                playerX = carrier.x
                playerZ = carrier.z
                playerY = 2.45f + sin(carrier.walkPhase * 2f) * 0.06f
                playerBodyYaw = carrier.yaw + PI.toFloat() * 0.5f
                playerSpeedNorm = 0f
                playerVx = 0f
                playerVz = 0f
            } else {
                playerState = ActorState.ROAMING
                playerY = 0f
                carriedByBotId = ""
            }
        } else if (playerState == ActorState.THROWN) {
            val arc = playerTossArc
            if (arc != null) {
                arc.elapsed += dt
                val t = (arc.elapsed / arc.duration).coerceIn(0f, 1f)
                playerX = arc.startX + (arc.endX - arc.startX) * t
                playerZ = arc.startZ + (arc.endZ - arc.startZ) * t
                playerY = arc.startY * (1f - t) + sin(t * PI.toFloat()) * 4.2f
                playerBodyYaw += dt * 7.5f
                if (t >= 1f) {
                    playerTossArc = null
                    playerY = 0f
                    playerState = ActorState.JAILED
                    playerX = MallWorld.JAIL_X
                    playerZ = MallWorld.JAIL_Z
                    landingSquash = 0.25f
                    screenShake = 0.9f
                    audio?.playArrestCatch()
                    statusFeed = "Thrown into the Security Jail! Pick the lock to escape."
                }
            } else {
                playerState = ActorState.JAILED
                playerY = 0f
            }
        } else if (playerState != ActorState.DRAWING && playerState != ActorState.JAILED && pendingForgeryFor == null && unlockState == null) {
            val carrySlow = if (playerCarryingBotId.isNotEmpty()) 0.86f else 1f
            val maxSpeed = when {
                playerRole == MatchRole.MALL_COP -> if (isSprinting) 9.0f else 6.2f
                isBlending -> 2.35f
                isConcealingPackage -> 3.65f
                isCrouching -> 3.0f
                isSprinting -> 8.2f
                else -> 5.1f
            } * carrySlow * if (speedBoostTimer > 0f) 1.32f else 1f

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

            val accelRate = if (playerGrounded) (if (rawLen > 0.06f) 12.5f else 10.5f) else 3.2f
            val blend = 1f - kotlin.math.exp(-accelRate * dt)
            playerVx += (desiredVx - playerVx) * blend
            playerVz += (desiredVz - playerVz) * blend

            val nextX = playerX + playerVx * dt
            val nextZ = playerZ + playerVz * dt
            val (rx, rz) = MallWorld.resolveCollision(nextX, nextZ, 0.48f, allowJailExit = true)
            if (abs(rx - nextX) > 0.02f) playerVx *= 0.25f
            if (abs(rz - nextZ) > 0.02f) playerVz *= 0.25f
            playerX = rx
            playerZ = rz

            if (!playerGrounded || playerVy != 0f) {
                playerVy -= 19.5f * dt
                playerY += playerVy * dt
                if (playerY <= 0f) {
                    playerY = 0f
                    if (playerVy < -3.0f) landingSquash = 0.16f
                    playerVy = 0f
                    playerGrounded = true
                }
            }

            val speed = hypot(playerVx, playerVz)
            playerSpeedNorm = (speed / 8.0f).coerceIn(0f, 1.15f)
            if (speed > 0.28f) {
                val targetYaw = atan2(-playerVx, -playerVz)
                val diff = normalizeAngle(targetYaw - playerBodyYaw)
                playerBodyYaw = normalizeAngle(playerBodyYaw + (1f - kotlin.math.exp(-11.5f * dt)) * diff)
                playerTurnTilt += ((diff * 0.22f).coerceIn(-0.18f, 0.18f) - playerTurnTilt) * (1f - kotlin.math.exp(-10f * dt))
                walkBobPhase += dt * (2.6f + speed * 1.45f)
            } else {
                playerTurnTilt *= (1f - kotlin.math.exp(-10f * dt))
                walkBobPhase += dt * 1.6f
            }
            val targetLean = (speed / 8.5f) * 0.17f
            playerLean += (targetLean - playerLean) * (1f - kotlin.math.exp(-9f * dt))
        } else {
            playerVx = 0f
            playerVz = 0f
            playerSpeedNorm = 0f
            playerLean = 0f
        }

        // Update any bots currently being thrown in a parabolic arc into Jail
        val finishedArcs = mutableListOf<String>()
        for ((botId, arc) in botTossArcs) {
            val b = bots.firstOrNull { it.id == botId }
            if (b == null) {
                finishedArcs.add(botId)
                continue
            }
            arc.elapsed += dt
            val t = (arc.elapsed / arc.duration).coerceIn(0f, 1f)
            b.x = arc.startX + (arc.endX - arc.startX) * t
            b.z = arc.startZ + (arc.endZ - arc.startZ) * t
            b.yaw += dt * 7.5f
            if (t >= 1f) {
                b.state = ActorState.JAILED
                b.x = arc.endX
                b.z = arc.endZ
                b.actionCooldown = 16f
                b.lastBubble = "Oof! Jailed!"
                b.bubbleTimer = 3f
                audio?.playArrestCatch()
                finishedArcs.add(botId)
            }
        }
        finishedArcs.forEach { botTossArcs.remove(it) }

        // Smoothly interpolate remote real players
        updateRemoteHumans(dt)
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

    private fun updateRemoteHumans(dt: Float) {
        val lerp = 1f - kotlin.math.exp(-9f * dt)
        for (rh in remoteHumans.values) {
            if (rh.bubbleTimer > 0f) rh.bubbleTimer -= dt
            val prevX = rh.x
            val prevZ = rh.z
            rh.x += (rh.targetX - rh.x) * lerp
            rh.z += (rh.targetZ - rh.z) * lerp
            rh.yaw = normalizeAngle(rh.yaw + normalizeAngle(rh.targetYaw - rh.yaw) * lerp)
            val spd = hypot(rh.x - prevX, rh.z - prevZ) / dt.coerceAtLeast(0.01f)
            rh.speedNorm = (spd / 7.5f).coerceIn(0f, 1.15f)
            rh.walkPhase += dt * (if (spd > 0.25f) 2.5f + spd * 1.4f else 1.4f)
        }
    }

    /**
     * Waypoint-graph routed NPC navigation with obstacle whisker steering,
     * stuck recovery, bench sitting, exhibit admiring, and fountain strolling.
     */
    private fun updateNpcs(dt: Float) {
        for (npc in npcs) {
            if (npc.panicTimer > 0f) {
                npc.panicTimer -= dt
                npc.isSitting = false
                npc.flashCooldown -= dt
                if (npc.flashCooldown <= 0f) {
                    npc.isFlashing = npc.behavior == NpcBehavior.PANIC_RECORDING
                    npc.flashCooldown = 0.35f + Random.nextFloat() * 0.45f
                } else if (npc.flashCooldown < 0.2f) {
                    npc.isFlashing = false
                }
                if (npc.panicTimer <= 0f) {
                    npc.behavior = NpcBehavior.STROLLING
                    npc.isFlashing = false
                }
            } else {
                npc.isFlashing = npc.behavior == NpcBehavior.SELFIE && (sin(npc.walkPhase * 2f) > 0.96f)
            }

            if (npc.pauseTimer > 0f && npc.panicTimer <= 0f) {
                npc.pauseTimer -= dt
                npc.vx *= (1f - kotlin.math.exp(-8f * dt))
                npc.vz *= (1f - kotlin.math.exp(-8f * dt))
                npc.speedNorm = 0f
                npc.walkPhase += dt * 1.1f
                if (npc.pauseTimer <= 0f) {
                    npc.isSitting = false
                    pickNewNpcGoal(npc)
                }
                continue
            }

            val spd = when (npc.behavior) {
                NpcBehavior.STAMPEDE -> npc.speed * 2.35f
                NpcBehavior.FOUNTAIN_LOOP -> npc.speed * 0.92f
                else -> npc.speed
            }
            val goalDist = hypot(npc.goalX - npc.x, npc.goalZ - npc.z)
            if (goalDist < 1.8f) {
                if (npc.panicTimer <= 0f && Random.nextFloat() < 0.55f) {
                    npc.pauseTimer = 3.0f + Random.nextFloat() * 4.5f
                    if (npc.behavior == NpcBehavior.SITTING_BENCH) npc.isSitting = true
                } else {
                    pickNewNpcGoal(npc)
                }
                continue
            }

            val (hopX, hopZ) = MallWorld.nextWaypointToward(npc.x, npc.z, npc.goalX, npc.goalZ)
            val dx = hopX - npc.x
            val dz = hopZ - npc.z
            val d = hypot(dx, dz).coerceAtLeast(0.01f)
            var steerX = dx / d
            var steerZ = dz / d

            // Forward obstacle whisker avoidance
            val clearAhead = MallWorld.raycastWallDistance(npc.x, npc.z, steerX, steerZ, 1.8f, margin = 0.25f)
            if (clearAhead < 1.35f) {
                val leftX = -steerZ
                val leftZ = steerX
                val leftClear = MallWorld.raycastWallDistance(npc.x, npc.z, leftX, leftZ, 2.2f, margin = 0.2f)
                val rightClear = MallWorld.raycastWallDistance(npc.x, npc.z, -leftX, -leftZ, 2.2f, margin = 0.2f)
                val turn = if (leftClear >= rightClear) 1f else -1f
                steerX = steerX * 0.4f + leftX * turn * 0.9f
                steerZ = steerZ * 0.4f + leftZ * turn * 0.9f
                val sn = hypot(steerX, steerZ).coerceAtLeast(0.01f)
                steerX /= sn
                steerZ /= sn
            }

            val desVx = steerX * spd
            val desVz = steerZ * spd
            val blend = 1f - kotlin.math.exp(-5.0f * dt)
            npc.vx += (desVx - npc.vx) * blend
            npc.vz += (desVz - npc.vz) * blend

            val (rx, rz) = MallWorld.resolveCollision(npc.x + npc.vx * dt, npc.z + npc.vz * dt, 0.40f)
            npc.x = rx
            npc.z = rz

            // Stuck detection & automatic reroute
            npc.stuckTimer += dt
            if (npc.stuckTimer >= 1.6f) {
                val moved = hypot(npc.x - npc.lastProgressX, npc.z - npc.lastProgressZ)
                if (moved < 0.65f && npc.pauseTimer <= 0f) {
                    pickNewNpcGoal(npc)
                }
                npc.lastProgressX = npc.x
                npc.lastProgressZ = npc.z
                npc.stuckTimer = 0f
            }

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

    private fun pickNewNpcGoal(npc: SimNpc) {
        val roll = Random.nextFloat()
        when {
            roll < 0.25f -> {
                val v = MallWorld.vaultSpots.random()
                val ang = Random.nextFloat() * 6.28f
                npc.goalX = v.x + cos(ang) * 2.5f
                npc.goalZ = v.z + sin(ang) * 2.5f
                npc.behavior = NpcBehavior.ADMIRING_EXHIBIT
            }
            roll < 0.38f -> {
                val b = MallWorld.benches.random()
                npc.goalX = b.x
                npc.goalZ = b.z
                npc.behavior = NpcBehavior.SITTING_BENCH
            }
            roll < 0.54f -> {
                val ang = Random.nextFloat() * 6.28f
                npc.goalX = cos(ang) * 6.2f
                npc.goalZ = sin(ang) * 6.2f
                npc.behavior = NpcBehavior.FOUNTAIN_LOOP
            }
            roll < 0.66f -> {
                val fb = MallWorld.flowerBeds.random()
                npc.goalX = fb.x + (Random.nextFloat() - 0.5f) * (fb.w + 2.5f)
                npc.goalZ = fb.z + (if (Random.nextBoolean()) fb.d * 0.5f + 1.4f else -(fb.d * 0.5f + 1.4f))
                npc.behavior = NpcBehavior.SELFIE
            }
            else -> {
                val n = MallWorld.navNodes.random()
                npc.goalX = n.x
                npc.goalZ = n.z
                npc.behavior = NpcBehavior.STROLLING
            }
        }
    }

    /**
     * Smart tactical Guards using BFS navigation, line-of-sight suspicion meters,
     * decoy/alarm investigation, and fair pursuit cooldowns.
     */
    private fun updateBots(dt: Float) {
        var highestSuspicion = 0f
        for (bot in bots) {
            if (bot.emoteTimer > 0f) {
                bot.emoteTimer -= dt
                if (bot.emoteTimer <= 0f) bot.emote = PlayerEmote.NONE
            }
            if (bot.throwAnimTimer > 0f) bot.throwAnimTimer -= dt
            if (bot.bubbleTimer > 0f) bot.bubbleTimer -= dt
            if (bot.actionCooldown > 0f) bot.actionCooldown -= dt
            if (bot.investigateTimer > 0f) bot.investigateTimer -= dt
            if (bot.state == ActorState.ESCAPED || bot.state == ActorState.THROWN) continue

            if (bot.state == ActorState.CARRIED) {
                if (playerCarryingBotId == bot.id) {
                    bot.x = playerX
                    bot.z = playerZ
                    bot.yaw = playerBodyYaw + PI.toFloat() * 0.5f
                    bot.speedNorm = 0f
                } else {
                    val carrier = bots.firstOrNull { it.carryingBotId == bot.id }
                    if (carrier != null) {
                        bot.x = carrier.x
                        bot.z = carrier.z
                        bot.yaw = carrier.yaw + PI.toFloat() * 0.5f
                    } else {
                        bot.state = ActorState.ROAMING
                    }
                }
                continue
            }

            if (bot.stunTimer > 0f) {
                bot.stunTimer -= dt
                bot.speedNorm = 0f
                continue
            }

            if (bot.state == ActorState.JAILED) {
                if (bot.actionCooldown <= 0f) {
                    bot.state = ActorState.ROAMING
                    bot.x = -12f
                    bot.z = 22f
                    bot.lastBubble = "Busted out!"
                    bot.bubbleTimer = 3f
                    bot.emote = PlayerEmote.LAUGH
                    bot.emoteTimer = 3f
                }
                continue
            }

            if (bot.isCop) {
                // If this Bot Guard is carrying the PLAYER or a BOT THIEF overhead -> drive to fixed Jail & THROW them in!
                if (bot.carryingPlayer || bot.carryingBotId.isNotEmpty()) {
                    bot.goalX = MallWorld.JAIL_DOOR_X
                    bot.goalZ = MallWorld.JAIL_DOOR_Z
                    moveBotAlongGraph(bot, 4.95f, dt)
                    val jailDoorDist = hypot(bot.x - MallWorld.JAIL_DOOR_X, bot.z - MallWorld.JAIL_DOOR_Z)
                    if (jailDoorDist < 3.4f) {
                        bot.throwAnimTimer = 0.7f
                        bot.yaw = atan2(-(MallWorld.JAIL_X - bot.x), -(MallWorld.JAIL_Z - bot.z))
                        if (bot.carryingPlayer) {
                            bot.carryingPlayer = false
                            carriedByBotId = ""
                            playerState = ActorState.THROWN
                            playerTossArc = TossArc(
                                startX = bot.x,
                                startY = 2.45f,
                                startZ = bot.z,
                                endX = MallWorld.JAIL_X + (Random.nextFloat() - 0.5f) * 2.2f,
                                endZ = MallWorld.JAIL_Z + (Random.nextFloat() - 0.5f) * 2.2f
                            )
                            bot.lastBubble = "Into the slammer!"
                            bot.bubbleTimer = 3f
                            bot.emote = PlayerEmote.SALUTE
                            bot.emoteTimer = 3f
                            statusFeed = "${bot.name} is throwing you into Jail!"
                        } else {
                            val prisoner = bots.firstOrNull { it.id == bot.carryingBotId }
                            bot.carryingBotId = ""
                            if (prisoner != null) {
                                prisoner.state = ActorState.THROWN
                                botTossArcs[prisoner.id] = TossArc(
                                    startX = bot.x,
                                    startY = 2.45f,
                                    startZ = bot.z,
                                    endX = MallWorld.JAIL_X + (Random.nextFloat() - 0.5f) * 2.6f,
                                    endZ = MallWorld.JAIL_Z + (Random.nextFloat() - 0.5f) * 2.6f
                                )
                                bot.lastBubble = "Booked!"
                                bot.bubbleTimer = 2.5f
                                bot.emote = PlayerEmote.SALUTE
                                bot.emoteTimer = 2.5f
                            }
                        }
                        bot.actionCooldown = 6f
                    }
                    continue
                }

                val pDist = hypot(playerX - bot.x, playerZ - bot.z)
                val canSeePlayer = playerRole == MatchRole.BOOTLEGGER &&
                    playerState == ActorState.ROAMING &&
                    pDist < 17f &&
                    MallWorld.hasLineOfSight(bot.x, bot.z, playerX, playerZ)

                if (canSeePlayer) {
                    val stealthMult = when {
                        isDisguised && isBlending -> 0.14f
                        isConcealingPackage && isBlending -> 0.18f
                        isConcealingPackage -> 0.24f
                        isDisguised -> 0.42f
                        isBlending -> 0.30f
                        else -> 1.0f
                    }
                    val rate = when {
                        carryingItem != null && carryingFake == null && !isConcealingPackage -> 48f
                        carryingItem != null && carryingFake == null && isConcealingPackage -> 12f
                        isSprinting -> 34f
                        !playerGrounded -> 28f
                        else -> 6f
                    } * stealthMult * (1f - (pDist / 22f).coerceIn(0f, 0.7f))
                    // Very close pat-down check exposes a concealed package
                    val closeCheckBoost = if (isConcealingPackage && carryingItem != null && pDist < 3.4f) 32f else 0f
                    bot.suspicionOnPlayer = (bot.suspicionOnPlayer + (rate + closeCheckBoost) * dt).coerceIn(0f, 100f)

                    if (isConcealingPackage && bot.suspicionOnPlayer >= 72f) {
                        isConcealingPackage = false
                        statusFeed = "${bot.name} spotted your hidden package!"
                        bot.lastBubble = "Hey! What's under there?"
                        bot.bubbleTimer = 2.8f
                    }
                } else {
                    bot.suspicionOnPlayer = (bot.suspicionOnPlayer - 14f * dt).coerceAtLeast(0f)
                }
                if (bot.suspicionOnPlayer > highestSuspicion) highestSuspicion = bot.suspicionOnPlayer

                // Decide Guard goal: chase high-suspicion player > investigate alarm/decoy > patrol vaults
                val chasingPlayer = canSeePlayer && bot.suspicionOnPlayer >= 55f
                if (chasingPlayer) {
                    bot.goalX = playerX
                    bot.goalZ = playerZ
                } else if (bot.investigateTimer <= 0f && hypot(bot.goalX - bot.x, bot.goalZ - bot.z) < 2.2f) {
                    val exposed = vaults.firstOrNull { it.alarmTriggered && it.state != VaultState.EXPOSED }
                    val vSpot = exposed?.spot ?: MallWorld.vaultSpots.random()
                    bot.goalX = vSpot.x
                    bot.goalZ = vSpot.z
                }

                val spd = when {
                    chasingPlayer -> 5.8f
                    bot.investigateTimer > 0f -> 5.3f
                    else -> 4.3f
                }
                moveBotAlongGraph(bot, spd, dt)

                if (playerRole == MatchRole.BOOTLEGGER && playerState == ActorState.ROAMING && bot.actionCooldown <= 0f) {
                    val overtLoot = carryingItem != null && !isDisguised && !isConcealingPackage
                    if (pDist < 2.4f && playerY < 1.0f && (bot.suspicionOnPlayer >= 78f || overtLoot)) {
                        // Physically pick up the player overhead & carry to the fixed Jail cell!
                        isConcealingPackage = false
                        isBlending = false
                        isSprinting = false
                        playerState = ActorState.CARRIED
                        carriedByBotId = bot.id
                        bot.carryingPlayer = true
                        bot.suspicionOnPlayer = 0f
                        bot.goalX = MallWorld.JAIL_DOOR_X
                        bot.goalZ = MallWorld.JAIL_DOOR_Z
                        screenShake = 0.65f
                        audio?.playArrestCatch()
                        bot.lastBubble = "Gotcha! Off to Jail!"
                        bot.bubbleTimer = 3.2f
                        statusFeed = "${bot.name} picked you up! Carrying to Jail..."
                    }
                }
            } else {
                // Smarter Bot Bootleggers routing across wings & courtyard
                val goalDist = hypot(bot.goalX - bot.x, bot.goalZ - bot.z)
                if (goalDist < 2.2f && bot.actionCooldown <= 0f) {
                    val realVault = vaults.firstOrNull { it.state == VaultState.REAL && hypot(it.spot.x - bot.x, it.spot.z - bot.z) < 3.6f }
                        ?: vaults.filter { it.state == VaultState.REAL }.randomOrNull()
                    if (bot.carryingRealType == null && realVault != null && Random.nextFloat() < 0.45f) {
                        bot.carryingRealType = realVault.spot.itemType
                        bot.carryingFake = false
                        val fit = MallWorld.fittingRooms.random()
                        bot.goalX = fit.x
                        bot.goalZ = fit.z
                        bot.actionCooldown = 4.5f
                    } else if (bot.carryingRealType != null && !bot.carryingFake) {
                        bot.carryingFake = true
                        val targetVault = vaults.filter { it.state == VaultState.REAL }.randomOrNull()
                        if (targetVault != null) {
                            bot.goalX = targetVault.spot.x
                            bot.goalZ = targetVault.spot.z
                        }
                        bot.actionCooldown = 4.5f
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
                        onVaultChanged?.invoke(realVault)
                        bot.carryingRealType = null
                        bot.carryingFake = false
                        bot.actionCooldown = 10f
                        bot.lastBubble = "Swap clean!"
                        bot.bubbleTimer = 2.5f
                        bot.emote = if (Random.nextBoolean()) PlayerEmote.DANCE else PlayerEmote.LAUGH
                        bot.emoteTimer = 3.2f
                        statusFeed = "${bot.name} swapped ${realVault.spot.label}!"
                    } else {
                        val node = MallWorld.navNodes.random()
                        bot.goalX = node.x
                        bot.goalZ = node.z
                        bot.actionCooldown = 2.0f
                    }
                }
                moveBotAlongGraph(bot, 3.85f, dt)
            }
        }
        maxPlayerSuspicion = highestSuspicion
    }

    private fun moveBotAlongGraph(bot: SimBot, spd: Float, dt: Float) {
        val (hopX, hopZ) = MallWorld.nextWaypointToward(bot.x, bot.z, bot.goalX, bot.goalZ)
        val dx = hopX - bot.x
        val dz = hopZ - bot.z
        val d = hypot(dx, dz).coerceAtLeast(0.01f)
        val desVx = if (d > 0.35f) (dx / d) * spd else 0f
        val desVz = if (d > 0.35f) (dz / d) * spd else 0f
        val blend = 1f - kotlin.math.exp(-6.5f * dt)
        bot.vx += (desVx - bot.vx) * blend
        bot.vz += (desVz - bot.vz) * blend
        val (rx, rz) = MallWorld.resolveCollision(bot.x + bot.vx * dt, bot.z + bot.vz * dt, 0.50f)
        bot.x = rx
        bot.z = rz

        bot.stuckTimer += dt
        if (bot.stuckTimer >= 2.0f) {
            if (hypot(bot.x - bot.lastCheckX, bot.z - bot.lastCheckZ) < 0.7f) {
                val n = MallWorld.navNodes.random()
                bot.goalX = n.x
                bot.goalZ = n.z
            }
            bot.lastCheckX = bot.x
            bot.lastCheckZ = bot.z
            bot.stuckTimer = 0f
        }

        val curSpd = hypot(bot.vx, bot.vz)
        bot.speedNorm = (curSpd / 5.0f).coerceIn(0f, 1.15f)
        if (curSpd > 0.22f) {
            val targetYaw = atan2(-bot.vx, -bot.vz)
            bot.yaw = normalizeAngle(bot.yaw + normalizeAngle(targetYaw - bot.yaw) * (1f - kotlin.math.exp(-8f * dt)))
            bot.walkPhase += dt * (2.5f + curSpd * 1.5f)
        }
    }

    private fun resolveCharacterSeparations(dt: Float) {
        val playerRadius = 0.48f
        val npcRadius = 0.38f

        if (playerState != ActorState.JAILED && playerY < 1.2f) {
            for (npc in npcs) {
                if (npc.isSitting) continue
                val dx = playerX - npc.x
                val dz = playerZ - npc.z
                val minD = playerRadius + npcRadius
                val dSq = dx * dx + dz * dz
                if (dSq < minD * minD && dSq > 0.0001f) {
                    val d = sqrt(dSq)
                    val nx = dx / d
                    val nz = dz / d
                    val pen = minD - d
                    playerX += nx * pen * 0.30f
                    playerZ += nz * pen * 0.30f
                    npc.x -= nx * pen * 0.70f
                    npc.z -= nz * pen * 0.70f
                    npc.vx -= nx * (pen * 4.5f + hypot(playerVx, playerVz) * 0.25f) * dt * 8f
                    npc.vz -= nz * (pen * 4.5f + hypot(playerVx, playerVz) * 0.25f) * dt * 8f
                }
            }
        }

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
                }
            }
        }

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
            npc.isSitting = false
            if (event == MallEvent.FLASH_SALE && idx % 2 == 0) {
                npc.goalX = focus.x + (Random.nextFloat() - 0.5f) * 6f
                npc.goalZ = focus.z + (Random.nextFloat() - 0.5f) * 6f
            } else if (event == MallEvent.SELFIE_WALL && idx % 2 == 0) {
                val ang = Random.nextFloat() * 6.28f
                npc.goalX = cos(ang) * 7.5f
                npc.goalZ = sin(ang) * 7.5f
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
            if (dist < 24f) {
                npc.isSitting = false
                npc.behavior = if (Random.nextBoolean()) NpcBehavior.PANIC_RECORDING else NpcBehavior.STAMPEDE
                npc.panicTimer = 8f + Random.nextFloat() * 4f
                val awayX = (npc.x - originX) / dist.coerceAtLeast(0.5f)
                val awayZ = (npc.z - originZ) / dist.coerceAtLeast(0.5f)
                val impulse = ((1f - dist / 24f) * 7.5f).coerceAtLeast(2.0f)
                npc.vx += awayX * impulse
                npc.vz += awayZ * impulse
                npc.goalX = (npc.x + awayX * 16f).coerceIn(-35f, 35f)
                npc.goalZ = (npc.z + awayZ * 16f).coerceIn(-35f, 35f)
            }
        }
        if (strikes >= 3) {
            finishMatch("BOOTLEGGERS", "3 WRONG ARRESTS — LAWSUIT WIN!")
        }
    }

    private fun updateContextAction() {
        if (playerState == ActorState.JAILED || playerState == ActorState.CARRIED || playerState == ActorState.THROWN || playerState == ActorState.DRAWING || unlockState != null) {
            lastContext = ContextAction()
            return
        }

        if (playerRole == MatchRole.BOOTLEGGER) {
            val swapped = vaults.count { it.state == VaultState.SWAPPED || it.state == VaultState.EXPOSED }
            // Exits open whenever you have swapped at least 1 vault, carry a fake, or during Lockdown!
            if (activeEvent == MallEvent.LOCKDOWN || swapped >= 1 || carryingFake != null) {
                for (gate in MallWorld.exitGates) {
                    if (hypot(playerX - gate.x, playerZ - gate.z) < 5.0f) {
                        lastContext = ContextAction(ContextActionType.EXTRACT, gate.id, "EXIT MALL")
                        return
                    }
                }
            }
            if (carryingItem != null && carryingFake == null) {
                for (fit in MallWorld.fittingRooms) {
                    if (hypot(playerX - fit.x, playerZ - fit.z) < 4.2f) {
                        lastContext = ContextAction(ContextActionType.DRAW_FAKE, fit.id, "DRAW FAKE")
                        return
                    }
                }
            }
            if (carryingFake != null) {
                val targetVault = vaults.firstOrNull {
                    it.spot.id == carryingVaultId && hypot(playerX - it.spot.x, playerZ - it.spot.z) < 4.6f
                } ?: vaults.firstOrNull {
                    it.state == VaultState.REAL && hypot(playerX - it.spot.x, playerZ - it.spot.z) < 4.6f
                }
                if (targetVault != null) {
                    lastContext = ContextAction(ContextActionType.SWAP_FAKE, targetVault.spot.id, "SWAP FAKE")
                    return
                }
            }
            // Stash stolen/fake package in a hidden planter alcove, or grab it back when clean
            if (carryingItem != null) {
                val emptyStash = stashes.firstOrNull { !it.hasItem && hypot(playerX - it.spot.x, playerZ - it.spot.z) < 3.6f }
                if (emptyStash != null) {
                    lastContext = ContextAction(ContextActionType.STASH_LOOT, emptyStash.spot.id, "STASH LOOT")
                    return
                }
            } else {
                val fullStash = stashes.firstOrNull { it.hasItem && hypot(playerX - it.spot.x, playerZ - it.spot.z) < 3.6f }
                if (fullStash != null) {
                    lastContext = ContextAction(ContextActionType.RETRIEVE_STASH, fullStash.spot.id, "GRAB STASH")
                    return
                }
                val realVault = vaults.firstOrNull {
                    it.state == VaultState.REAL && hypot(playerX - it.spot.x, playerZ - it.spot.z) < 4.6f
                }
                if (realVault != null) {
                    val price = "$${realVault.spot.valueDollars / 1000}K"
                    val lockTag = if (realVault.spot.rarity.lockRings > 0) "CRACK" else "STEAL"
                    lastContext = ContextAction(ContextActionType.STEAL, realVault.spot.id, "$lockTag $price")
                    return
                }
            }
            val jailedBot = bots.firstOrNull { it.state == ActorState.JAILED && hypot(playerX - it.x, playerZ - it.z) < 5.5f }
            if (jailedBot != null) {
                lastContext = ContextAction(ContextActionType.RESCUE, jailedBot.id, "FREE ${jailedBot.name}")
                return
            }
        } else {
            // If Guard player is carrying a caught Thief overhead -> throw inside Jail cell!
            if (playerCarryingBotId.isNotEmpty()) {
                val doorDist = hypot(playerX - MallWorld.JAIL_DOOR_X, playerZ - MallWorld.JAIL_DOOR_Z)
                if (doorDist < 7.8f) {
                    lastContext = ContextAction(ContextActionType.THROW_JAIL, playerCarryingBotId, "THROW IN JAIL")
                } else {
                    lastContext = ContextAction(ContextActionType.NONE, "", "CARRY TO JAIL")
                }
                return
            }
            val stuffedStash = stashes.firstOrNull { it.hasItem && hypot(playerX - it.spot.x, playerZ - it.spot.z) < 3.6f }
            if (stuffedStash != null) {
                lastContext = ContextAction(ContextActionType.SEARCH_STASH, stuffedStash.spot.id, "SEIZE STASH")
                return
            }
            val nearVault = vaults.firstOrNull { hypot(playerX - it.spot.x, playerZ - it.spot.z) < 4.5f && it.state == VaultState.SWAPPED }
            if (nearVault != null) {
                lastContext = ContextAction(ContextActionType.INSPECT_CASE, nearVault.spot.id, "INSPECT CASE")
                return
            }
            val nearBot = bots.firstOrNull { !it.isCop && it.state != ActorState.JAILED && it.state != ActorState.CARRIED && it.state != ActorState.THROWN && hypot(playerX - it.x, playerZ - it.z) < 3.8f }
            if (nearBot != null) {
                lastContext = ContextAction(ContextActionType.ARREST, nearBot.id, "PICK UP ${nearBot.name}")
                return
            }
            val nearNpc = npcs.firstOrNull { hypot(playerX - it.x, playerZ - it.z) < 3.0f }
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
                if (vault.spot.rarity.lockRings > 0) {
                    unlockState = AlarmUnlockState(
                        vaultId = vault.spot.id,
                        itemLabel = vault.spot.label,
                        rarity = vault.spot.rarity,
                        ringsTotal = vault.spot.rarity.lockRings,
                        targetStart = Random.nextFloat() * 4.5f,
                        targetWidth = if (vault.spot.rarity == ItemRarity.LEGENDARY) 0.72f else 0.98f,
                        speed = if (vault.spot.rarity == ItemRarity.LEGENDARY) 3.7f else 2.9f
                    )
                    audio?.playQuickChatPing()
                } else {
                    completeSteal(vault)
                }
            }
            ContextActionType.DRAW_FAKE -> {
                val item = carryingItem ?: return
                playerState = ActorState.DRAWING
                isConcealingPackage = false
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
                onVaultChanged?.invoke(vault)
                carryingItem = null
                carryingItemId = ""
                carryingItemLabel = ""
                carryingFake = null
                carryingVaultId = ""
                isConcealingPackage = false
                swapsByPlayer += 1
                totalLootValue += vault.spot.valueDollars
                audio?.playSwapSuccess()
                statusFeed = "Swapped ${vault.spot.label} (${fake.grade})! Exits are glowing!"
            }
            ContextActionType.STASH_LOOT -> {
                val stash = stashes.firstOrNull { it.spot.id == action.targetId } ?: return
                val item = carryingItem ?: return
                stash.hasItem = true
                stash.vaultId = carryingVaultId
                stash.itemType = item
                stash.itemId = carryingItemId
                stash.itemLabel = carryingItemLabel
                stash.fakeResult = carryingFake
                stash.ownerId = "player"
                carryingItem = null
                carryingItemId = ""
                carryingItemLabel = ""
                carryingFake = null
                carryingVaultId = ""
                isConcealingPackage = false
                audio?.playBlendToggle(true)
                statusFeed = "Stashed in ${stash.spot.label}! You look 100% clean."
            }
            ContextActionType.RETRIEVE_STASH -> {
                val stash = stashes.firstOrNull { it.spot.id == action.targetId && it.hasItem } ?: return
                carryingVaultId = stash.vaultId
                carryingItem = stash.itemType
                carryingItemId = stash.itemId
                carryingItemLabel = stash.itemLabel
                carryingFake = stash.fakeResult
                isConcealingPackage = true // Automatically tucked on pickup!
                stash.hasItem = false
                stash.itemType = null
                stash.fakeResult = null
                audio?.playVaultSteal()
                statusFeed = "Grabbed ${carryingItemLabel} (concealed)."
            }
            ContextActionType.SEARCH_STASH -> {
                val stash = stashes.firstOrNull { it.spot.id == action.targetId && it.hasItem } ?: return
                val vault = vaults.firstOrNull { it.spot.id == stash.vaultId }
                if (vault != null && vault.state == VaultState.STOLEN_EMPTY) {
                    vault.state = VaultState.REAL
                    onVaultChanged?.invoke(vault)
                }
                stash.hasItem = false
                stash.itemType = null
                stash.fakeResult = null
                audio?.playShutterBurst()
                statusFeed = "Confiscated stashed loot from ${stash.spot.label}!"
            }
            ContextActionType.INSPECT_CASE -> {
                val vault = vaults.firstOrNull { it.spot.id == action.targetId } ?: return
                vault.state = VaultState.EXPOSED
                onVaultChanged?.invoke(vault)
                inspectingVault = vault
                audio?.playShutterBurst()
                statusFeed = "Exposed fake: ${vault.forgeryGrade}."
            }
            ContextActionType.ARREST -> {
                if (action.targetId.startsWith("npc_")) {
                    triggerPanicStampede(playerX, playerZ, "Innocent shopper arrested!")
                } else {
                    val bot = bots.firstOrNull { it.id == action.targetId } ?: return
                    bot.state = ActorState.CARRIED
                    playerCarryingBotId = bot.id
                    bot.lastBubble = "Put me down!!"
                    bot.bubbleTimer = 4f
                    audio?.playArrestCatch()
                    statusFeed = "Picked up ${bot.name}! Carry them to the fixed Jail cell & THROW!"
                }
            }
            ContextActionType.THROW_JAIL -> {
                val bot = bots.firstOrNull { it.id == playerCarryingBotId } ?: return
                playerCarryingBotId = ""
                playerThrowAnimTimer = 0.7f
                playerBodyYaw = atan2(-(MallWorld.JAIL_X - playerX), -(MallWorld.JAIL_Z - playerZ))
                bot.state = ActorState.THROWN
                botTossArcs[bot.id] = TossArc(
                    startX = playerX,
                    startY = 2.45f,
                    startZ = playerZ,
                    endX = MallWorld.JAIL_X + (Random.nextFloat() - 0.5f) * 2.5f,
                    endZ = MallWorld.JAIL_Z + (Random.nextFloat() - 0.5f) * 2.5f
                )
                arrestsByPlayer += 1
                triggerEmote(PlayerEmote.SALUTE)
                audio?.playArrestCatch()
                statusFeed = "Threw ${bot.name} into Jail! ($arrestsByPlayer jailed)"
            }
            ContextActionType.RESCUE -> {
                val bot = bots.firstOrNull { it.id == action.targetId } ?: return
                bot.state = ActorState.ROAMING
                bot.x = -12f
                bot.z = 22f
                bot.emote = PlayerEmote.WAVE
                bot.emoteTimer = 3f
                audio?.playJailbreakEscape()
                statusFeed = "Rescued ${bot.name} from the Jail cell."
            }
            ContextActionType.EXTRACT -> {
                escapedByPlayer = true
                playerState = ActorState.ESCAPED
                finishMatch("BOOTLEGGERS", "Clean extraction with $$${totalLootValue / 1000}K loot!")
            }
            ContextActionType.NONE -> Unit
        }
    }

    fun tapUnlockSweetSpot() {
        val lock = unlockState ?: return
        val vault = vaults.firstOrNull { it.spot.id == lock.vaultId } ?: run {
            unlockState = null
            return
        }
        val twoPi = 2f * PI.toFloat()
        val end = lock.targetStart + lock.targetWidth
        val a = lock.needleAngle
        val hit = if (end <= twoPi) {
            a in lock.targetStart..end
        } else {
            a >= lock.targetStart || a <= (end - twoPi)
        }
        if (hit) {
            lock.ringsCleared += 1
            audio?.playLockpickClick(true)
            if (lock.ringsCleared >= lock.ringsTotal) {
                unlockState = null
                completeSteal(vault)
            } else {
                lock.targetStart = Random.nextFloat() * 4.8f
                lock.speed += 0.55f
            }
        } else {
            // Missed timing ring -> silent alarm ping straight to Guards!
            audio?.playLockpickClick(false)
            vault.alarmTriggered = true
            alarmActiveTimer = 10f
            alarmX = vault.spot.x
            alarmZ = vault.spot.z
            onAlarmTriggered?.invoke(true, alarmX, alarmZ)
            for (bot in bots) {
                if (bot.isCop) {
                    bot.goalX = alarmX
                    bot.goalZ = alarmZ
                    bot.investigateTimer = 11f
                    bot.lastBubble = "Alarm tripped!"
                    bot.bubbleTimer = 3f
                }
            }
            statusFeed = "ALARM TRIPPED at ${vault.spot.label}! Guards incoming!"
            unlockState = null
        }
    }

    fun cancelUnlock() {
        unlockState = null
    }

    fun getBotRenderY(bot: SimBot): Float {
        if (bot.state == ActorState.CARRIED) {
            val phase = if (playerCarryingBotId == bot.id) walkBobPhase else {
                bots.firstOrNull { it.carryingBotId == bot.id }?.walkPhase ?: animPhaseFallback(bot.id)
            }
            return 2.45f + sin(phase * 2f) * 0.06f
        }
        val arc = botTossArcs[bot.id]
        if (arc != null) {
            val t = (arc.elapsed / arc.duration).coerceIn(0f, 1f)
            return arc.startY * (1f - t) + sin(t * PI.toFloat()) * 4.2f
        }
        return 0f
    }

    private fun animPhaseFallback(id: String): Float = id.hashCode().toFloat()

    private fun completeSteal(vault: SimVault) {
        vault.state = VaultState.STOLEN_EMPTY
        onVaultChanged?.invoke(vault)
        carryingVaultId = vault.spot.id
        carryingItem = vault.spot.itemType
        carryingItemId = vault.spot.itemId
        carryingItemLabel = vault.spot.label
        isBlending = false
        audio?.playVaultSteal()
        statusFeed = "Stole ${vault.spot.label}! Head to a Fitting Room."
    }

    fun submitForgery(result: ForgeryResult) {
        carryingFake = result
        fakesMadeByPlayer.add(result)
        pendingForgeryFor = null
        playerState = ActorState.ROAMING
        audio?.playSwapSuccess()
        statusFeed = "Fake ready (${result.grade}). Return to the vault."
    }

    fun toggleConcealPackage() {
        if (playerRole != MatchRole.BOOTLEGGER || carryingItem == null || playerState != ActorState.ROAMING) return
        isConcealingPackage = !isConcealingPackage
        if (isConcealingPackage) {
            isSprinting = false
            isBlending = true
        }
        audio?.playBlendToggle(isConcealingPackage)
        statusFeed = if (isConcealingPackage) {
            "Package hidden under coat! Act natural like an NPC."
        } else {
            "Package visible again."
        }
    }

    fun toggleBlend() {
        if (playerRole == MatchRole.MALL_COP || playerState == ActorState.JAILED) return
        isBlending = !isBlending
        if (isBlending) isSprinting = false
        audio?.playBlendToggle(isBlending)
        statusFeed = if (isBlending) "Blending smoothly with shoppers." else "Full speed restored."
    }

    fun jailPlayer() {
        playerState = ActorState.JAILED
        isBlending = false
        isConcealingPackage = false
        isSprinting = false
        carriedByBotId = ""
        playerTossArc = null
        playerX = MallWorld.JAIL_X
        playerZ = MallWorld.JAIL_Z
        playerY = 0f
        playerVx = 0f
        playerVz = 0f
        screenShake = 0.85f
        audio?.playArrestCatch()
        statusFeed = "Caught! Pick the lock to escape."
    }

    fun completeJailbreak() {
        playerState = ActorState.ROAMING
        playerX = -12.2f
        playerZ = 22.0f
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
        if (swapped >= 5 && playerRole == MatchRole.BOOTLEGGER && playerState == ActorState.ESCAPED) {
            finishMatch("BOOTLEGGERS", "Grand heist complete — $swapped vaults swapped!")
        } else if (timeRemaining <= 0f) {
            if (swapped >= 4) {
                finishMatch("BOOTLEGGERS", "Time up — Bootleggers swapped $swapped vaults.")
            } else {
                finishMatch("MALL_COPS", "Gallery secured — Guards defended the collection.")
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
        for (st in stashes) blips.add(RadarBlip(st.spot.x, st.spot.z, if (st.hasItem) "STASH_FULL" else "STASH"))
        blips.add(RadarBlip(MallWorld.JAIL_X, MallWorld.JAIL_Z, "JAIL"))
        blips.add(RadarBlip(MallWorld.FOUNTAIN_X, MallWorld.FOUNTAIN_Z, "FOUNTAIN"))
        for (b in bots) blips.add(RadarBlip(b.x, b.z, if (b.isCop) "COP" else "BOT_THIEF"))
        for (rh in remoteHumans.values) blips.add(RadarBlip(rh.x, rh.z, if (rh.isCop) "COP" else "TEAM"))
        for (d in decoys) blips.add(RadarBlip(d.x, d.z, "DECOY"))
        for (pg in pings) blips.add(RadarBlip(pg.x, pg.z, "PING"))
        npcs.take(30).forEach { blips.add(RadarBlip(it.x, it.z, "NPC")) }

        val canCopy = playerRole == MatchRole.BOOTLEGGER &&
            npcs.any { it.panicTimer <= 0f && hypot(it.x - playerX, it.z - playerZ) < 4.5f }
        val bucks = (if (playerWon) 360 else 160) + (swapsByPlayer * 110) + (jailbreaksByPlayer * 80) + (arrestsByPlayer * 120)
        val rpDelta = (if (playerWon) 50 else 12) + (swapsByPlayer * 15) + (arrestsByPlayer * 20)
        val carriedBotName = bots.firstOrNull { it.id == playerCarryingBotId }?.name.orEmpty()
        val carrierBotName = bots.firstOrNull { it.id == carriedByBotId }?.name.orEmpty()

        return MatchHudState(
            running = !matchFinished,
            timeRemainingSec = timeRemaining.toInt(),
            role = playerRole,
            strikes = strikes,
            swappedCount = swapped,
            totalVaults = vaults.size,
            playerState = playerState,
            isBlending = isBlending,
            isDisguised = isDisguised,
            canCopyDisguise = canCopy,
            isSprinting = isSprinting,
            isCrouching = isCrouching,
            isGrounded = playerGrounded,
            suspicionPercent = maxPlayerSuspicion.toInt().coerceIn(0, 100),
            decoyCooldownSec = decoyCooldown.toInt(),
            flareCooldownSec = flareCooldown.toInt(),
            flashBlindAlpha = flashBlindAlpha,
            carryingItem = carryingItem,
            carryingItemLabel = carryingItemLabel,
            carryingFake = carryingFake != null,
            isConcealingPackage = isConcealingPackage,
            playerCarryingName = carriedBotName,
            isBeingCarried = playerState == ActorState.CARRIED,
            carriedByName = carrierBotName,
            isThrownToJail = playerState == ActorState.THROWN,
            activeStashCount = stashes.count { it.hasItem },
            activeEvent = activeEvent,
            panicActive = panicTimer > 0f,
            sirenFlash = sirenFlash,
            activeAlarmX = if (alarmActiveTimer > 0f) alarmX else null,
            activeAlarmZ = if (alarmActiveTimer > 0f) alarmZ else null,
            activeEmote = activeEmote,
            contextAction = lastContext,
            unlockState = unlockState?.copy(),
            statusFeed = statusFeed,
            activeCallout = activeCallout,
            calloutTimer = calloutTimer,
            playerX = playerX,
            playerZ = playerZ,
            playerYaw = playerYaw,
            noiseRadius = if (isSprinting) 11f else if (isBlending || isConcealingPackage) 1.5f else 4.5f,
            radarBlips = blips,
            worldMarkers = worldMarkers,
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
            totalLootValue = totalLootValue,
            earnedBucks = bucks,
            rpDelta = rpDelta,
            fakesMade = fakesMadeByPlayer.toList()
        )
    }
}
