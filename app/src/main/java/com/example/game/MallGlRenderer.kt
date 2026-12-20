package com.example.game

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import com.example.data.ItemRarity
import com.example.data.MatchRole
import com.example.data.PlayerEmote
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class MallGlRenderer(
    val simulation: GameSimulation,
    private val onHudUpdate: (MatchHudState) -> Unit
) : GLSurfaceView.Renderer {

    private var colorProgram = 0
    private var texProgram = 0

    private var cPos = 0
    private var cNorm = 0
    private var cMvp = 0
    private var cModel = 0
    private var cColor = 0
    private var cFogColor = 0
    private var cLightDir = 0
    private var cUnlit = 0

    private var tPos = 0
    private var tUv = 0
    private var tMvp = 0
    private var tTex = 0
    private var tAlpha = 0
    private var tFogColor = 0

    private lateinit var cubeBuf: FloatBuffer
    private lateinit var texQuadBuf: FloatBuffer
    private lateinit var floorBuf: FloatBuffer

    private var floorTexId = 0
    private val vaultFakeTexIds = mutableMapOf<String, Int>()

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    private val matrixStack = Array(12) { FloatArray(16) }
    private var stackTop = -1
    private val curMat = FloatArray(16)
    private val tempMat = FloatArray(16)

    private var lastFrameNs = 0L
    private var animTime = 0f
    private var camWorldX = 0f
    private var camWorldY = 3.2f
    private var camWorldZ = 32f

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        colorProgram = linkProgram(COLOR_VERT, COLOR_FRAG)
        cPos = GLES20.glGetAttribLocation(colorProgram, "aPos")
        cNorm = GLES20.glGetAttribLocation(colorProgram, "aNorm")
        cMvp = GLES20.glGetUniformLocation(colorProgram, "uMvp")
        cModel = GLES20.glGetUniformLocation(colorProgram, "uModel")
        cColor = GLES20.glGetUniformLocation(colorProgram, "uColor")
        cFogColor = GLES20.glGetUniformLocation(colorProgram, "uFogColor")
        cLightDir = GLES20.glGetUniformLocation(colorProgram, "uLightDir")
        cUnlit = GLES20.glGetUniformLocation(colorProgram, "uUnlit")

        texProgram = linkProgram(TEX_VERT, TEX_FRAG)
        tPos = GLES20.glGetAttribLocation(texProgram, "aPos")
        tUv = GLES20.glGetAttribLocation(texProgram, "aUv")
        tMvp = GLES20.glGetUniformLocation(texProgram, "uMvp")
        tTex = GLES20.glGetUniformLocation(texProgram, "uTex")
        tAlpha = GLES20.glGetUniformLocation(texProgram, "uAlpha")
        tFogColor = GLES20.glGetUniformLocation(texProgram, "uFogColor")

        cubeBuf = buildUnitCubeBuffer()
        texQuadBuf = buildTexturedQuadBuffer()
        floorBuf = buildFloorBuffer(MallWorld.HALF_SIZE)

        floorTexId = createMarbleFloorTexture()
        vaultFakeTexIds.clear()
        lastFrameNs = System.nanoTime()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        val aspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
        Matrix.perspectiveM(projMatrix, 0, 56f, aspect, 0.2f, 115f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = ((now - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
        lastFrameNs = now
        animTime += dt

        val emitHud = simulation.step(dt)
        if (emitHud) onHudUpdate(simulation.snapshotHud())

        for (v in simulation.vaults) {
            if (v.textureDirty && v.fakeBitmap != null) {
                val old = vaultFakeTexIds[v.spot.id] ?: 0
                if (old != 0) GLES20.glDeleteTextures(1, intArrayOf(old), 0)
                vaultFakeTexIds[v.spot.id] = uploadBitmapTexture(v.fakeBitmap!!)
                v.textureDirty = false
            }
        }

        val isLockdown = simulation.activeEvent == MallEvent.LOCKDOWN
        val sirenPulse = if (simulation.sirenFlash > 0f) {
            (sin(animTime * 15f) * 0.5f + 0.5f) * simulation.sirenFlash
        } else 0f

        val fogR = if (sirenPulse > 0.12f) 0.56f * sirenPulse + 0.20f else if (isLockdown) 0.28f else 0.78f
        val fogG = if (sirenPulse > 0.12f) 0.14f else if (isLockdown) 0.20f else 0.84f
        val fogB = if (sirenPulse > 0.12f) 0.44f * (1f - sirenPulse) + 0.24f else if (isLockdown) 0.30f else 0.88f

        GLES20.glClearColor(fogR, fogG, fogB, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        // Smooth wall-colliding 3rd-person chase camera
        val pitch = simulation.playerPitch.coerceIn(-0.08f, 0.72f)
        val yaw = simulation.playerYaw
        val targetX = simulation.playerX
        val targetY = simulation.playerY + (if (simulation.playerRole == MatchRole.MALL_COP) 1.62f else 1.40f)
        val targetZ = simulation.playerZ

        val cosP = cos(pitch)
        val dirX = sin(yaw) * cosP
        val dirY = sin(pitch)
        val dirZ = cos(yaw) * cosP

        val desiredDist = when {
            simulation.isSprinting -> 5.6f
            simulation.isCrouching -> 4.2f
            else -> 5.1f
        }
        val horizLen = hypot(dirX, dirZ).coerceAtLeast(0.001f)
        val wallDist = MallWorld.raycastWallDistance(
            targetX, targetZ, dirX / horizLen, dirZ / horizLen, desiredDist * horizLen, margin = 0.55f
        ) / horizLen
        val targetCamDist = wallDist.coerceIn(1.75f, desiredDist)
        simulation.currentCamDist += (targetCamDist - simulation.currentCamDist) * (1f - kotlin.math.exp(-10f * dt))

        val shakeX = if (simulation.screenShake > 0f) sin(animTime * 54f) * 0.08f * simulation.screenShake else 0f
        val shakeY = if (simulation.screenShake > 0f) cos(animTime * 46f) * 0.05f * simulation.screenShake else 0f

        camWorldX = targetX + dirX * simulation.currentCamDist + shakeX
        camWorldY = (targetY + dirY * simulation.currentCamDist + shakeY).coerceIn(0.65f, MallWorld.WALL_HEIGHT - 0.55f)
        camWorldZ = targetZ + dirZ * simulation.currentCamDist

        Matrix.setLookAtM(
            viewMatrix, 0,
            camWorldX, camWorldY, camWorldZ,
            targetX - sin(yaw) * 0.9f, targetY + 0.14f, targetZ - cos(yaw) * 0.9f,
            0f, 1f, 0f
        )
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        // 1. Luxury Marble Floor
        drawFloor(fogR, fogG, fogB)

        // 2. Solid Lit Pass
        GLES20.glUseProgram(colorProgram)
        GLES20.glUniform3f(cFogColor, fogR, fogG, fogB)
        GLES20.glUniform3f(cLightDir, 0.44f, 0.85f, 0.30f)
        bindCubeAttributes()

        // Gallery skylights & ceiling beams (North Courtyard left open-air bright sky!)
        drawBox(0f, MallWorld.WALL_HEIGHT + 0.35f, 10f, MallWorld.HALF_SIZE * 2f, 0.38f, 52f, 0.90f, 0.93f, 0.97f, 1f, unlit = true)
        drawBox(0f, MallWorld.WALL_HEIGHT + 0.05f, 0f, 7.5f, 0.1f, 34f, 0.98f, 0.99f, 1.0f, 1f, unlit = true)
        for (gx in listOf(-24f, -12f, 0f, 12f, 24f)) {
            drawBox(gx, MallWorld.WALL_HEIGHT - 0.15f, 10f, 0.65f, 0.35f, 52f, 0.18f, 0.22f, 0.30f, 1f, unlit = false)
        }

        // Gallery runner carpets
        for (c in MallWorld.carpets) {
            drawBox(c.x, 0.012f, c.z, c.w, 0.024f, c.d, c.colorRgb[0], c.colorRgb[1], c.colorRgb[2], 1f, unlit = false)
            drawBox(c.x, 0.016f, c.z, c.w - 0.38f, 0.024f, c.d - 0.38f, c.colorRgb[0] * 1.15f, c.colorRgb[1] * 1.15f, c.colorRgb[2] * 1.15f, 1f, unlit = false)
        }

        // Walls
        for (w in MallWorld.walls) {
            if (w.isGlass) continue
            val cx = (w.minX + w.maxX) * 0.5f
            val cz = (w.minZ + w.maxZ) * 0.5f
            drawBox(cx, w.height * 0.5f, cz, w.maxX - w.minX, w.height, w.maxZ - w.minZ, w.colorRgb[0], w.colorRgb[1], w.colorRgb[2], 1f, unlit = false)
            drawBox(cx, 0.12f, cz, (w.maxX - w.minX) + 0.04f, 0.24f, (w.maxZ - w.minZ) + 0.04f, 0.14f, 0.17f, 0.24f, 1f, unlit = false)
        }

        // Wing Signs
        for (sign in MallWorld.neonSigns) {
            val sx = if (sign.facingAxisZ) sign.width else 0.22f
            val sz = if (sign.facingAxisZ) 0.22f else sign.width
            drawBox(sign.x, sign.y, sign.z, sx, sign.height, sz, sign.colorRgb[0], sign.colorRgb[1], sign.colorRgb[2], 1f, unlit = true)
        }

        // Central Multi-Tier Marble Water Fountain
        drawFountain()

        // Lush Botanical Flower Beds
        drawFlowerBeds()

        // Potted Ficus & Tall Courtyard Cypress Trees
        drawTrees()

        // Classical Marble & Gold Statues
        drawStatues()

        // Gallery Park Benches
        drawBenches()

        // Velvet Stanchions around Legendary cases
        drawStanchions()

        // Exit Gate Arches with Towering Emerald Beacons (4 sides: N, S, W, E)
        val exitPulse = 0.72f + 0.28f * sin(animTime * 4f)
        for (gate in MallWorld.exitGates) {
            val er = if (isLockdown) 1.0f else 0.14f
            val eg = if (isLockdown) 0.76f else 0.94f
            val eb = if (isLockdown) 0.24f else 0.62f
            val yawDeg = if (gate.facingAxisZ) 0f else 90f
            push()
            Matrix.setIdentityM(curMat, 0)
            Matrix.translateM(curMat, 0, gate.x, 0f, gate.z)
            Matrix.rotateM(curMat, 0, yawDeg, 0f, 1f, 0f)
            // Floor threshold mat + towering translucent doorway energy curtain
            drawLocalBox(0f, 0.03f, 0f, 6.2f, 0.06f, 2.2f, er, eg, eb, 0.52f, unlit = true)
            drawLocalBox(0f, 2.4f, 0f, 5.6f, 4.8f, 0.34f, er * exitPulse, eg * exitPulse, eb * exitPulse, 0.42f, unlit = true)
            // Left / right glowing pillars + top header
            drawLocalBox(-2.9f, 2.7f, 0f, 0.46f, 5.4f, 0.56f, er, eg, eb, 1f, unlit = true)
            drawLocalBox(2.9f, 2.7f, 0f, 0.46f, 5.4f, 0.56f, er, eg, eb, 1f, unlit = true)
            drawLocalBox(0f, 5.05f, 0f, 6.4f, 0.58f, 0.68f, 0.09f, 0.12f, 0.18f, 1f, unlit = false)
            drawLocalBox(0f, 5.08f, 0.38f, 3.8f, 0.34f, 0.12f, er, eg, eb, 1f, unlit = true)
            drawLocalBox(0f, 5.08f, -0.38f, 3.8f, 0.34f, 0.12f, er, eg, eb, 1f, unlit = true)
            // Tall light beacon spire reaching upward so Exits are unmistakable from far away
            drawLocalBox(0f, 7.6f, 0f, 0.48f, 5.2f, 0.48f, er, eg, eb, 0.42f * exitPulse, unlit = true)
            pop()
        }

        // Fixed Security Jail Cell Details (floor slab, bench, hazard stripe, header beacon)
        drawJailCellDetails()

        // Hidden Stash Spot Crates/Markers
        drawStashSpots()

        // Fitting Rooms
        for (fit in MallWorld.fittingRooms) {
            drawBox(fit.x, 0.03f, fit.z, 2.4f, 0.05f, 2.4f, fit.colorRgb[0], fit.colorRgb[1], fit.colorRgb[2], 0.55f, unlit = true)
            drawBox(fit.x, 1.7f, fit.z + 1.1f, 2.1f, 2.6f, 0.12f, fit.colorRgb[0], fit.colorRgb[1], fit.colorRgb[2], 0.44f, unlit = true)
        }

        // 14 Tiered Luxury Display Pedestals & Floating Artifacts
        for (v in simulation.vaults) {
            val p = v.spot
            drawBox(p.x, 0.62f, p.z, 1.54f, 1.24f, 1.54f, 0.14f, 0.17f, 0.23f, 1f, unlit = false)
            drawBox(p.x, 0.06f, p.z, 1.68f, 0.12f, 1.68f, 0.10f, 0.12f, 0.17f, 1f, unlit = false)
            val trimR = if (v.state == VaultState.EXPOSED || v.alarmTriggered) 1f else if (v.state == VaultState.SWAPPED) 0.17f else p.accentRgb[0]
            val trimG = if (v.state == VaultState.EXPOSED || v.alarmTriggered) 0.26f else if (v.state == VaultState.SWAPPED) 0.90f else p.accentRgb[1]
            val trimB = if (v.state == VaultState.EXPOSED || v.alarmTriggered) 0.34f else if (v.state == VaultState.SWAPPED) 0.65f else p.accentRgb[2]
            drawBox(p.x, 1.27f, p.z, 1.62f, 0.08f, 1.62f, trimR, trimG, trimB, 1f, unlit = true)

            if (v.state == VaultState.REAL) {
                val floatY = 1.94f + sin(animTime * 2.5f + p.x) * 0.11f
                drawBoxRotated(p.x, floatY, p.z, animTime * 50f, 0.62f, 0.42f, 0.42f, p.accentRgb[0], p.accentRgb[1], p.accentRgb[2], 1f, unlit = false)
                drawBoxRotated(p.x, floatY - 0.20f, p.z, animTime * 50f, 0.72f, 0.10f, 0.48f, 0.96f, 0.97f, 0.99f, 1f, unlit = false)
                // Subtle laser alarm trim on Epic / Legendary pedestals
                if (p.rarity == ItemRarity.LEGENDARY || p.rarity == ItemRarity.EPIC) {
                    val pulse = 0.55f + 0.45f * sin(animTime * 6f)
                    val lr = if (p.rarity == ItemRarity.LEGENDARY) 1f else 0.74f
                    val lg = if (p.rarity == ItemRarity.LEGENDARY) 0.32f * pulse else 0.42f
                    val lb = if (p.rarity == ItemRarity.LEGENDARY) 0.42f else 1f
                    drawBox(p.x, 1.98f, p.z + 0.76f, 1.48f, 0.03f, 0.03f, lr, lg, lb, 0.9f, unlit = true)
                    drawBox(p.x, 1.98f, p.z - 0.76f, 1.48f, 0.03f, 0.03f, lr, lg, lb, 0.9f, unlit = true)
                }
            }
        }

        // Decoy Distraction Gadgets & Camera Flash Flare Bursts
        for (d in simulation.decoys) {
            val pulse = 0.6f + 0.9f * ((animTime * 2.2f) % 1f)
            drawBox(d.x, 0.14f, d.z, 0.36f, 0.22f, 0.36f, 1f, 0.71f, 0.28f, 1f, unlit = true)
            drawBox(d.x, 0.04f, d.z, 1.2f * pulse, 0.03f, 1.2f * pulse, 1f, 0.71f, 0.28f, 0.42f, unlit = true)
        }
        for (f in simulation.flares) {
            val sz = 1.6f + (1.4f - f.timeLeft) * 5.0f
            drawBox(f.x, 1.2f, f.z, sz, sz, sz, 1f, 0.98f, 0.90f, (f.timeLeft * 0.45f).coerceIn(0f, 0.65f), unlit = true)
        }
        // Tactical Team Ping Light Beams
        for (pg in simulation.pings) {
            val pr = if (pg.isGuardTeam) 0.30f else 0.17f
            val pgCol = if (pg.isGuardTeam) 0.64f else 0.90f
            val pb = if (pg.isGuardTeam) 1.0f else 0.65f
            val pulse = 0.8f + 0.2f * sin(animTime * 8f)
            drawBox(pg.x, 3.2f, pg.z, 0.26f * pulse, 6.4f, 0.26f * pulse, pr, pgCol, pb, 0.38f, unlit = true)
            drawBox(pg.x, 0.08f, pg.z, 1.3f * pulse, 0.05f, 1.3f * pulse, pr, pgCol, pb, 0.62f, unlit = true)
        }

        // Articulated Shopper NPCs
        for (npc in simulation.npcs) {
            if (hypot(npc.x - camWorldX, npc.z - camWorldZ) > 48f) continue
            drawArticulatedHuman(
                x = npc.x, y = if (npc.isSitting) -0.22f else 0f, z = npc.z,
                yawRad = npc.yaw, walkPhase = npc.walkPhase, speedNorm = if (npc.isSitting) 0f else npc.speedNorm,
                leanRad = npc.speedNorm * 0.09f, turnTiltRad = 0f, squash = if (npc.isSitting) 0.16f else 0f,
                heightScale = npc.heightScale, skinRgb = npc.skinRgb, hairRgb = npc.hairRgb,
                shirtRgb = npc.hoodieRgb, pantsRgb = npc.pantsRgb, shoeRgb = npc.shoeRgb,
                hasBag = npc.hasBag, bagRgb = npc.bagRgb, isCop = false,
                isBlending = npc.behavior == NpcBehavior.SELFIE || npc.behavior == NpcBehavior.ADMIRING_EXHIBIT,
                hasPhoneFlash = npc.isFlashing, carryingLoot = false, carryingFake = false,
                hatId = "hat_none", emote = PlayerEmote.NONE, isPlayer = false, isGrounded = true,
                isCarryingOverhead = false, isCarriedPose = false, isTumbling = false
            )
        }

        // Articulated Bots (supports overhead Guard carry & parabolic Jail throw!)
        for (bot in simulation.bots) {
            if (bot.state == ActorState.ESCAPED) continue
            val botY = simulation.getBotRenderY(bot)
            val botCarrying = bot.carryingPlayer || bot.carryingBotId.isNotEmpty()
            drawArticulatedHuman(
                x = bot.x, y = botY, z = bot.z, yawRad = bot.yaw, walkPhase = bot.walkPhase,
                speedNorm = bot.speedNorm, leanRad = bot.speedNorm * 0.12f, turnTiltRad = 0f, squash = 0f,
                heightScale = if (bot.isCop) 1.03f else 1.0f, skinRgb = bot.skinRgb, hairRgb = bot.hairRgb,
                shirtRgb = bot.outfitRgb, pantsRgb = if (bot.isCop) COP_PANTS else DARK_JEANS,
                shoeRgb = if (bot.isCop) BOOT_BLACK else WHITE_SNEAKER,
                hasBag = bot.carryingRealType != null && !bot.carryingFake, bagRgb = GOLD_LOOT,
                isCop = bot.isCop, isBlending = false, hasPhoneFlash = bot.stunTimer > 0f,
                carryingLoot = bot.carryingRealType != null && !bot.carryingFake, carryingFake = bot.carryingFake,
                hatId = bot.hatId, emote = bot.emote, isPlayer = false, isGrounded = botY < 0.1f,
                isCarryingOverhead = botCarrying || bot.throwAnimTimer > 0f,
                isCarriedPose = bot.state == ActorState.CARRIED,
                isTumbling = bot.state == ActorState.THROWN
            )
        }

        // Live Remote Real Human Players (with their disguise, hats, carried loot & emotes!)
        for (rh in simulation.remoteHumans.values) {
            if (rh.state == ActorState.ESCAPED) continue
            drawArticulatedHuman(
                x = rh.x, y = 0f, z = rh.z, yawRad = rh.yaw, walkPhase = rh.walkPhase,
                speedNorm = rh.speedNorm, leanRad = rh.speedNorm * 0.12f, turnTiltRad = 0f, squash = 0f,
                heightScale = if (rh.isCop) 1.03f else 1.01f, skinRgb = PLAYER_SKIN, hairRgb = PLAYER_HAIR,
                shirtRgb = rh.outfitRgb, pantsRgb = if (rh.isCop) COP_PANTS else DARK_JEANS,
                shoeRgb = if (rh.isCop) BOOT_BLACK else MINT_SNEAKER,
                hasBag = false, bagRgb = GOLD_LOOT, isCop = rh.isCop,
                isBlending = rh.state == ActorState.BLENDING, hasPhoneFlash = rh.emote == PlayerEmote.SELFIE,
                carryingLoot = rh.carryingLoot, carryingFake = rh.carryingFake,
                hatId = rh.hatId, emote = rh.emote, isPlayer = false, isGrounded = true,
                isCarryingOverhead = false, isCarriedPose = rh.state == ActorState.CARRIED,
                isTumbling = rh.state == ActorState.THROWN
            )
        }

        // Local Player articulated 3rd-person human (with copied disguise, concealed package, carry/throw!)
        if (simulation.playerState != ActorState.ESCAPED) {
            val showLoot = simulation.carryingItem != null && simulation.carryingFake == null && !simulation.isConcealingPackage
            val showFake = simulation.carryingFake != null && !simulation.isConcealingPackage
            drawArticulatedHuman(
                x = simulation.playerX, y = simulation.playerY, z = simulation.playerZ,
                yawRad = simulation.playerBodyYaw, walkPhase = simulation.walkBobPhase,
                speedNorm = simulation.playerSpeedNorm, leanRad = simulation.playerLean,
                turnTiltRad = simulation.playerTurnTilt, squash = simulation.landingSquash,
                heightScale = if (simulation.isCrouching) 0.86f else 1.02f,
                skinRgb = simulation.copiedSkinRgb ?: PLAYER_SKIN,
                hairRgb = simulation.copiedHairRgb ?: PLAYER_HAIR,
                shirtRgb = simulation.playerOutfitRgb,
                pantsRgb = simulation.copiedPantsRgb ?: (if (simulation.playerRole == MatchRole.MALL_COP) COP_PANTS else DARK_JEANS),
                shoeRgb = simulation.copiedShoeRgb ?: (if (simulation.playerRole == MatchRole.MALL_COP) BOOT_BLACK else MINT_SNEAKER),
                hasBag = simulation.isDisguised, bagRgb = GOLD_LOOT,
                isCop = simulation.playerRole == MatchRole.MALL_COP,
                isBlending = simulation.isBlending || simulation.isConcealingPackage,
                hasPhoneFlash = simulation.activeEmote == PlayerEmote.SELFIE || ((simulation.isBlending || simulation.isConcealingPackage) && sin(animTime * 4f) > 0.88f),
                carryingLoot = showLoot,
                carryingFake = showFake,
                hatId = if (simulation.playerRole == MatchRole.MALL_COP && simulation.playerHat == "hat_none") "hat_siren" else simulation.playerHat,
                emote = simulation.activeEmote,
                isPlayer = true,
                isGrounded = simulation.playerGrounded && simulation.playerState != ActorState.CARRIED && simulation.playerState != ActorState.THROWN,
                isCarryingOverhead = simulation.playerCarryingBotId.isNotEmpty() || simulation.playerThrowAnimTimer > 0f,
                isCarriedPose = simulation.playerState == ActorState.CARRIED,
                isTumbling = simulation.playerState == ActorState.THROWN
            )
        }

        // Translucent Glass Walls & Display Cases
        for (w in MallWorld.walls) {
            if (!w.isGlass) continue
            val cx = (w.minX + w.maxX) * 0.5f
            val cz = (w.minZ + w.maxZ) * 0.5f
            drawBox(cx, w.height * 0.5f, cz, w.maxX - w.minX, w.height, w.maxZ - w.minZ, 0.56f, 0.86f, 0.96f, 0.22f, unlit = true)
        }
        for (v in simulation.vaults) {
            val p = v.spot
            drawBox(p.x, 1.98f, p.z, 1.48f, 1.38f, 1.48f, 0.72f, 0.92f, 1.0f, 0.16f, unlit = true)
        }

        // Live Bootleg Billboards
        GLES20.glUseProgram(texProgram)
        GLES20.glUniform3f(tFogColor, fogR, fogG, fogB)
        for (v in simulation.vaults) {
            val texId = vaultFakeTexIds[v.spot.id] ?: continue
            if (v.state == VaultState.SWAPPED || v.state == VaultState.EXPOSED) {
                val p = v.spot
                val faceYawDeg = Math.toDegrees(atan2((camWorldX - p.x).toDouble(), (camWorldZ - p.z).toDouble())).toFloat()
                drawTexturedBillboard(p.x, 1.98f + sin(animTime * 2.1f) * 0.07f, p.z, faceYawDeg, 1.08f, texId, 1f)
            }
        }

        // Update 3D-to-2D projected screen-space waypoints (Exits, Jail, Fit, Stash, Emote bubbles!)
        computeWorldMarkers()
    }

    private fun drawJailCellDetails() {
        // Concrete dark floor slab inside the fixed Jail cell
        drawBox(MallWorld.JAIL_X, 0.025f, MallWorld.JAIL_Z, 10.2f, 0.05f, 10.2f, 0.16f, 0.18f, 0.22f, 1f, false)
        // Prisoner wooden bench
        drawBox(-24.2f, 0.42f, 29.8f, 1.2f, 0.14f, 3.6f, 0.48f, 0.34f, 0.20f, 1f, false)
        drawBox(-24.2f, 0.20f, 29.8f, 0.9f, 0.38f, 3.2f, 0.14f, 0.16f, 0.20f, 1f, false)
        // Hazard yellow/red caution stripe & drop-zone glow outside Jail door
        val isCarrying = simulation.playerCarryingBotId.isNotEmpty()
        val pulse = 0.6f + 0.4f * sin(animTime * 7f)
        for (ix in -2..2) {
            val isYellow = ix % 2 == 0
            drawBox(MallWorld.JAIL_DOOR_X + ix * 1.4f, 0.03f, 21.4f, 1.2f, 0.05f, 0.55f, if (isYellow) 1f else 0.12f, if (isYellow) 0.72f else 0.13f, if (isYellow) 0.14f else 0.17f, 1f, true)
        }
        // Overhead glowing red "JAIL" sign beam above the barred gate
        drawBox(MallWorld.JAIL_DOOR_X, 5.15f, 22.2f, 5.4f, 0.62f, 0.38f, 1f * pulse, 0.20f, 0.28f, 1f, true)
        // Tall beacon when Guard carries a prisoner or a teammate is jailed
        val anyJailed = simulation.bots.any { it.state == ActorState.JAILED } || simulation.playerState == ActorState.JAILED
        if (isCarrying || anyJailed) {
            drawBox(MallWorld.JAIL_DOOR_X, 0.04f, MallWorld.JAIL_DOOR_Z, 3.8f * pulse, 0.06f, 3.8f * pulse, 1f, 0.24f, 0.32f, 0.36f, true)
            drawBox(MallWorld.JAIL_X, 6.8f, MallWorld.JAIL_Z, 0.45f, 4.8f, 0.45f, 1f, 0.24f, 0.32f, 0.42f * pulse, true)
        }
    }

    private fun drawStashSpots() {
        for (st in simulation.stashes) {
            val s = st.spot
            // Subtle wooden drop crate / planter hideaway
            drawBox(s.x, 0.22f, s.z, 0.85f, 0.44f, 0.85f, 0.34f, 0.26f, 0.18f, 1f, false)
            if (st.hasItem) {
                val pulse = 0.6f + 0.4f * sin(animTime * 5f)
                drawBox(s.x, 0.48f, s.z, 0.62f, 0.24f, 0.62f, 1f, 0.72f, 0.22f, 0.92f * pulse, true)
            } else if (simulation.playerRole == MatchRole.BOOTLEGGER && simulation.carryingItem != null) {
                drawBox(s.x, 0.48f, s.z, 0.56f, 0.06f, 0.56f, 0.17f, 0.90f, 0.65f, 0.60f, true)
            }
        }
    }

    private fun projectToScreen(wx: Float, wy: Float, wz: Float): Triple<Float, Float, Boolean> {
        val v = floatArrayOf(wx, wy, wz, 1f)
        val out = FloatArray(4)
        Matrix.multiplyMV(out, 0, vpMatrix, 0, v, 0)
        val w = out[3]
        if (w <= 0.05f) {
            // Behind camera -> mirror horizontally to bottom edge so offscreen arrow points properly
            val rx = (-out[0] / (-w).coerceAtLeast(0.1f)).coerceIn(-1f, 1f)
            return Triple(0.5f + rx * 0.44f, 0.88f, true)
        }
        val ndcX = out[0] / w
        val ndcY = out[1] / w
        val sx = 0.5f + ndcX * 0.5f
        val sy = 0.5f - ndcY * 0.5f
        val off = sx < 0.05f || sx > 0.95f || sy < 0.08f || sy > 0.90f
        return Triple(sx.coerceIn(0.06f, 0.94f), sy.coerceIn(0.11f, 0.86f), off)
    }

    private fun computeWorldMarkers() {
        val list = mutableListOf<WorldMarker>()
        val px = simulation.playerX
        val pz = simulation.playerZ

        // 1. All Exit Gates (so player NEVER loses track of exits!)
        val showAllExits = simulation.playerRole == MatchRole.BOOTLEGGER
        if (showAllExits) {
            for (g in MallWorld.exitGates) {
                val dist = hypot(g.x - px, g.z - pz).toInt()
                val (sx, sy, off) = projectToScreen(g.x, 4.6f, g.z)
                list.add(WorldMarker(g.id, "EXIT", "EXIT", sx, sy, dist, off))
            }
        }

        // 2. Fixed Jail Cell beacon
        val carryingPrisoner = simulation.playerCarryingBotId.isNotEmpty()
        val anyJailed = simulation.bots.any { it.state == ActorState.JAILED } || simulation.playerState == ActorState.JAILED
        if (carryingPrisoner || anyJailed || simulation.playerRole == MatchRole.MALL_COP) {
            val dist = hypot(MallWorld.JAIL_DOOR_X - px, MallWorld.JAIL_DOOR_Z - pz).toInt()
            val (sx, sy, off) = projectToScreen(MallWorld.JAIL_DOOR_X, 5.2f, MallWorld.JAIL_DOOR_Z)
            list.add(WorldMarker("jail_cell", if (carryingPrisoner) "THROW HERE" else "JAIL", "JAIL", sx, sy, dist, off))
        }

        // 3. Nearest Fitting Room when Thief carries un-forged loot
        if (simulation.playerRole == MatchRole.BOOTLEGGER && simulation.carryingItem != null && simulation.carryingFake == null) {
            val nearestFit = MallWorld.fittingRooms.minByOrNull { hypot(it.x - px, it.z - pz) }
            if (nearestFit != null) {
                val dist = hypot(nearestFit.x - px, nearestFit.z - pz).toInt()
                val (sx, sy, off) = projectToScreen(nearestFit.x, 3.0f, nearestFit.z)
                list.add(WorldMarker(nearestFit.id, "FITTING ROOM", "FIT", sx, sy, dist, off))
            }
        }

        // 4. Nearby Stash Spots (empty when holding loot, full anytime!)
        for (st in simulation.stashes) {
            val distF = hypot(st.spot.x - px, st.spot.z - pz)
            if ((st.hasItem && distF < 18f) || (simulation.playerRole == MatchRole.BOOTLEGGER && simulation.carryingItem != null && distF < 12f)) {
                val (sx, sy, off) = projectToScreen(st.spot.x, 1.4f, st.spot.z)
                if (!off) {
                    list.add(WorldMarker(st.spot.id, if (st.hasItem) "STASHED" else "STASH", "STASH", sx, sy, distF.toInt(), false))
                }
            }
        }

        // 5. Overhead Emote & Speech Bubbles (Local Player, Remote Humans, Bots)
        if (simulation.activeEmote != PlayerEmote.NONE) {
            val (sx, sy, off) = projectToScreen(simulation.playerX, simulation.playerY + 2.45f, simulation.playerZ)
            if (!off) {
                list.add(WorldMarker("em_player", "${simulation.activeEmote.emoji} ${simulation.activeEmote.label}", "EMOTE", sx, sy, 0, false))
            }
        }
        for (bot in simulation.bots) {
            if (bot.state == ActorState.ESCAPED) continue
            val bubble = when {
                bot.emote != PlayerEmote.NONE -> "${bot.emote.emoji} ${bot.emote.label}"
                bot.bubbleTimer > 0f && bot.lastBubble.isNotBlank() -> bot.lastBubble
                else -> continue
            }
            val dist = hypot(bot.x - px, bot.z - pz)
            if (dist < 24f) {
                val (sx, sy, off) = projectToScreen(bot.x, simulation.getBotRenderY(bot) + 2.4f, bot.z)
                if (!off) list.add(WorldMarker("em_${bot.id}", bubble, "BUBBLE", sx, sy, dist.toInt(), false))
            }
        }
        for (rh in simulation.remoteHumans.values) {
            val bubble = when {
                rh.emote != PlayerEmote.NONE -> "${rh.emote.emoji} ${rh.displayName}"
                rh.bubbleTimer > 0f && rh.lastCallout.isNotBlank() -> rh.lastCallout
                else -> continue
            }
            val dist = hypot(rh.x - px, rh.z - pz)
            if (dist < 30f) {
                val (sx, sy, off) = projectToScreen(rh.x, 2.4f, rh.z)
                if (!off) list.add(WorldMarker("em_${rh.userId}", bubble, "BUBBLE", sx, sy, dist.toInt(), false))
            }
        }

        simulation.worldMarkers = list
    }

    private fun drawFountain() {
        val fx = MallWorld.FOUNTAIN_X
        val fz = MallWorld.FOUNTAIN_Z
        // Outer marble basin rim
        drawBox(fx, 0.40f, fz, 5.8f, 0.80f, 5.8f, 0.91f, 0.89f, 0.85f, 1f, false)
        drawBox(fx, 0.84f, fz, 6.0f, 0.14f, 6.0f, 0.95f, 0.94f, 0.91f, 1f, false)
        // Shimmering aqua water surface
        val shimmer = 0.88f + 0.12f * sin(animTime * 3.5f)
        drawBox(fx, 0.88f, fz, 5.1f, 0.08f, 5.1f, 0.22f * shimmer, 0.76f * shimmer, 0.94f, 0.86f, true)
        // Central pedestal & upper tier bowl
        drawBox(fx, 1.45f, fz, 1.25f, 1.3f, 1.25f, 0.90f, 0.88f, 0.84f, 1f, false)
        drawBox(fx, 2.15f, fz, 2.6f, 0.28f, 2.6f, 0.94f, 0.92f, 0.88f, 1f, false)
        drawBox(fx, 2.31f, fz, 2.2f, 0.06f, 2.2f, 0.28f, 0.84f, 0.98f, 0.88f, true)
        // Animated spray jet & expanding water ring
        val jetH = 1.0f + 0.28f * sin(animTime * 9f)
        drawBox(fx, 2.35f + jetH * 0.5f, fz, 0.28f, jetH, 0.28f, 0.82f, 0.96f, 1.0f, 0.72f, true)
        val ring = 1.2f + ((animTime * 1.1f) % 1f) * 3.2f
        drawBox(fx, 0.94f, fz, ring, 0.02f, ring, 0.88f, 0.98f, 1.0f, 0.34f, true)
    }

    private fun drawFlowerBeds() {
        for (fb in MallWorld.flowerBeds) {
            val near = hypot(fb.x - camWorldX, fb.z - camWorldZ) < 42f
            // Planter stone box & dark soil
            drawBox(fb.x, 0.26f, fb.z, fb.w, 0.52f, fb.d, 0.84f, 0.81f, 0.76f, 1f, false)
            drawBox(fb.x, 0.52f, fb.z, fb.w - 0.24f, 0.08f, fb.d - 0.24f, 0.24f, 0.17f, 0.12f, 1f, false)
            // Green foliage hedge cushion
            drawBox(fb.x, 0.72f, fb.z, fb.w - 0.30f, 0.38f, fb.d - 0.30f, 0.18f, 0.54f, 0.28f, 1f, false)
            if (near) {
                val cols = (fb.w / 0.72f).toInt().coerceIn(3, 7)
                val rows = (fb.d / 0.72f).toInt().coerceIn(2, 4)
                for (ix in 0 until cols) {
                    for (iz in 0 until rows) {
                        val px = fb.x - fb.w * 0.36f + ix * (fb.w * 0.72f / (cols - 1).coerceAtLeast(1))
                        val pz = fb.z - fb.d * 0.34f + iz * (fb.d * 0.68f / (rows - 1).coerceAtLeast(1))
                        val useAccent = (ix + iz) % 2 == 1
                        val c = if (useAccent) fb.accentPetalRgb else fb.primaryPetalRgb
                        val bob = if ((ix + iz) % 3 == 0) 0.08f else 0.0f
                        drawBox(px, 0.96f + bob, pz, 0.26f, 0.20f, 0.26f, c[0], c[1], c[2], 1f, true)
                    }
                }
            }
        }
    }

    private fun drawTrees() {
        for (t in MallWorld.trees) {
            // Terracotta / charcoal planter pot
            drawBox(t.x, 0.36f, t.z, 1.15f, 0.72f, 1.15f, 0.22f, 0.24f, 0.30f, 1f, false)
            // Trunk
            drawBox(t.x, 1.35f, t.z, 0.28f, 1.6f, 0.28f, 0.36f, 0.24f, 0.15f, 1f, false)
            if (t.isCypress) {
                drawBox(t.x, 2.7f, t.z, 1.35f, 1.5f, 1.35f, 0.12f, 0.42f, 0.24f, 1f, false)
                drawBox(t.x, 3.9f, t.z, 0.95f, 1.4f, 0.95f, 0.16f, 0.50f, 0.28f, 1f, false)
                drawBox(t.x, 4.9f, t.z, 0.55f, 1.0f, 0.55f, 0.20f, 0.58f, 0.32f, 1f, false)
            } else {
                drawBox(t.x, 2.65f, t.z, 1.95f, 1.25f, 1.95f, 0.18f, 0.56f, 0.30f, 1f, false)
                drawBox(t.x, 3.45f, t.z, 1.35f, 0.95f, 1.35f, 0.24f, 0.64f, 0.34f, 1f, false)
            }
        }
    }

    private fun drawStatues() {
        for (st in MallWorld.statues) {
            // Marble plinth
            drawBox(st.x, 0.70f, st.z, 1.3f, 1.4f, 1.3f, 0.88f, 0.86f, 0.82f, 1f, false)
            drawBox(st.x, 1.45f, st.z, 1.45f, 0.16f, 1.45f, 0.95f, 0.93f, 0.89f, 1f, false)
            val r = if (st.goldAccent) 0.96f else 0.92f
            val g = if (st.goldAccent) 0.78f else 0.91f
            val b = if (st.goldAccent) 0.28f else 0.89f
            // Stylized classical figure
            drawBox(st.x, 2.15f, st.z, 0.48f, 1.25f, 0.38f, r, g, b, 1f, false)
            drawBox(st.x, 2.95f, st.z, 0.32f, 0.38f, 0.32f, r, g, b, 1f, false)
        }
    }

    private fun drawBenches() {
        for (b in MallWorld.benches) {
            drawBoxRotated(b.x, 0.45f, b.z, b.yawDeg, 2.1f, 0.12f, 0.68f, 0.56f, 0.38f, 0.22f, 1f, false)
            drawBoxRotated(b.x, 0.22f, b.z, b.yawDeg, 1.8f, 0.42f, 0.52f, 0.18f, 0.20f, 0.26f, 1f, false)
        }
    }

    private fun drawStanchions() {
        for (s in MallWorld.stanchions) {
            drawBox(s.x1, 0.48f, s.z1, 0.12f, 0.96f, 0.12f, 0.96f, 0.78f, 0.24f, 1f, false)
            drawBox(s.x2, 0.48f, s.z2, 0.12f, 0.96f, 0.12f, 0.96f, 0.78f, 0.24f, 1f, false)
            val mx = (s.x1 + s.x2) * 0.5f
            val mz = (s.z1 + s.z2) * 0.5f
            val sx = abs(s.x2 - s.x1).coerceAtLeast(0.08f)
            val sz = abs(s.z2 - s.z1).coerceAtLeast(0.08f)
            drawBox(mx, 0.78f, mz, sx, 0.08f, sz, 0.72f, 0.14f, 0.22f, 1f, false)
        }
    }

    private fun drawArticulatedHuman(
        x: Float, y: Float, z: Float, yawRad: Float, walkPhase: Float, speedNorm: Float,
        leanRad: Float, turnTiltRad: Float, squash: Float, heightScale: Float,
        skinRgb: FloatArray, hairRgb: FloatArray, shirtRgb: FloatArray, pantsRgb: FloatArray,
        shoeRgb: FloatArray, hasBag: Boolean, bagRgb: FloatArray, isCop: Boolean,
        isBlending: Boolean, hasPhoneFlash: Boolean, carryingLoot: Boolean, carryingFake: Boolean,
        hatId: String, emote: PlayerEmote, isPlayer: Boolean, isGrounded: Boolean,
        isCarryingOverhead: Boolean, isCarriedPose: Boolean, isTumbling: Boolean
    ) {
        val yawDeg = Math.toDegrees(yawRad.toDouble()).toFloat()
        val shadowScale = (1f - (y * 0.24f)).coerceIn(0.45f, 1.05f) * heightScale
        val shadowAlpha = (0.34f - y * 0.12f).coerceIn(0.08f, 0.36f)
        drawBoxRotated(x, 0.015f, z, yawDeg, 0.68f * shadowScale, 0.01f, 0.56f * shadowScale, 0.04f, 0.05f, 0.09f, shadowAlpha, unlit = true)

        if (isPlayer) {
            val pulse = 0.96f + 0.06f * sin(animTime * 5f)
            val r = if (isCop) 0.30f else 0.17f
            val g = if (isCop) 0.64f else 0.90f
            val b = if (isCop) 1.0f else 0.65f
            drawBoxRotated(x, 0.025f, z, yawDeg, 0.94f * pulse, 0.016f, 0.94f * pulse, r, g, b, 0.36f, unlit = true)
            drawBoxRotated(x, 0.028f, z, yawDeg, 0.78f * pulse, 0.016f, 0.78f * pulse, 0.08f, 0.10f, 0.14f, 0.28f, unlit = true)
        }

        val moveAmp = speedNorm.coerceIn(0f, 1.15f)
        val danceBounce = if (emote == PlayerEmote.DANCE) abs(sin(animTime * 11f)) * 0.12f else 0f
        val laughBounce = if (emote == PlayerEmote.LAUGH) abs(sin(animTime * 16f)) * 0.06f else 0f
        val idleBreath = sin(walkPhase * 1.1f) * 0.014f * (1f - moveAmp.coerceAtMost(1f))
        val strideBounce = abs(sin(walkPhase)) * 0.06f * moveAmp + danceBounce + laughBounce
        val kickPhase = if (isCarriedPose) sin(animTime * 15f) * 44f else 0f
        val hipSwing = when {
            isCarriedPose -> kickPhase
            isCop -> 0f
            isGrounded -> sin(walkPhase) * 34f * moveAmp
            else -> 20f
        }
        val armSwing = if (isCop) 0f else sin(walkPhase) * 32f * moveAmp
        val copDeckHeight = if (isCop && !isCarriedPose && !isTumbling) 0.20f else 0f

        Matrix.setIdentityM(curMat, 0)
        Matrix.translateM(curMat, 0, x, y + copDeckHeight, z)
        Matrix.rotateM(curMat, 0, yawDeg, 0f, 1f, 0f)
        if (isCarriedPose) {
            // Lie horizontally above the Guard's head, wriggling!
            Matrix.rotateM(curMat, 0, 88f, 0f, 0f, 1f)
            Matrix.rotateM(curMat, 0, sin(animTime * 12f) * 14f, 1f, 0f, 0f)
        } else if (isTumbling) {
            // Spin mid-air while being hurled into Jail!
            Matrix.rotateM(curMat, 0, animTime * 420f, 1f, 0.35f, 0.5f)
        }
        Matrix.scaleM(curMat, 0, heightScale * (1f + squash * 0.55f), heightScale * (1f - squash), heightScale * (1f + squash * 0.55f))

        if (isCop) {
            push()
            drawLocalBox(0f, 0.02f, 0f, 0.74f, 0.08f, 0.44f, 0.16f, 0.19f, 0.24f, 1f, false)
            val wheelSpin = walkPhase * 90f
            for (side in floatArrayOf(-0.42f, 0.42f)) {
                push()
                Matrix.translateM(curMat, 0, side, 0f, 0f)
                Matrix.rotateM(curMat, 0, wheelSpin, 1f, 0f, 0f)
                drawLocalBox(0f, 0f, 0f, 0.11f, 0.36f, 0.36f, 0.09f, 0.10f, 0.13f, 1f, false)
                drawLocalBox(0f, 0f, 0f, 0.125f, 0.18f, 0.18f, 0.68f, 0.74f, 0.82f, 1f, false)
                pop()
            }
            push()
            Matrix.translateM(curMat, 0, 0f, 0.04f, -0.18f)
            Matrix.rotateM(curMat, 0, -10f, 1f, 0f, 0f)
            drawLocalBox(0f, 0.50f, 0f, 0.08f, 1.0f, 0.08f, 0.20f, 0.23f, 0.30f, 1f, false)
            drawLocalBox(0f, 1.0f, 0f, 0.64f, 0.06f, 0.06f, 0.14f, 0.16f, 0.21f, 1f, false)
            drawLocalBox(-0.30f, 1.0f, 0f, 0.12f, 0.075f, 0.075f, 0.30f, 0.64f, 1.0f, 1f, true)
            drawLocalBox(0.30f, 1.0f, 0f, 0.12f, 0.075f, 0.075f, 0.30f, 0.64f, 1.0f, 1f, true)
            drawLocalBox(0f, 0.90f, -0.07f, 0.24f, 0.08f, 0.06f, 0.92f, 0.97f, 1.0f, 1f, true)
            pop()
            drawLocalBox(0f, 0.50f, -2.1f, 1.4f, 0.06f, 3.4f, 0.42f, 0.80f, 1.0f, 0.16f, true)
            pop()
        }

        push()
        Matrix.translateM(curMat, 0, 0f, 0.86f + strideBounce + idleBreath, 0f)
        val emoteTwist = when (emote) {
            PlayerEmote.DANCE -> sin(animTime * 9f) * 20f
            PlayerEmote.LOOK -> sin(animTime * 5f) * 24f
            else -> 0f
        }
        Matrix.rotateM(curMat, 0, Math.toDegrees(turnTiltRad.toDouble()).toFloat() + emoteTwist, 0f, 0f, -1f)
        drawLocalBox(0f, 0.02f, 0f, 0.34f, 0.16f, 0.21f, pantsRgb[0], pantsRgb[1], pantsRgb[2], 1f, false)
        drawLocalBox(0f, 0.085f, 0f, 0.355f, 0.045f, 0.225f, 0.10f, 0.11f, 0.14f, 1f, false)
        drawLeg(-0.105f, hipSwing, isGrounded, moveAmp, pantsRgb, shoeRgb)
        drawLeg(0.105f, -hipSwing, isGrounded, moveAmp, pantsRgb, shoeRgb)

        push()
        Matrix.translateM(curMat, 0, 0f, 0.10f, 0f)
        val emoteLean = when (emote) {
            PlayerEmote.LAUGH -> -18f + sin(animTime * 16f) * 10f
            else -> -Math.toDegrees(leanRad.toDouble()).toFloat()
        }
        Matrix.rotateM(curMat, 0, emoteLean, 1f, 0f, 0f)
        drawLocalBox(0f, 0.14f, 0f, 0.36f, 0.26f, 0.22f, shirtRgb[0] * 0.94f, shirtRgb[1] * 0.94f, shirtRgb[2] * 0.94f, 1f, false)
        drawLocalBox(0f, 0.38f, 0f, 0.44f, 0.28f, 0.24f, shirtRgb[0], shirtRgb[1], shirtRgb[2], 1f, false)
        drawLocalBox(0f, 0.26f, -0.122f, 0.04f, 0.48f, 0.015f, 0.92f, 0.94f, 0.97f, 0.65f, false)
        if (isCop) {
            drawLocalBox(-0.11f, 0.40f, -0.128f, 0.08f, 0.08f, 0.02f, 0.98f, 0.80f, 0.22f, 1f, true)
            drawLocalBox(0f, 0.42f, 0.13f, 0.30f, 0.06f, 0.02f, 0.95f, 0.96f, 0.99f, 1f, true)
        }
        drawLocalBox(0f, 0.51f, 0.08f, 0.28f, 0.10f, 0.14f, shirtRgb[0] * 0.82f, shirtRgb[1] * 0.82f, shirtRgb[2] * 0.82f, 1f, false)

        // Head & Hair
        push()
        Matrix.translateM(curMat, 0, 0f, 0.56f, 0f)
        drawLocalBox(0f, 0.03f, 0f, 0.12f, 0.10f, 0.12f, skinRgb[0] * 0.92f, skinRgb[1] * 0.92f, skinRgb[2] * 0.92f, 1f, false)
        Matrix.translateM(curMat, 0, 0f, 0.19f, 0f)
        if (emote == PlayerEmote.LOOK) {
            Matrix.rotateM(curMat, 0, sin(animTime * 4f) * 35f, 0f, 1f, 0f)
        }
        drawLocalBox(0f, 0f, 0f, 0.26f, 0.27f, 0.25f, skinRgb[0], skinRgb[1], skinRgb[2], 1f, false)
        drawLocalBox(-0.06f, 0.025f, -0.13f, 0.042f, 0.042f, 0.018f, 0.10f, 0.11f, 0.15f, 1f, false)
        drawLocalBox(0.06f, 0.025f, -0.13f, 0.042f, 0.042f, 0.018f, 0.10f, 0.11f, 0.15f, 1f, false)
        drawLocalBox(0f, 0.11f, 0.01f, 0.285f, 0.095f, 0.275f, hairRgb[0], hairRgb[1], hairRgb[2], 1f, false)
        drawLocalBox(0f, 0.01f, 0.095f, 0.275f, 0.18f, 0.08f, hairRgb[0], hairRgb[1], hairRgb[2], 1f, false)

        when (hatId) {
            "hat_cone" -> {
                drawLocalBox(0f, 0.20f, 0f, 0.30f, 0.06f, 0.30f, 1f, 0.45f, 0.12f, 1f, true)
                drawLocalBox(0f, 0.30f, 0f, 0.20f, 0.20f, 0.20f, 1f, 0.45f, 0.12f, 1f, true)
            }
            "hat_bucket" -> {
                drawLocalBox(0f, 0.17f, 0f, 0.40f, 0.045f, 0.40f, 0.17f, 0.90f, 0.65f, 1f, false)
                drawLocalBox(0f, 0.23f, 0f, 0.28f, 0.12f, 0.28f, 0.17f, 0.90f, 0.65f, 1f, false)
            }
            "hat_siren" -> {
                val blink = sin(animTime * 14f) > 0f
                drawLocalBox(0f, 0.17f, 0f, 0.31f, 0.06f, 0.31f, 0.12f, 0.18f, 0.32f, 1f, false)
                drawLocalBox(0f, 0.22f, -0.05f, 0.24f, 0.10f, 0.12f, if (blink) 1f else 0.18f, 0.20f, if (blink) 0.24f else 1f, 1f, true)
            }
        }
        pop()

        val leftArmAngle = when {
            isCarryingOverhead -> 168f
            isCarriedPose -> 115f + sin(animTime * 18f) * 35f
            emote == PlayerEmote.DANCE -> 125f + sin(animTime * 11f) * 42f
            emote == PlayerEmote.SHRUG -> 92f
            emote == PlayerEmote.LAUGH -> 48f
            isCop -> 56f
            carryingLoot || carryingFake -> 52f
            isBlending || emote == PlayerEmote.PHONE -> 48f
            else -> -armSwing
        }
        val rightArmAngle = when {
            isCarryingOverhead -> 168f
            isCarriedPose -> 115f - sin(animTime * 18f) * 35f
            emote == PlayerEmote.WAVE -> 132f + sin(animTime * 14f) * 28f
            emote == PlayerEmote.DANCE -> 125f - sin(animTime * 11f) * 42f
            emote == PlayerEmote.SHRUG -> 92f
            emote == PlayerEmote.SALUTE -> 118f
            emote == PlayerEmote.LOOK -> 108f
            emote == PlayerEmote.LAUGH -> 48f
            isCop -> 56f
            carryingLoot || carryingFake -> 52f
            hasPhoneFlash || emote == PlayerEmote.SELFIE -> 76f
            isBlending || emote == PlayerEmote.PHONE -> 54f
            else -> armSwing
        }
        drawArm(-0.275f, leftArmAngle, 14f + abs(leftArmAngle) * 0.35f, shirtRgb, skinRgb, null)
        val rightProp = when {
            hasPhoneFlash || emote == PlayerEmote.SELFIE -> "FLASH"
            isBlending || emote == PlayerEmote.PHONE -> "PHONE"
            hasBag -> "BAG"
            else -> null
        }
        drawArm(0.275f, rightArmAngle, 14f + abs(rightArmAngle) * 0.32f, shirtRgb, skinRgb, rightProp, bagRgb)

        if (carryingLoot || carryingFake) {
            val br = if (carryingFake) 0.17f else 1.0f
            val bg = if (carryingFake) 0.90f else 0.72f
            val bb = if (carryingFake) 0.65f else 0.22f
            drawLocalBox(0f, 0.28f, -0.34f, 0.36f, 0.24f, 0.26f, br, bg, bb, 1f, carryingFake)
            drawLocalBox(0f, 0.40f, -0.34f, 0.38f, 0.05f, 0.28f, 0.96f, 0.97f, 0.99f, 1f, false)
        }
        pop()
        pop()
    }

    private fun drawLeg(side: Float, hipAngleDeg: Float, isGrounded: Boolean, moveAmp: Float, pantsRgb: FloatArray, shoeRgb: FloatArray) {
        push()
        Matrix.translateM(curMat, 0, side, -0.02f, 0f)
        Matrix.rotateM(curMat, 0, hipAngleDeg, 1f, 0f, 0f)
        drawLocalBox(0f, -0.21f, 0f, 0.155f, 0.42f, 0.165f, pantsRgb[0], pantsRgb[1], pantsRgb[2], 1f, false)
        Matrix.translateM(curMat, 0, 0f, -0.40f, 0f)
        Matrix.rotateM(curMat, 0, if (!isGrounded) -42f else (-abs(hipAngleDeg) * 0.62f * moveAmp.coerceAtMost(1f)), 1f, 0f, 0f)
        drawLocalBox(0f, -0.19f, 0f, 0.135f, 0.38f, 0.145f, pantsRgb[0] * 0.90f, pantsRgb[1] * 0.90f, pantsRgb[2] * 0.90f, 1f, false)
        drawLocalBox(0f, -0.39f, -0.045f, 0.145f, 0.09f, 0.25f, shoeRgb[0], shoeRgb[1], shoeRgb[2], 1f, false)
        drawLocalBox(0f, -0.435f, -0.045f, 0.152f, 0.032f, 0.26f, 0.96f, 0.97f, 0.99f, 1f, false)
        pop()
    }

    private fun drawArm(side: Float, shoulderAngleDeg: Float, elbowAngleDeg: Float, shirtRgb: FloatArray, skinRgb: FloatArray, holdProp: String?, bagRgb: FloatArray = GOLD_LOOT) {
        push()
        Matrix.translateM(curMat, 0, side, 0.46f, 0f)
        Matrix.rotateM(curMat, 0, shoulderAngleDeg, 1f, 0f, 0f)
        Matrix.rotateM(curMat, 0, if (side < 0) -6f else 6f, 0f, 0f, 1f)
        drawLocalBox(0f, -0.15f, 0f, 0.12f, 0.30f, 0.12f, shirtRgb[0], shirtRgb[1], shirtRgb[2], 1f, false)
        Matrix.translateM(curMat, 0, 0f, -0.29f, 0f)
        Matrix.rotateM(curMat, 0, elbowAngleDeg, 1f, 0f, 0f)
        drawLocalBox(0f, -0.13f, 0f, 0.105f, 0.26f, 0.105f, shirtRgb[0] * 0.92f, shirtRgb[1] * 0.92f, shirtRgb[2] * 0.92f, 1f, false)
        drawLocalBox(0f, -0.28f, 0f, 0.092f, 0.095f, 0.092f, skinRgb[0], skinRgb[1], skinRgb[2], 1f, false)
        when (holdProp) {
            "PHONE" -> drawLocalBox(0f, -0.32f, -0.04f, 0.09f, 0.16f, 0.024f, 0.12f, 0.14f, 0.18f, 1f, true)
            "FLASH" -> {
                drawLocalBox(0f, -0.32f, -0.04f, 0.10f, 0.16f, 0.024f, 0.98f, 0.98f, 1.0f, 1f, true)
                drawLocalBox(0f, -0.32f, -0.10f, 0.22f, 0.22f, 0.04f, 1f, 0.98f, 0.88f, 0.85f, true)
            }
            "BAG" -> drawLocalBox(0f, -0.45f, 0f, 0.16f, 0.30f, 0.26f, bagRgb[0], bagRgb[1], bagRgb[2], 1f, false)
        }
        pop()
    }

    private fun push() {
        stackTop++
        System.arraycopy(curMat, 0, matrixStack[stackTop], 0, 16)
    }

    private fun pop() {
        System.arraycopy(matrixStack[stackTop], 0, curMat, 0, 16)
        stackTop--
    }

    private fun drawLocalBox(ox: Float, oy: Float, oz: Float, sx: Float, sy: Float, sz: Float, r: Float, g: Float, b: Float, a: Float, unlit: Boolean) {
        Matrix.translateM(tempMat, 0, curMat, 0, ox, oy, oz)
        Matrix.scaleM(tempMat, 0, sx, sy, sz)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, tempMat, 0)
        GLES20.glUniformMatrix4fv(cMvp, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(cModel, 1, false, tempMat, 0)
        GLES20.glUniform4f(cColor, r, g, b, a)
        GLES20.glUniform1f(cUnlit, if (unlit) 1f else 0f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 36)
    }

    private fun drawFloor(fogR: Float, fogG: Float, fogB: Float) {
        GLES20.glUseProgram(texProgram)
        GLES20.glUniform3f(tFogColor, fogR, fogG, fogB)
        GLES20.glUniform1f(tAlpha, 1f)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(tMvp, 1, false, mvpMatrix, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, floorTexId)
        GLES20.glUniform1i(tTex, 0)
        floorBuf.position(0)
        GLES20.glEnableVertexAttribArray(tPos)
        GLES20.glVertexAttribPointer(tPos, 3, GLES20.GL_FLOAT, false, 20, floorBuf)
        floorBuf.position(3)
        GLES20.glEnableVertexAttribArray(tUv)
        GLES20.glVertexAttribPointer(tUv, 2, GLES20.GL_FLOAT, false, 20, floorBuf)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 6)
        GLES20.glDisableVertexAttribArray(tPos)
        GLES20.glDisableVertexAttribArray(tUv)
    }

    private fun drawTexturedBillboard(x: Float, y: Float, z: Float, yawDeg: Float, size: Float, texId: Int, alpha: Float) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, size, size, 1f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(tMvp, 1, false, mvpMatrix, 0)
        GLES20.glUniform1f(tAlpha, alpha)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glUniform1i(tTex, 0)
        texQuadBuf.position(0)
        GLES20.glEnableVertexAttribArray(tPos)
        GLES20.glVertexAttribPointer(tPos, 3, GLES20.GL_FLOAT, false, 20, texQuadBuf)
        texQuadBuf.position(3)
        GLES20.glEnableVertexAttribArray(tUv)
        GLES20.glVertexAttribPointer(tUv, 2, GLES20.GL_FLOAT, false, 20, texQuadBuf)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 6)
        GLES20.glDisableVertexAttribArray(tPos)
        GLES20.glDisableVertexAttribArray(tUv)
    }

    private fun drawBox(x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float, r: Float, g: Float, b: Float, a: Float, unlit: Boolean) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        Matrix.scaleM(modelMatrix, 0, sx, sy, sz)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(cMvp, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(cModel, 1, false, modelMatrix, 0)
        GLES20.glUniform4f(cColor, r, g, b, a)
        GLES20.glUniform1f(cUnlit, if (unlit) 1f else 0f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 36)
    }

    private fun drawBoxRotated(x: Float, y: Float, z: Float, yawDeg: Float, sx: Float, sy: Float, sz: Float, r: Float, g: Float, b: Float, a: Float, unlit: Boolean) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, sx, sy, sz)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(cMvp, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(cModel, 1, false, modelMatrix, 0)
        GLES20.glUniform4f(cColor, r, g, b, a)
        GLES20.glUniform1f(cUnlit, if (unlit) 1f else 0f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 36)
    }

    private fun bindCubeAttributes() {
        cubeBuf.position(0)
        GLES20.glEnableVertexAttribArray(cPos)
        GLES20.glVertexAttribPointer(cPos, 3, GLES20.GL_FLOAT, false, 24, cubeBuf)
        cubeBuf.position(3)
        GLES20.glEnableVertexAttribArray(cNorm)
        GLES20.glVertexAttribPointer(cNorm, 3, GLES20.GL_FLOAT, false, 24, cubeBuf)
    }

    private fun createMarbleFloorTexture(): Int {
        val bmp = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val light = Paint().apply { color = Color.parseColor("#E3E7EE") }
        val mid = Paint().apply { color = Color.parseColor("#CFD6E2") }
        val grout = Paint().apply { color = Color.parseColor("#A3AEC0"); strokeWidth = 3f }
        c.drawRect(0f, 0f, 128f, 128f, light)
        c.drawRect(128f, 128f, 256f, 256f, light)
        c.drawRect(128f, 0f, 256f, 128f, mid)
        c.drawRect(0f, 128f, 128f, 256f, mid)
        c.drawLine(0f, 128f, 256f, 128f, grout)
        c.drawLine(128f, 0f, 128f, 256f, grout)
        val tex = uploadBitmapTexture(bmp, repeat = true)
        bmp.recycle()
        return tex
    }

    private fun uploadBitmapTexture(bitmap: Bitmap, repeat: Boolean = false): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, ids[0])
        val wrap = if (repeat) GLES20.GL_REPEAT else GLES20.GL_CLAMP_TO_EDGE
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, wrap)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, wrap)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        return ids[0]
    }

    private fun linkProgram(vertSrc: String, fragSrc: String): Int {
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, compileShader(GLES20.GL_VERTEX_SHADER, vertSrc))
        GLES20.glAttachShader(p, compileShader(GLES20.GL_FRAGMENT_SHADER, fragSrc))
        GLES20.glLinkProgram(p)
        return p
    }

    private fun compileShader(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        return s
    }

    private fun buildFloatBuffer(data: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(data)
            position(0)
        }

    private fun buildFloorBuffer(half: Float): FloatBuffer {
        val rep = 14f
        return buildFloatBuffer(
            floatArrayOf(
                -half, 0f, -half, 0f, 0f, -half, 0f, half, 0f, rep, half, 0f, half, rep, rep,
                -half, 0f, -half, 0f, 0f, half, 0f, half, rep, rep, half, 0f, -half, rep, 0f
            )
        )
    }

    private fun buildTexturedQuadBuffer(): FloatBuffer = buildFloatBuffer(
        floatArrayOf(
            -0.5f, 0.5f, 0f, 0f, 0f, -0.5f, -0.5f, 0f, 0f, 1f, 0.5f, -0.5f, 0f, 1f, 1f,
            -0.5f, 0.5f, 0f, 0f, 0f, 0.5f, -0.5f, 0f, 1f, 1f, 0.5f, 0.5f, 0f, 1f, 0f
        )
    )

    private fun buildUnitCubeBuffer(): FloatBuffer = buildFloatBuffer(
        floatArrayOf(
            -0.5f, -0.5f, 0.5f, 0f, 0f, 1f, 0.5f, -0.5f, 0.5f, 0f, 0f, 1f, 0.5f, 0.5f, 0.5f, 0f, 0f, 1f,
            -0.5f, -0.5f, 0.5f, 0f, 0f, 1f, 0.5f, 0.5f, 0.5f, 0f, 0f, 1f, -0.5f, 0.5f, 0.5f, 0f, 0f, 1f,
            0.5f, -0.5f, -0.5f, 0f, 0f, -1f, -0.5f, -0.5f, -0.5f, 0f, 0f, -1f, -0.5f, 0.5f, -0.5f, 0f, 0f, -1f,
            0.5f, -0.5f, -0.5f, 0f, 0f, -1f, -0.5f, 0.5f, -0.5f, 0f, 0f, -1f, 0.5f, 0.5f, -0.5f, 0f, 0f, -1f,
            -0.5f, -0.5f, -0.5f, -1f, 0f, 0f, -0.5f, -0.5f, 0.5f, -1f, 0f, 0f, -0.5f, 0.5f, 0.5f, -1f, 0f, 0f,
            -0.5f, -0.5f, -0.5f, -1f, 0f, 0f, -0.5f, 0.5f, 0.5f, -1f, 0f, 0f, -0.5f, 0.5f, -0.5f, -1f, 0f, 0f,
            0.5f, -0.5f, 0.5f, 1f, 0f, 0f, 0.5f, -0.5f, -0.5f, 1f, 0f, 0f, 0.5f, 0.5f, -0.5f, 1f, 0f, 0f,
            0.5f, -0.5f, 0.5f, 1f, 0f, 0f, 0.5f, 0.5f, -0.5f, 1f, 0f, 0f, 0.5f, 0.5f, 0.5f, 1f, 0f, 0f,
            -0.5f, 0.5f, 0.5f, 0f, 1f, 0f, 0.5f, 0.5f, 0.5f, 0f, 1f, 0f, 0.5f, 0.5f, -0.5f, 0f, 1f, 0f,
            -0.5f, 0.5f, 0.5f, 0f, 1f, 0f, 0.5f, 0.5f, -0.5f, 0f, 1f, 0f, -0.5f, 0.5f, -0.5f, 0f, 1f, 0f,
            -0.5f, -0.5f, -0.5f, 0f, -1f, 0f, 0.5f, -0.5f, -0.5f, 0f, -1f, 0f, 0.5f, -0.5f, 0.5f, 0f, -1f, 0f,
            -0.5f, -0.5f, -0.5f, 0f, -1f, 0f, 0.5f, -0.5f, 0.5f, 0f, -1f, 0f, -0.5f, -0.5f, 0.5f, 0f, -1f, 0f
        )
    )

    companion object {
        private val PLAYER_SKIN = floatArrayOf(0.88f, 0.70f, 0.56f)
        private val PLAYER_HAIR = floatArrayOf(0.14f, 0.12f, 0.14f)
        private val DARK_JEANS = floatArrayOf(0.16f, 0.20f, 0.28f)
        private val COP_PANTS = floatArrayOf(0.10f, 0.14f, 0.24f)
        private val WHITE_SNEAKER = floatArrayOf(0.92f, 0.93f, 0.95f)
        private val MINT_SNEAKER = floatArrayOf(0.17f, 0.88f, 0.65f)
        private val BOOT_BLACK = floatArrayOf(0.11f, 0.12f, 0.15f)
        private val GOLD_LOOT = floatArrayOf(1.0f, 0.76f, 0.24f)

        private const val COLOR_VERT = """
            uniform mat4 uMvp;
            uniform mat4 uModel;
            attribute vec3 aPos;
            attribute vec3 aNorm;
            varying vec3 vWorldNorm;
            varying float vDepth;
            void main() {
                gl_Position = uMvp * vec4(aPos, 1.0);
                vWorldNorm = normalize(mat3(uModel) * aNorm);
                vDepth = gl_Position.z;
            }
        """

        private const val COLOR_FRAG = """
            precision mediump float;
            uniform vec4 uColor;
            uniform vec3 uFogColor;
            uniform vec3 uLightDir;
            uniform float uUnlit;
            varying vec3 vWorldNorm;
            varying float vDepth;
            void main() {
                vec3 n = normalize(vWorldNorm);
                float diff = max(dot(n, normalize(uLightDir)), 0.0);
                float hemi = 0.5 + 0.5 * n.y;
                float lit = mix(0.48 + diff * 0.42 + hemi * 0.18, 1.0, uUnlit);
                vec3 col = uColor.rgb * lit;
                float fog = clamp((vDepth - 24.0) / 68.0, 0.0, 0.62);
                col = mix(col, uFogColor, fog * (1.0 - uUnlit * 0.58));
                gl_FragColor = vec4(col, uColor.a);
            }
        """

        private const val TEX_VERT = """
            uniform mat4 uMvp;
            attribute vec3 aPos;
            attribute vec2 aUv;
            varying vec2 vUv;
            varying float vDepth;
            void main() {
                gl_Position = uMvp * vec4(aPos, 1.0);
                vUv = aUv;
                vDepth = gl_Position.z;
            }
        """

        private const val TEX_FRAG = """
            precision mediump float;
            uniform sampler2D uTex;
            uniform float uAlpha;
            uniform vec3 uFogColor;
            varying vec2 vUv;
            varying float vDepth;
            void main() {
                vec4 tex = texture2D(uTex, vUv);
                float fog = clamp((vDepth - 24.0) / 70.0, 0.0, 0.60);
                vec3 col = mix(tex.rgb, uFogColor, fog);
                gl_FragColor = vec4(col, tex.a * uAlpha);
            }
        """
    }
}
