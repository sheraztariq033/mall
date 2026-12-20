package com.example.game

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import com.example.data.MatchRole
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

class MallGlRenderer(
    val simulation: GameSimulation,
    private val onHudUpdate: (MatchHudState) -> Unit
) : GLSurfaceView.Renderer {

    private var colorProgram = 0
    private var texProgram = 0

    // Attribute / Uniform handles — solid lit shader
    private var cPos = 0
    private var cNorm = 0
    private var cMvp = 0
    private var cModel = 0
    private var cColor = 0
    private var cFogColor = 0
    private var cLightDir = 0
    private var cUnlit = 0

    // Attribute / Uniform handles — textured shader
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

    // Hierarchical transform stack for articulated human joints
    private val matrixStack = Array(12) { FloatArray(16) }
    private var stackTop = -1
    private val curMat = FloatArray(16)
    private val tempMat = FloatArray(16)

    private var lastFrameNs = 0L
    private var animTime = 0f
    private var surfaceAspect = 16f / 9f
    private var lastAppliedFov = 56f

    // 3rd-person camera world coordinates (used to billboard swapped fakes toward camera)
    private var camWorldX = 0f
    private var camWorldY = 3.2f
    private var camWorldZ = 24f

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
        surfaceAspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
        lastAppliedFov = simulation.currentFov
        Matrix.perspectiveM(projMatrix, 0, lastAppliedFov, surfaceAspect, 0.2f, 90f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = ((now - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
        lastFrameNs = now
        if (!simulation.isPaused) {
            animTime += dt
        }

        val emitHud = simulation.step(dt)
        if (emitHud) {
            onHudUpdate(simulation.snapshotHud())
        }

        if (abs(simulation.currentFov - lastAppliedFov) > 0.08f) {
            lastAppliedFov = simulation.currentFov
            Matrix.perspectiveM(projMatrix, 0, lastAppliedFov, surfaceAspect, 0.2f, 90f)
        }

        // Upload newly finger-drawn bootleg textures into OpenGL
        for (v in simulation.vaults) {
            if (v.textureDirty && v.fakeBitmap != null) {
                val old = vaultFakeTexIds[v.spot.id] ?: 0
                if (old != 0) GLES20.glDeleteTextures(1, intArrayOf(old), 0)
                vaultFakeTexIds[v.spot.id] = uploadBitmapTexture(v.fakeBitmap!!)
                v.textureDirty = false
            }
        }

        // Modern daylight atrium vs Lockdown Amber vs Wrong-Arrest Siren
        val isLockdown = simulation.activeEvent == MallEvent.LOCKDOWN
        val sirenPulse = if (simulation.sirenFlash > 0f) {
            (sin(animTime * 15f) * 0.5f + 0.5f) * simulation.sirenFlash
        } else 0f

        val fogR = if (sirenPulse > 0.12f) 0.56f * sirenPulse + 0.20f else if (isLockdown) 0.28f else 0.78f
        val fogG = if (sirenPulse > 0.12f) 0.14f else if (isLockdown) 0.20f else 0.82f
        val fogB = if (sirenPulse > 0.12f) 0.44f * (1f - sirenPulse) + 0.24f else if (isLockdown) 0.30f else 0.88f

        GLES20.glClearColor(fogR, fogG, fogB, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        // --- Smooth Wall-Colliding 3rd-Person Chase Camera ---
        val pitch = simulation.playerPitch.coerceIn(-0.08f, 0.72f)
        val yaw = simulation.playerYaw
        val targetX = simulation.playerX
        val targetY = simulation.playerY + (if (simulation.playerRole == MatchRole.MALL_COP) 1.62f else 1.38f)
        val targetZ = simulation.playerZ

        // Unit vector pointing FROM target TO camera (behind the player)
        val cosP = cos(pitch)
        val dirX = sin(yaw) * cosP
        val dirY = sin(pitch)
        val dirZ = cos(yaw) * cosP

        val desiredDist = when {
            simulation.isSprinting -> 5.45f
            simulation.isCrouching -> 4.15f
            else -> 4.95f
        }
        val horizLen = kotlin.math.hypot(dirX, dirZ).coerceAtLeast(0.001f)
        val wallDist = MallWorld.raycastWallDistance(
            originX = targetX,
            originZ = targetZ,
            dirX = dirX / horizLen,
            dirZ = dirZ / horizLen,
            maxDist = desiredDist * horizLen,
            margin = 0.55f
        ) / horizLen
        val targetCamDist = wallDist.coerceIn(1.75f, desiredDist)
        val camLerp = 1f - kotlin.math.exp(-10f * dt)
        simulation.currentCamDist += (targetCamDist - simulation.currentCamDist) * camLerp

        val shakeX = if (simulation.screenShake > 0f) sin(animTime * 54f) * 0.08f * simulation.screenShake else 0f
        val shakeY = if (simulation.screenShake > 0f) cos(animTime * 46f) * 0.05f * simulation.screenShake else 0f

        camWorldX = targetX + dirX * simulation.currentCamDist + shakeX
        camWorldY = (targetY + dirY * simulation.currentCamDist + shakeY).coerceIn(0.65f, MallWorld.WALL_HEIGHT - 0.55f)
        camWorldZ = targetZ + dirZ * simulation.currentCamDist

        // Look slightly above/forward of character torso for clean over-the-back framing
        val lookAhead = 0.85f
        val lookX = targetX - sin(yaw) * lookAhead
        val lookY = targetY + 0.14f
        val lookZ = targetZ - cos(yaw) * lookAhead

        Matrix.setLookAtM(viewMatrix, 0, camWorldX, camWorldY, camWorldZ, lookX, lookY, lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        // 1. Checkered Luxury Marble Floor
        drawFloor(fogR, fogG, fogB)

        // 2. Solid Lit 3D Pass
        GLES20.glUseProgram(colorProgram)
        GLES20.glUniform3f(cFogColor, fogR, fogG, fogB)
        GLES20.glUniform3f(cLightDir, 0.44f, 0.85f, 0.30f)
        bindCubeAttributes()

        // Atrium ceiling & skylights
        drawBox(0f, MallWorld.WALL_HEIGHT + 0.35f, 0f, MallWorld.HALF_SIZE * 2f, 0.4f, MallWorld.HALF_SIZE * 2f, 0.88f, 0.91f, 0.96f, 1f, unlit = true)
        for (gx in listOf(-12f, 0f, 12f)) {
            drawBox(gx, MallWorld.WALL_HEIGHT - 0.12f, 0f, 0.65f, 0.36f, MallWorld.HALF_SIZE * 2f, 0.18f, 0.22f, 0.30f, 1f, unlit = false)
        }
        drawBox(0f, MallWorld.WALL_HEIGHT - 0.04f, 0f, 5.8f, 0.10f, 26f, 0.98f, 0.99f, 1.0f, 1f, unlit = true)

        // Solid Architectural Walls
        for (w in MallWorld.walls) {
            if (w.isGlass) continue
            val cx = (w.minX + w.maxX) * 0.5f
            val cz = (w.minZ + w.maxZ) * 0.5f
            drawBox(
                cx, w.height * 0.5f, cz,
                w.maxX - w.minX, w.height, w.maxZ - w.minZ,
                w.colorRgb[0], w.colorRgb[1], w.colorRgb[2], 1f, unlit = false
            )
            // Baseboard trim for crisp grounded look
            drawBox(
                cx, 0.12f, cz,
                (w.maxX - w.minX) + 0.04f, 0.24f, (w.maxZ - w.minZ) + 0.04f,
                0.15f, 0.18f, 0.24f, 1f, unlit = false
            )
        }

        // Store Signs
        for (sign in MallWorld.neonSigns) {
            val sx = if (sign.facingAxisZ) sign.width else 0.22f
            val sz = if (sign.facingAxisZ) 0.22f else sign.width
            drawBox(sign.x, sign.y, sign.z, sx, sign.height, sz, sign.colorRgb[0], sign.colorRgb[1], sign.colorRgb[2], 1f, unlit = true)
        }

        // Exit Gate Arches
        val exitPulse = 0.72f + 0.28f * sin(animTime * 4f)
        for (gate in MallWorld.exitGates) {
            val er = if (isLockdown) 1.0f else 0.17f
            val eg = if (isLockdown) 0.71f else 0.90f
            val eb = if (isLockdown) 0.28f else 0.65f
            drawBox(gate.x, 2.2f, gate.z, 5.0f, 4.4f, 0.30f, er * exitPulse, eg * exitPulse, eb * exitPulse, 0.30f, unlit = true)
            drawBox(gate.x - 2.6f, 2.3f, gate.z, 0.38f, 4.6f, 0.48f, er, eg, eb, 1f, unlit = true)
            drawBox(gate.x + 2.6f, 2.3f, gate.z, 0.38f, 4.6f, 0.48f, er, eg, eb, 1f, unlit = true)
            drawBox(gate.x, 4.55f, gate.z, 5.6f, 0.38f, 0.56f, 0.14f, 0.17f, 0.24f, 1f, unlit = false)
        }

        // Fitting Rooms Floor Pads & Curtains
        for (fit in MallWorld.fittingRooms) {
            drawBox(fit.x, 0.03f, fit.z, 2.3f, 0.05f, 2.3f, fit.colorRgb[0], fit.colorRgb[1], fit.colorRgb[2], 0.50f, unlit = true)
            drawBox(fit.x, 1.65f, fit.z + 1.05f, 2.0f, 2.5f, 0.10f, fit.colorRgb[0], fit.colorRgb[1], fit.colorRgb[2], 0.42f, unlit = true)
        }

        // Potted Atrium Planters near the grand marble columns
        val planterSpots = arrayOf(-6.2f to -6.2f, 6.2f to -6.2f, -6.2f to 6.2f, 6.2f to 6.2f)
        for ((px, pz) in planterSpots) {
            drawBox(px, 0.34f, pz, 1.05f, 0.68f, 1.05f, 0.17f, 0.20f, 0.27f, 1f, unlit = false)
            drawBox(px, 0.70f, pz, 1.12f, 0.07f, 1.12f, 0.96f, 0.78f, 0.24f, 1f, unlit = true)
            drawBox(px, 1.25f, pz, 0.18f, 1.1f, 0.18f, 0.44f, 0.30f, 0.18f, 1f, unlit = false)
            drawBoxRotated(px, 1.92f, pz, 20f, 1.20f, 0.44f, 1.20f, 0.14f, 0.58f, 0.38f, 1f, unlit = false)
            drawBoxRotated(px, 2.25f, pz, 65f, 0.85f, 0.36f, 0.85f, 0.18f, 0.72f, 0.46f, 1f, unlit = false)
        }

        // 3D Objective Guidance Beacon (subtle pulsing pillar & ground ring)
        val objX = simulation.objectiveX
        val objZ = simulation.objectiveZ
        if (objX != null && objZ != null && !simulation.matchFinished) {
            val beaconPulse = 0.65f + 0.35f * sin(animTime * 4.2f)
            val (br, bg, bb) = when (simulation.objectiveKind) {
                "FIT" -> Triple(0.30f, 0.64f, 1.0f)
                "EXIT", "SWAP" -> Triple(0.17f, 0.90f, 0.65f)
                "INSPECT" -> Triple(1.0f, 0.33f, 0.41f)
                else -> Triple(1.0f, 0.78f, 0.24f)
            }
            drawBoxRotated(objX, 0.04f, objZ, animTime * 35f, 1.9f * beaconPulse, 0.03f, 1.9f * beaconPulse, br, bg, bb, 0.36f, unlit = true)
            drawBox(objX, 3.6f, objZ, 0.22f, 6.8f, 0.22f, br, bg, bb, 0.14f * beaconPulse, unlit = true)
        }

        // Floating Rotating Mall Power-Up Pickups
        for (pu in simulation.pickups) {
            if (!pu.active) continue
            val bobY = 0.95f + sin(animTime * 3.4f + pu.x) * 0.16f
            val c = pu.type.rgb
            drawBoxRotated(pu.x, 0.03f, pu.z, animTime * 45f, 1.15f, 0.025f, 1.15f, c[0], c[1], c[2], 0.32f, unlit = true)
            drawBoxRotated(pu.x, bobY, pu.z, animTime * 88f, 0.44f, 0.44f, 0.44f, c[0], c[1], c[2], 0.95f, unlit = true)
            drawBoxRotated(pu.x, bobY, pu.z, -animTime * 64f, 0.64f, 0.12f, 0.64f, 0.96f, 0.98f, 1.0f, 0.72f, unlit = true)
        }

        // 6 Luxury Display Pedestals & Distinct Floating 3D Loot Models
        for (v in simulation.vaults) {
            val p = v.spot
            drawBox(p.x, 0.62f, p.z, 1.54f, 1.24f, 1.54f, 0.14f, 0.17f, 0.23f, 1f, unlit = false)
            drawBox(p.x, 0.06f, p.z, 1.68f, 0.12f, 1.68f, 0.10f, 0.12f, 0.17f, 1f, unlit = false)
            val trimR = if (v.state == VaultState.EXPOSED) 1f else if (v.state == VaultState.SWAPPED) 0.17f else p.accentRgb[0]
            val trimG = if (v.state == VaultState.EXPOSED) 0.33f else if (v.state == VaultState.SWAPPED) 0.90f else p.accentRgb[1]
            val trimB = if (v.state == VaultState.EXPOSED) 0.41f else if (v.state == VaultState.SWAPPED) 0.65f else p.accentRgb[2]
            drawBox(p.x, 1.27f, p.z, 1.60f, 0.08f, 1.60f, trimR, trimG, trimB, 1f, unlit = true)

            if (v.state == VaultState.REAL) {
                val floatY = 1.92f + sin(animTime * 2.5f + p.x) * 0.11f
                val spin = animTime * 52f
                when (p.itemType) {
                    com.example.data.MallItemType.SNEAKER -> {
                        // Sculpted sneaker silhouette: white sole + accent upper + high-top collar
                        drawBoxRotated(p.x, floatY - 0.16f, p.z, spin, 0.76f, 0.11f, 0.36f, 0.96f, 0.97f, 0.99f, 1f, unlit = false)
                        drawBoxRotated(p.x, floatY, p.z, spin, 0.68f, 0.24f, 0.32f, p.accentRgb[0], p.accentRgb[1], p.accentRgb[2], 1f, unlit = false)
                        drawBoxRotated(p.x, floatY + 0.18f, p.z, spin, 0.34f, 0.22f, 0.30f, p.accentRgb[0] * 0.85f, p.accentRgb[1] * 0.85f, p.accentRgb[2] * 0.85f, 1f, unlit = false)
                    }
                    com.example.data.MallItemType.HANDBAG -> {
                        // Luxury tote body + gold clasp + top handle arch
                        drawBoxRotated(p.x, floatY - 0.05f, p.z, spin, 0.62f, 0.48f, 0.28f, p.accentRgb[0], p.accentRgb[1], p.accentRgb[2], 1f, unlit = false)
                        drawBoxRotated(p.x, floatY + 0.26f, p.z, spin, 0.38f, 0.07f, 0.08f, 0.96f, 0.78f, 0.24f, 1f, unlit = true)
                        drawBoxRotated(p.x, floatY - 0.02f, p.z, spin, 0.14f, 0.14f, 0.32f, 0.98f, 0.82f, 0.26f, 1f, unlit = true)
                    }
                    com.example.data.MallItemType.WATCH -> {
                        // Luxury watch strap + metallic bezel + glowing dial face
                        drawBoxRotated(p.x, floatY, p.z, spin, 0.24f, 0.78f, 0.16f, 0.16f, 0.19f, 0.26f, 1f, unlit = false)
                        drawBoxRotated(p.x, floatY, p.z, spin, 0.46f, 0.46f, 0.22f, 0.96f, 0.78f, 0.24f, 1f, unlit = false)
                        drawBoxRotated(p.x, floatY, p.z, spin, 0.34f, 0.34f, 0.25f, p.accentRgb[0], p.accentRgb[1], p.accentRgb[2], 1f, unlit = true)
                    }
                }
            }
        }

        // 74 Articulated Human Shopper NPCs
        for (npc in simulation.npcs) {
            drawArticulatedHuman(
                x = npc.x,
                y = 0f,
                z = npc.z,
                yawRad = npc.yaw,
                walkPhase = npc.walkPhase,
                speedNorm = npc.speedNorm,
                leanRad = npc.speedNorm * 0.09f,
                turnTiltRad = 0f,
                squash = 0f,
                heightScale = npc.heightScale,
                skinRgb = npc.skinRgb,
                hairRgb = npc.hairRgb,
                shirtRgb = npc.hoodieRgb,
                pantsRgb = npc.pantsRgb,
                shoeRgb = npc.shoeRgb,
                hasBag = npc.hasBag,
                bagRgb = npc.bagRgb,
                isCop = false,
                isBlending = npc.behavior == NpcBehavior.SELFIE,
                hasPhoneFlash = npc.isFlashing,
                carryingLoot = false,
                carryingFake = false,
                hatId = "hat_none",
                isPlayer = false,
                isGrounded = true
            )
        }

        // Articulated Bot Thieves & Segway Mall Cops
        for (bot in simulation.bots) {
            if (bot.state == ActorState.ESCAPED) continue
            drawArticulatedHuman(
                x = bot.x,
                y = 0f,
                z = bot.z,
                yawRad = bot.yaw,
                walkPhase = bot.walkPhase,
                speedNorm = bot.speedNorm,
                leanRad = bot.speedNorm * 0.12f,
                turnTiltRad = 0f,
                squash = 0f,
                heightScale = if (bot.isCop) 1.03f else 1.0f,
                skinRgb = bot.skinRgb,
                hairRgb = bot.hairRgb,
                shirtRgb = bot.outfitRgb,
                pantsRgb = if (bot.isCop) COP_PANTS else DARK_JEANS,
                shoeRgb = if (bot.isCop) BOOT_BLACK else WHITE_SNEAKER,
                hasBag = bot.carryingRealType != null && !bot.carryingFake,
                bagRgb = GOLD_LOOT,
                isCop = bot.isCop,
                isBlending = false,
                hasPhoneFlash = false,
                carryingLoot = bot.carryingRealType != null && !bot.carryingFake,
                carryingFake = bot.carryingFake,
                hatId = bot.hatId,
                isPlayer = false,
                isGrounded = true
            )
        }

        // The Player's own articulated 3rd-person human!
        if (simulation.playerState != ActorState.ESCAPED) {
            drawArticulatedHuman(
                x = simulation.playerX,
                y = simulation.playerY,
                z = simulation.playerZ,
                yawRad = simulation.playerBodyYaw,
                walkPhase = simulation.walkBobPhase,
                speedNorm = simulation.playerSpeedNorm,
                leanRad = simulation.playerLean,
                turnTiltRad = simulation.playerTurnTilt,
                squash = simulation.landingSquash,
                heightScale = if (simulation.isCrouching) 0.86f else 1.02f,
                skinRgb = PLAYER_SKIN,
                hairRgb = PLAYER_HAIR,
                shirtRgb = simulation.playerOutfitRgb,
                pantsRgb = if (simulation.playerRole == MatchRole.MALL_COP) COP_PANTS else DARK_JEANS,
                shoeRgb = if (simulation.playerRole == MatchRole.MALL_COP) BOOT_BLACK else MINT_SNEAKER,
                hasBag = false,
                bagRgb = GOLD_LOOT,
                isCop = simulation.playerRole == MatchRole.MALL_COP,
                isBlending = simulation.isBlending,
                hasPhoneFlash = simulation.isBlending && sin(animTime * 4f) > 0.85f,
                carryingLoot = simulation.carryingItem != null && simulation.carryingFake == null,
                carryingFake = simulation.carryingFake != null,
                hatId = if (simulation.playerRole == MatchRole.MALL_COP && simulation.playerHat == "hat_none") "hat_siren" else simulation.playerHat,
                isPlayer = true,
                isGrounded = simulation.playerGrounded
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

        // Pooled 3D Particles (jump dust, gold loot bursts, confetti/flash arrest FX, power-ups)
        for (pt in simulation.particles) {
            if (!pt.active) continue
            val alpha = (pt.life / pt.maxLife).coerceIn(0f, 1f)
            val s = pt.size * (0.45f + 0.55f * alpha)
            drawBoxRotated(pt.x, pt.y, pt.z, animTime * 160f + pt.x * 40f, s, s, s, pt.r, pt.g, pt.b, alpha * 0.92f, unlit = true)
        }

        // Live finger-drawn bootleg 3D billboard inside swapped glass cases
        GLES20.glUseProgram(texProgram)
        GLES20.glUniform3f(tFogColor, fogR, fogG, fogB)
        for (v in simulation.vaults) {
            val texId = vaultFakeTexIds[v.spot.id] ?: continue
            if (v.state == VaultState.SWAPPED || v.state == VaultState.EXPOSED) {
                val p = v.spot
                val faceYawDeg = Math.toDegrees(atan2((camWorldX - p.x).toDouble(), (camWorldZ - p.z).toDouble())).toFloat()
                drawTexturedBillboard(p.x, 1.98f + sin(animTime * 2.1f) * 0.07f, p.z, faceYawDeg, 1.06f, texId, 1f)
            }
        }
    }

    // --- Hierarchical Articulated Human Renderer ---
    private fun drawArticulatedHuman(
        x: Float,
        y: Float,
        z: Float,
        yawRad: Float,
        walkPhase: Float,
        speedNorm: Float,
        leanRad: Float,
        turnTiltRad: Float,
        squash: Float,
        heightScale: Float,
        skinRgb: FloatArray,
        hairRgb: FloatArray,
        shirtRgb: FloatArray,
        pantsRgb: FloatArray,
        shoeRgb: FloatArray,
        hasBag: Boolean,
        bagRgb: FloatArray,
        isCop: Boolean,
        isBlending: Boolean,
        hasPhoneFlash: Boolean,
        carryingLoot: Boolean,
        carryingFake: Boolean,
        hatId: String,
        isPlayer: Boolean,
        isGrounded: Boolean
    ) {
        val yawDeg = Math.toDegrees(yawRad.toDouble()).toFloat()

        // 1. Soft Ground Contact Shadow (shrinks & softens when airborne!)
        val shadowScale = (1f - (y * 0.24f)).coerceIn(0.45f, 1.05f) * heightScale
        val shadowAlpha = (0.34f - y * 0.12f).coerceIn(0.08f, 0.36f)
        drawBoxRotated(x, 0.015f, z, yawDeg, 0.68f * shadowScale, 0.01f, 0.56f * shadowScale, 0.04f, 0.05f, 0.09f, shadowAlpha, unlit = true)

        // Subtle mint indicator ring under the player's feet for instant 3rd-person clarity
        if (isPlayer) {
            val pulse = 0.96f + 0.06f * sin(animTime * 5f)
            val r = if (isCop) 0.30f else 0.17f
            val g = if (isCop) 0.64f else 0.90f
            val b = if (isCop) 1.0f else 0.65f
            drawBoxRotated(x, 0.025f, z, yawDeg, 0.94f * pulse, 0.016f, 0.94f * pulse, r, g, b, 0.36f, unlit = true)
            drawBoxRotated(x, 0.028f, z, yawDeg, 0.78f * pulse, 0.016f, 0.78f * pulse, 0.08f, 0.10f, 0.14f, 0.28f, unlit = true)
        }

        // Gait kinematics
        val moveAmp = speedNorm.coerceIn(0f, 1.15f)
        val idleBreath = sin(walkPhase * 1.1f) * 0.014f * (1f - moveAmp.coerceAtMost(1f))
        val strideBounce = abs(sin(walkPhase)) * 0.06f * moveAmp
        val hipSwing = if (isCop) 0f else if (isGrounded) sin(walkPhase) * 34f * moveAmp else 20f
        val armSwing = if (isCop) 0f else sin(walkPhase) * 32f * moveAmp
        val copDeckHeight = if (isCop) 0.20f else 0f

        val scaleY = heightScale * (1f - squash)
        val scaleXZ = heightScale * (1f + squash * 0.55f)

        // Push root transform at character feet
        Matrix.setIdentityM(curMat, 0)
        Matrix.translateM(curMat, 0, x, y + copDeckHeight, z)
        Matrix.rotateM(curMat, 0, yawDeg, 0f, 1f, 0f)
        Matrix.scaleM(curMat, 0, scaleXZ, scaleY, scaleXZ)

        // Segway PT drawn beneath Mall Cops (in character local frame, forward = -Z)
        if (isCop) {
            val segAccent = if (isPlayer) simulation.playerSegwayAccentRgb else floatArrayOf(0.30f, 0.64f, 1.0f)
            push()
            // Tilted platform deck + equipped skin trim
            drawLocalBox(0f, 0.02f, 0f, 0.74f, 0.08f, 0.44f, 0.16f, 0.19f, 0.24f, 1f, false)
            drawLocalBox(0f, 0.065f, 0f, 0.76f, 0.025f, 0.46f, segAccent[0], segAccent[1], segAccent[2], 1f, true)
            // Left & right wheels + colored rims
            val wheelSpin = walkPhase * 90f
            for (side in floatArrayOf(-0.42f, 0.42f)) {
                push()
                Matrix.translateM(curMat, 0, side, 0.0f, 0f)
                Matrix.rotateM(curMat, 0, wheelSpin, 1f, 0f, 0f)
                drawLocalBox(0f, 0f, 0f, 0.11f, 0.36f, 0.36f, 0.09f, 0.10f, 0.13f, 1f, false)
                drawLocalBox(0f, 0f, 0f, 0.125f, 0.18f, 0.18f, segAccent[0], segAccent[1], segAccent[2], 1f, true)
                pop()
            }
            // Steering column leaning slightly back toward cop
            push()
            Matrix.translateM(curMat, 0, 0f, 0.04f, -0.18f)
            Matrix.rotateM(curMat, 0, -10f, 1f, 0f, 0f)
            drawLocalBox(0f, 0.50f, 0f, 0.08f, 1.0f, 0.08f, 0.20f, 0.23f, 0.30f, 1f, false)
            // T-handlebar & grips
            drawLocalBox(0f, 1.0f, 0f, 0.64f, 0.06f, 0.06f, 0.14f, 0.16f, 0.21f, 1f, false)
            drawLocalBox(-0.30f, 1.0f, 0f, 0.12f, 0.075f, 0.075f, segAccent[0], segAccent[1], segAccent[2], 1f, true)
            drawLocalBox(0.30f, 1.0f, 0f, 0.12f, 0.075f, 0.075f, segAccent[0], segAccent[1], segAccent[2], 1f, true)
            // Headlight bar
            drawLocalBox(0f, 0.90f, -0.07f, 0.24f, 0.08f, 0.06f, 0.92f, 0.97f, 1.0f, 1f, true)
            pop()
            // Volumetric flashlight cone projecting forward (-Z)
            val beamAlpha = if (isPlayer && simulation.sirenBoostTimer > 0f) 0.28f else 0.16f
            drawLocalBox(0f, 0.50f, -2.0f, 1.35f, 0.06f, 3.2f, segAccent[0], segAccent[1], segAccent[2], beamAlpha, true)
            pop()
        }

        // Pelvis / Hips root
        val hipHeight = 0.86f + strideBounce + idleBreath
        push()
        Matrix.translateM(curMat, 0, 0f, hipHeight, 0f)
        Matrix.rotateM(curMat, 0, Math.toDegrees(turnTiltRad.toDouble()).toFloat(), 0f, 0f, -1f)

        // Pelvis & belt
        drawLocalBox(0f, 0.02f, 0f, 0.34f, 0.16f, 0.21f, pantsRgb[0], pantsRgb[1], pantsRgb[2], 1f, false)
        drawLocalBox(0f, 0.085f, 0f, 0.355f, 0.045f, 0.225f, 0.10f, 0.11f, 0.14f, 1f, false)
        if (isCop) {
            drawLocalBox(0f, 0.085f, -0.115f, 0.09f, 0.055f, 0.025f, 0.96f, 0.78f, 0.24f, 1f, true)
        }

        // --- Hinged Left & Right Legs (Thigh -> Knee -> Shin -> Sneaker) ---
        drawLeg(side = -0.105f, hipAngleDeg = hipSwing, isGrounded = isGrounded, moveAmp = moveAmp, pantsRgb = pantsRgb, shoeRgb = shoeRgb)
        drawLeg(side = 0.105f, hipAngleDeg = -hipSwing, isGrounded = isGrounded, moveAmp = moveAmp, pantsRgb = pantsRgb, shoeRgb = shoeRgb)

        // --- Torso (leans smoothly into acceleration/sprinting) ---
        push()
        Matrix.translateM(curMat, 0, 0f, 0.10f, 0f)
        Matrix.rotateM(curMat, 0, -Math.toDegrees(leanRad.toDouble()).toFloat(), 1f, 0f, 0f)

        // Lower torso / waist
        drawLocalBox(0f, 0.14f, 0f, 0.36f, 0.26f, 0.22f, shirtRgb[0] * 0.94f, shirtRgb[1] * 0.94f, shirtRgb[2] * 0.94f, 1f, false)
        // Upper chest / jacket shoulders
        drawLocalBox(0f, 0.38f, 0f, 0.44f, 0.28f, 0.24f, shirtRgb[0], shirtRgb[1], shirtRgb[2], 1f, false)
        // Jacket center stripe / zipper / cop badge
        drawLocalBox(0f, 0.26f, -0.122f, 0.04f, 0.48f, 0.015f, 0.92f, 0.94f, 0.97f, 0.65f, false)
        if (isCop) {
            drawLocalBox(-0.11f, 0.40f, -0.128f, 0.08f, 0.08f, 0.02f, 0.98f, 0.80f, 0.22f, 1f, true)
            drawLocalBox(0f, 0.42f, 0.13f, 0.30f, 0.06f, 0.02f, 0.95f, 0.96f, 0.99f, 1f, true) // reflective back patch
        }
        // Subtle hoodie collar / hood fold at back
        drawLocalBox(0f, 0.51f, 0.08f, 0.28f, 0.10f, 0.14f, shirtRgb[0] * 0.82f, shirtRgb[1] * 0.82f, shirtRgb[2] * 0.82f, 1f, false)

        // --- Neck & Head ---
        push()
        Matrix.translateM(curMat, 0, 0f, 0.56f, 0f)
        // Neck
        drawLocalBox(0f, 0.03f, 0f, 0.12f, 0.10f, 0.12f, skinRgb[0] * 0.92f, skinRgb[1] * 0.92f, skinRgb[2] * 0.92f, 1f, false)
        // Subtle head bob when looking around or running
        Matrix.translateM(curMat, 0, 0f, 0.19f, 0f)
        drawLocalBox(0f, 0f, 0f, 0.26f, 0.27f, 0.25f, skinRgb[0], skinRgb[1], skinRgb[2], 1f, false)
        // Ears
        drawLocalBox(-0.14f, 0.0f, 0f, 0.035f, 0.08f, 0.06f, skinRgb[0] * 0.9f, skinRgb[1] * 0.9f, skinRgb[2] * 0.9f, 1f, false)
        drawLocalBox(0.14f, 0.0f, 0f, 0.035f, 0.08f, 0.06f, skinRgb[0] * 0.9f, skinRgb[1] * 0.9f, skinRgb[2] * 0.9f, 1f, false)
        // Eyes (facing forward -Z)
        drawLocalBox(-0.06f, 0.025f, -0.13f, 0.042f, 0.042f, 0.018f, 0.10f, 0.11f, 0.15f, 1f, false)
        drawLocalBox(0.06f, 0.025f, -0.13f, 0.042f, 0.042f, 0.018f, 0.10f, 0.11f, 0.15f, 1f, false)
        // Hair cap & back volume
        drawLocalBox(0f, 0.11f, 0.01f, 0.285f, 0.095f, 0.275f, hairRgb[0], hairRgb[1], hairRgb[2], 1f, false)
        drawLocalBox(0f, 0.01f, 0.095f, 0.275f, 0.18f, 0.08f, hairRgb[0], hairRgb[1], hairRgb[2], 1f, false)

        // Hats
        when (hatId) {
            "hat_cone" -> {
                drawLocalBox(0f, 0.20f, 0f, 0.30f, 0.06f, 0.30f, 1f, 0.45f, 0.12f, 1f, true)
                drawLocalBox(0f, 0.30f, 0f, 0.20f, 0.20f, 0.20f, 1f, 0.45f, 0.12f, 1f, true)
                drawLocalBox(0f, 0.32f, 0f, 0.21f, 0.05f, 0.21f, 0.96f, 0.97f, 0.98f, 1f, true)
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
        pop() // head

        // --- Hinged Left & Right Arms (Shoulder -> Upper Arm -> Elbow -> Forearm -> Hand/Prop) ---
        val leftArmAngle = when {
            isCop -> 56f
            carryingLoot || carryingFake -> 52f
            isBlending -> 48f
            else -> -armSwing
        }
        val rightArmAngle = when {
            isCop -> 56f
            carryingLoot || carryingFake -> 52f
            hasPhoneFlash -> 68f
            isBlending -> 54f
            else -> armSwing
        }
        val rightElbowBend = when {
            isCop -> 20f
            carryingLoot || carryingFake -> 38f
            hasPhoneFlash || isBlending -> 42f
            else -> 12f + abs(armSwing) * 0.45f
        }
        val leftElbowBend = when {
            isCop -> 20f
            carryingLoot || carryingFake -> 38f
            isBlending -> 42f
            else -> 12f + abs(armSwing) * 0.45f
        }

        drawArm(
            side = -0.275f,
            shoulderAngleDeg = leftArmAngle,
            elbowAngleDeg = leftElbowBend,
            shirtRgb = shirtRgb,
            skinRgb = skinRgb,
            holdProp = null
        )
        val rightProp = when {
            hasPhoneFlash -> "FLASH"
            isBlending -> "PHONE"
            hasBag -> "BAG"
            else -> null
        }
        drawArm(
            side = 0.275f,
            shoulderAngleDeg = rightArmAngle,
            elbowAngleDeg = rightElbowBend,
            shirtRgb = shirtRgb,
            skinRgb = skinRgb,
            holdProp = rightProp,
            bagRgb = bagRgb
        )

        // Held stolen luxury box / knockoff crate cradled in front of chest!
        if (carryingLoot || carryingFake) {
            val br = if (carryingFake) 0.17f else 1.0f
            val bg = if (carryingFake) 0.90f else 0.72f
            val bb = if (carryingFake) 0.65f else 0.22f
            drawLocalBox(0f, 0.28f, -0.34f, 0.36f, 0.24f, 0.26f, br, bg, bb, 1f, carryingFake)
            drawLocalBox(0f, 0.40f, -0.34f, 0.38f, 0.05f, 0.28f, 0.96f, 0.97f, 0.99f, 1f, false)
        }

        pop() // torso
        pop() // pelvis root
    }

    private fun drawLeg(
        side: Float,
        hipAngleDeg: Float,
        isGrounded: Boolean,
        moveAmp: Float,
        pantsRgb: FloatArray,
        shoeRgb: FloatArray
    ) {
        push()
        Matrix.translateM(curMat, 0, side, -0.02f, 0f)
        Matrix.rotateM(curMat, 0, hipAngleDeg, 1f, 0f, 0f)
        // Thigh
        drawLocalBox(0f, -0.21f, 0f, 0.155f, 0.42f, 0.165f, pantsRgb[0], pantsRgb[1], pantsRgb[2], 1f, false)

        // Knee joint bends backward naturally on stride lift or jump tuck
        Matrix.translateM(curMat, 0, 0f, -0.40f, 0f)
        val kneeDeg = if (!isGrounded) -42f else (-abs(hipAngleDeg) * 0.62f * moveAmp.coerceAtMost(1f))
        Matrix.rotateM(curMat, 0, kneeDeg, 1f, 0f, 0f)
        // Shin
        drawLocalBox(0f, -0.19f, 0f, 0.135f, 0.38f, 0.145f, pantsRgb[0] * 0.90f, pantsRgb[1] * 0.90f, pantsRgb[2] * 0.90f, 1f, false)
        // Sneaker upper & white sole
        drawLocalBox(0f, -0.39f, -0.045f, 0.145f, 0.09f, 0.25f, shoeRgb[0], shoeRgb[1], shoeRgb[2], 1f, false)
        drawLocalBox(0f, -0.435f, -0.045f, 0.152f, 0.032f, 0.26f, 0.96f, 0.97f, 0.99f, 1f, false)
        pop()
    }

    private fun drawArm(
        side: Float,
        shoulderAngleDeg: Float,
        elbowAngleDeg: Float,
        shirtRgb: FloatArray,
        skinRgb: FloatArray,
        holdProp: String?,
        bagRgb: FloatArray = GOLD_LOOT
    ) {
        push()
        Matrix.translateM(curMat, 0, side, 0.46f, 0f)
        Matrix.rotateM(curMat, 0, shoulderAngleDeg, 1f, 0f, 0f)
        // Slight natural outward shoulder angle
        Matrix.rotateM(curMat, 0, if (side < 0) -6f else 6f, 0f, 0f, 1f)
        // Upper arm sleeve
        drawLocalBox(0f, -0.15f, 0f, 0.12f, 0.30f, 0.12f, shirtRgb[0], shirtRgb[1], shirtRgb[2], 1f, false)

        // Elbow hinge
        Matrix.translateM(curMat, 0, 0f, -0.29f, 0f)
        Matrix.rotateM(curMat, 0, elbowAngleDeg, 1f, 0f, 0f)
        // Forearm
        drawLocalBox(0f, -0.13f, 0f, 0.105f, 0.26f, 0.105f, shirtRgb[0] * 0.92f, shirtRgb[1] * 0.92f, shirtRgb[2] * 0.92f, 1f, false)
        // Hand
        drawLocalBox(0f, -0.28f, 0f, 0.092f, 0.095f, 0.092f, skinRgb[0], skinRgb[1], skinRgb[2], 1f, false)

        when (holdProp) {
            "PHONE" -> drawLocalBox(0f, -0.32f, -0.04f, 0.09f, 0.16f, 0.024f, 0.12f, 0.14f, 0.18f, 1f, true)
            "FLASH" -> {
                drawLocalBox(0f, -0.32f, -0.04f, 0.10f, 0.16f, 0.024f, 0.98f, 0.98f, 1.0f, 1f, true)
                drawLocalBox(0f, -0.32f, -0.10f, 0.22f, 0.22f, 0.04f, 1f, 0.98f, 0.88f, 0.85f, true)
            }
            "BAG" -> {
                drawLocalBox(0f, -0.45f, 0f, 0.16f, 0.30f, 0.26f, bagRgb[0], bagRgb[1], bagRgb[2], 1f, false)
            }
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

    private fun drawLocalBox(
        ox: Float, oy: Float, oz: Float,
        sx: Float, sy: Float, sz: Float,
        r: Float, g: Float, b: Float, a: Float,
        unlit: Boolean
    ) {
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
        val light = Paint().apply { color = Color.parseColor("#E3E7F0") }
        val mid = Paint().apply { color = Color.parseColor("#CBD3E2") }
        val grout = Paint().apply { color = Color.parseColor("#9DA8BD"); strokeWidth = 3f }
        val goldInlay = Paint().apply { color = Color.parseColor("#D8B86A"); strokeWidth = 2.5f; style = Paint.Style.STROKE }
        c.drawRect(0f, 0f, 128f, 128f, light)
        c.drawRect(128f, 128f, 256f, 256f, light)
        c.drawRect(128f, 0f, 256f, 128f, mid)
        c.drawRect(0f, 128f, 128f, 256f, mid)
        c.drawLine(0f, 128f, 256f, 128f, grout)
        c.drawLine(128f, 0f, 128f, 256f, grout)
        c.drawRect(10f, 10f, 118f, 118f, goldInlay)
        c.drawRect(138f, 138f, 246f, 246f, goldInlay)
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
        val v = compileShader(GLES20.GL_VERTEX_SHADER, vertSrc)
        val f = compileShader(GLES20.GL_FRAGMENT_SHADER, fragSrc)
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, v)
        GLES20.glAttachShader(p, f)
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
        val rep = 10f
        return buildFloatBuffer(
            floatArrayOf(
                -half, 0f, -half, 0f, 0f,
                -half, 0f, half, 0f, rep,
                half, 0f, half, rep, rep,
                -half, 0f, -half, 0f, 0f,
                half, 0f, half, rep, rep,
                half, 0f, -half, rep, 0f
            )
        )
    }

    private fun buildTexturedQuadBuffer(): FloatBuffer = buildFloatBuffer(
        floatArrayOf(
            -0.5f, 0.5f, 0f, 0f, 0f,
            -0.5f, -0.5f, 0f, 0f, 1f,
            0.5f, -0.5f, 0f, 1f, 1f,
            -0.5f, 0.5f, 0f, 0f, 0f,
            0.5f, -0.5f, 0f, 1f, 1f,
            0.5f, 0.5f, 0f, 1f, 0f
        )
    )

    private fun buildUnitCubeBuffer(): FloatBuffer {
        val d = floatArrayOf(
            // Front (+Z)
            -0.5f, -0.5f, 0.5f, 0f, 0f, 1f, 0.5f, -0.5f, 0.5f, 0f, 0f, 1f, 0.5f, 0.5f, 0.5f, 0f, 0f, 1f,
            -0.5f, -0.5f, 0.5f, 0f, 0f, 1f, 0.5f, 0.5f, 0.5f, 0f, 0f, 1f, -0.5f, 0.5f, 0.5f, 0f, 0f, 1f,
            // Back (-Z)
            0.5f, -0.5f, -0.5f, 0f, 0f, -1f, -0.5f, -0.5f, -0.5f, 0f, 0f, -1f, -0.5f, 0.5f, -0.5f, 0f, 0f, -1f,
            0.5f, -0.5f, -0.5f, 0f, 0f, -1f, -0.5f, 0.5f, -0.5f, 0f, 0f, -1f, 0.5f, 0.5f, -0.5f, 0f, 0f, -1f,
            // Left (-X)
            -0.5f, -0.5f, -0.5f, -1f, 0f, 0f, -0.5f, -0.5f, 0.5f, -1f, 0f, 0f, -0.5f, 0.5f, 0.5f, -1f, 0f, 0f,
            -0.5f, -0.5f, -0.5f, -1f, 0f, 0f, -0.5f, 0.5f, 0.5f, -1f, 0f, 0f, -0.5f, 0.5f, -0.5f, -1f, 0f, 0f,
            // Right (+X)
            0.5f, -0.5f, 0.5f, 1f, 0f, 0f, 0.5f, -0.5f, -0.5f, 1f, 0f, 0f, 0.5f, 0.5f, -0.5f, 1f, 0f, 0f,
            0.5f, -0.5f, 0.5f, 1f, 0f, 0f, 0.5f, 0.5f, -0.5f, 1f, 0f, 0f, 0.5f, 0.5f, 0.5f, 1f, 0f, 0f,
            // Top (+Y)
            -0.5f, 0.5f, 0.5f, 0f, 1f, 0f, 0.5f, 0.5f, 0.5f, 0f, 1f, 0f, 0.5f, 0.5f, -0.5f, 0f, 1f, 0f,
            -0.5f, 0.5f, 0.5f, 0f, 1f, 0f, 0.5f, 0.5f, -0.5f, 0f, 1f, 0f, -0.5f, 0.5f, -0.5f, 0f, 1f, 0f,
            // Bottom (-Y)
            -0.5f, -0.5f, -0.5f, 0f, -1f, 0f, 0.5f, -0.5f, -0.5f, 0f, -1f, 0f, 0.5f, -0.5f, 0.5f, 0f, -1f, 0f,
            -0.5f, -0.5f, -0.5f, 0f, -1f, 0f, 0.5f, -0.5f, 0.5f, 0f, -1f, 0f, -0.5f, -0.5f, 0.5f, 0f, -1f, 0f
        )
        return buildFloatBuffer(d)
    }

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
                float lit = mix(0.46 + diff * 0.44 + hemi * 0.16, 1.0, uUnlit);
                vec3 col = uColor.rgb * lit;
                float fog = clamp((vDepth - 18.0) / 52.0, 0.0, 0.68);
                col = mix(col, uFogColor, fog * (1.0 - uUnlit * 0.60));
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
                float fog = clamp((vDepth - 18.0) / 54.0, 0.0, 0.66);
                vec3 col = mix(tex.rgb, uFogColor, fog);
                gl_FragColor = vec4(col, tex.a * uAlpha);
            }
        """
    }
}
