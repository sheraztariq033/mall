package com.example.ui

import android.opengl.GLSurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MusicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.MatchRole
import com.example.data.QUICK_CHAT_CALLOUTS
import com.example.data.UserProfile
import com.example.game.AudioFeedback
import com.example.game.ContextActionType
import com.example.game.GameSimulation
import com.example.game.MallEvent
import com.example.game.MallGlRenderer
import com.example.game.MallWorld
import com.example.game.MatchHudState
import com.example.game.SimVault
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.AccentMint
import com.example.ui.theme.AccentRed
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.DisplayMonoFamily
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassSurfaceFrosted
import com.example.ui.theme.GlassSurfaceHigh
import com.example.ui.theme.OnAccentDark
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

@Composable
fun MatchScreen(
    role: MatchRole,
    profile: UserProfile,
    onMatchComplete: (MatchRecapData) -> Unit,
    onRestartMatch: () -> Unit = {},
    onExitMatch: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val audio = remember { AudioFeedback(context) }
    val simulation = remember(role) {
        GameSimulation(
            playerRole = role,
            playerHat = profile.equippedHat,
            playerOutfit = profile.equippedOutfit,
            playerSegway = profile.equippedSegway,
            playerArrestFx = profile.equippedArrestFx,
            audio = audio
        )
    }
    var hud by remember { mutableStateOf(simulation.snapshotHud()) }
    var glViewRef by remember { mutableStateOf<GLSurfaceView?>(null) }
    var showQuickChat by remember { mutableStateOf(false) }
    var showGameMenu by remember { mutableStateOf(false) }
    var showHowToPlay by remember { mutableStateOf(false) }
    var sfxOn by remember { mutableStateOf(audio.soundEnabled) }
    var musicOn by remember { mutableStateOf(audio.musicEnabled) }
    var hapticsOn by remember { mutableStateOf(audio.hapticsEnabled) }
    var radarVisible by remember { mutableStateOf(true) }
    var joyKnob by remember { mutableStateOf(Offset.Zero) }
    var completedSent by remember { mutableStateOf(false) }
    var countdownStep by remember { mutableIntStateOf(3) }

    // Fast 3-2-1-GO intro countdown (skippable by tapping)
    LaunchedEffect(Unit) {
        for (n in 3 downTo 1) {
            if (countdownStep <= 0) break
            countdownStep = n
            audio.playCountdownTick(go = false)
            delay(520L)
        }
        if (countdownStep > 0) {
            countdownStep = 0
            audio.playCountdownTick(go = true)
        }
        audio.startBackgroundMusic()
    }

    // True simulation pause whenever menu, help, or intro countdown is active
    val isMatchPaused = showGameMenu || showHowToPlay || countdownStep > 0
    LaunchedEffect(isMatchPaused) {
        simulation.isPaused = isMatchPaused
        audio.setPaused(showGameMenu || showHowToPlay)
    }

    BackHandler {
        when {
            showHowToPlay -> showHowToPlay = false
            showQuickChat -> showQuickChat = false
            else -> showGameMenu = !showGameMenu
        }
    }

    DisposableEffect(audio) {
        onDispose {
            audio.release()
        }
    }

    DisposableEffect(lifecycleOwner, glViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    glViewRef?.onResume()
                    if (!showGameMenu && !showHowToPlay) audio.setPaused(false)
                }
                Lifecycle.Event.ON_PAUSE -> {
                    glViewRef?.onPause()
                    audio.setPaused(true)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(hud.matchFinished) {
        if (hud.matchFinished && !completedSent) {
            completedSent = true
            audio.setPaused(true)
            onMatchComplete(
                MatchRecapData(
                    won = hud.playerWon,
                    winnerLabel = hud.winnerLabel,
                    role = hud.role,
                    swapsDone = hud.swapsByPlayer,
                    jailbreaksDone = hud.jailbreaksByPlayer,
                    arrestsDone = hud.arrestsByPlayer,
                    bucksEarned = hud.earnedBucks,
                    rpDelta = hud.rpDelta,
                    fakesMade = hud.fakesMade,
                    score = hud.score,
                    maxCombo = hud.maxCombo,
                    matchGrade = hud.matchGrade
                )
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgObsidian)
    ) {
        // Full-Bleed Live 3rd-Person 3D OpenGL ES Viewport
        AndroidView(
            factory = { ctx ->
                GLSurfaceView(ctx).apply {
                    setEGLContextClientVersion(2)
                    val renderer = MallGlRenderer(simulation) { newState ->
                        post { hud = newState }
                    }
                    setRenderer(renderer)
                    renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                    glViewRef = this
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Smooth 3rd-Person Orbit Camera Drag Zone
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(simulation) {
                    detectDragGestures { change, dragAmount ->
                        if (simulation.isPaused) return@detectDragGestures
                        change.consume()
                        simulation.playerYaw -= dragAmount.x * 0.0056f
                        simulation.playerPitch = (simulation.playerPitch + dragAmount.y * 0.0030f).coerceIn(-0.08f, 0.72f)
                    }
                }
        )

        // Suspicion / Siren Danger Vignette Border
        val dangerAlpha = maxOf(hud.suspicionLevel * 0.48f, hud.sirenFlash * 0.36f).coerceIn(0f, 0.55f)
        if (dangerAlpha > 0.04f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color.Transparent, AccentRed.copy(alpha = dangerAlpha))
                        )
                    )
            )
        }

        // TOP-LEFT: Minimal Translucent Status Pills + Stamina + Objective Guidance
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(start = 12.dp, top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(GlassSurfaceFrosted)
                    .border(1.dp, GlassBorder, RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                val mins = hud.timeRemainingSec / 60
                val secs = hud.timeRemainingSec % 60
                val urgent = hud.timeRemainingSec <= 30

                StatusChip(
                    text = if (hud.role == MatchRole.MALL_COP) "COP" else "THIEF",
                    tint = if (hud.role == MatchRole.MALL_COP) AccentBlue else AccentMint
                )
                Text(
                    text = "%d:%02d".format(mins, secs),
                    fontFamily = DisplayMonoFamily,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (urgent) AccentRed else TextPrimary
                )
                Text(
                    text = "${hud.swappedCount}/${hud.totalVaults}",
                    fontFamily = DisplayMonoFamily,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelSmall,
                    color = AccentAmber
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (s in 0 until hud.maxStrikes) {
                        Icon(
                            Icons.Filled.Shield,
                            contentDescription = "Strike ${s + 1}",
                            tint = if (s < hud.strikes) AccentRed else Color.White.copy(alpha = 0.25f),
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
                StatusChip(
                    text = "${hud.score} PTS",
                    tint = AccentMint
                )
                if (hud.comboCount >= 2) {
                    StatusChip(text = "${hud.comboCount}x", tint = AccentAmber)
                }
                if (hud.isBlending) {
                    StatusChip("BLEND", tint = AccentMint)
                }
                if (hud.carryingItem != null) {
                    StatusChip(
                        text = if (hud.carryingFake) "FAKE" else hud.carryingItem!!.name.take(4),
                        tint = if (hud.carryingFake) AccentMint else AccentAmber
                    )
                }
                if (hud.activeBuffLabel.isNotEmpty()) {
                    StatusChip(
                        text = "${hud.activeBuffLabel} ${hud.activeBuffSec}s",
                        tint = AccentBlue
                    )
                }
            }

            // Sleek Stamina & Suspicion Meters
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(126.dp)
                        .height(7.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(BgObsidian.copy(alpha = 0.72f))
                        .border(0.75.dp, GlassBorder, RoundedCornerShape(999.dp))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth((hud.stamina / 100f).coerceIn(0f, 1f))
                            .height(7.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                when {
                                    hud.staminaExhausted -> AccentRed
                                    hud.stamina < 30f -> AccentAmber
                                    else -> AccentMint
                                }
                            )
                    )
                }
                if (hud.suspicionLevel > 0.08f) {
                    StatusChip(
                        text = "SPOTTED ${(hud.suspicionLevel * 100).toInt()}%",
                        tint = AccentRed,
                        bgColor = BgObsidian.copy(alpha = 0.78f)
                    )
                }
            }

            AnimatedVisibility(visible = hud.panicActive || hud.activeEvent != MallEvent.NONE) {
                val text = if (hud.panicActive) "STAMPEDE — PHONES OUT" else hud.activeEvent.banner
                StatusChip(
                    text = text,
                    tint = if (hud.panicActive) AccentRed else AccentAmber,
                    bgColor = GlassSurfaceFrosted
                )
            }
            if (hud.calloutTimer > 0f && hud.activeCallout.isNotBlank()) {
                StatusChip(text = hud.activeCallout, tint = AccentMint, bgColor = GlassSurfaceFrosted)
            } else if (hud.contextAction.type != ContextActionType.NONE) {
                StatusChip(text = hud.contextAction.label, tint = AccentMint, bgColor = GlassSurfaceFrosted)
            } else {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(BgObsidian.copy(alpha = 0.66f))
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                ) {
                    Text(
                        hud.objectiveHint.ifBlank { hud.statusFeed },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary.copy(alpha = 0.92f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // TOP-RIGHT: Compact Rounded Radar + Menu Icon Button
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(end = 12.dp, top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top
        ) {
            if (radarVisible) {
                GlassRadar(hud = hud)
            }
            IconButton(
                onClick = { showGameMenu = true },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("match_exit_button")
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(GlassSurfaceFrosted)
                        .border(1.dp, GlassBorder, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Menu, contentDescription = "Menu", tint = TextPrimary, modifier = Modifier.size(20.dp))
                }
            }
        }

        // BOTTOM-LEFT: Floating Translucent Virtual Thumbstick
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .displayCutoutPadding()
                .padding(start = 22.dp, bottom = 18.dp)
                .size(116.dp)
                .clip(CircleShape)
                .background(GlassSurfaceFrosted.copy(alpha = 0.56f))
                .border(1.dp, GlassBorder, CircleShape)
                .pointerInput(simulation) {
                    val maxR = size.width * 0.34f
                    detectDragGestures(
                        onDragEnd = {
                            joyKnob = Offset.Zero
                            simulation.moveInputX = 0f
                            simulation.moveInputY = 0f
                        },
                        onDragCancel = {
                            joyKnob = Offset.Zero
                            simulation.moveInputX = 0f
                            simulation.moveInputY = 0f
                        },
                        onDrag = { change, drag ->
                            change.consume()
                            val next = joyKnob + drag
                            val len = hypot(next.x, next.y)
                            val clamped = if (len > maxR) Offset(next.x / len * maxR, next.y / len * maxR) else next
                            joyKnob = clamped
                            simulation.moveInputX = clamped.x / maxR
                            simulation.moveInputY = clamped.y / maxR
                        }
                    )
                }
                .testTag("virtual_thumbstick"),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val baseCenter = Offset(size.width / 2f, size.height / 2f)
                drawCircle(
                    color = Color.White.copy(alpha = 0.12f),
                    radius = size.width * 0.34f,
                    center = baseCenter,
                    style = Stroke(width = 1.dp.toPx())
                )
                val center = Offset(baseCenter.x + joyKnob.x, baseCenter.y + joyKnob.y)
                drawCircle(color = AccentMint.copy(alpha = 0.85f), radius = 22.dp.toPx(), center = center)
                drawCircle(color = Color.White.copy(alpha = 0.70f), radius = 22.dp.toPx(), center = center, style = Stroke(width = 1.5.dp.toPx()))
            }
        }

        // BOTTOM-RIGHT: Ergonomic Landscape Thumb Cluster (PING, RUN, JUMP, BLEND/SIREN, ACT)
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .displayCutoutPadding()
                .padding(end = 20.dp, bottom = 18.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CompactHudChip(
                    icon = Icons.AutoMirrored.Filled.Chat,
                    label = "PING",
                    active = showQuickChat,
                    activeTint = AccentMint,
                    testTag = "quick_chat_button"
                ) { showQuickChat = !showQuickChat }

                CompactHudChip(
                    icon = Icons.AutoMirrored.Filled.DirectionsRun,
                    label = if (hud.staminaExhausted) "TIRED" else if (hud.isSprinting) "RUN" else "WALK",
                    active = hud.isSprinting,
                    activeTint = if (hud.staminaExhausted) AccentRed else AccentAmber,
                    testTag = "sprint_button"
                ) {
                    if (!hud.staminaExhausted) {
                        simulation.isSprinting = !simulation.isSprinting
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                if (hud.role == MatchRole.BOOTLEGGER) {
                    GlassRoundButton(
                        label = if (hud.isBlending) "NPC" else "BLEND",
                        bg = if (hud.isBlending) AccentMint else GlassSurfaceFrosted,
                        fg = if (hud.isBlending) OnAccentDark else TextPrimary,
                        sizeDp = 56,
                        testTag = "blend_button"
                    ) { simulation.toggleBlend() }
                } else {
                    val cd = hud.sirenCooldownSec
                    GlassRoundButton(
                        label = if (cd > 0) "${cd}s" else "SIREN",
                        bg = if (cd > 0) GlassSurfaceFrosted else AccentBlue,
                        fg = if (cd > 0) TextSecondary else OnAccentDark,
                        sizeDp = 56,
                        testTag = "cop_siren_button"
                    ) { simulation.triggerSirenPulse() }
                }

                GlassIconRoundButton(
                    icon = Icons.Filled.ArrowUpward,
                    contentDescription = "Jump",
                    bg = if (hud.isGrounded) GlassSurfaceFrosted else AccentMint.copy(alpha = 0.35f),
                    fg = TextPrimary,
                    sizeDp = 56,
                    testTag = "jump_button"
                ) { simulation.requestJump() }

                val hasAction = hud.contextAction.type != ContextActionType.NONE
                val actionLabel = when (hud.contextAction.type) {
                    ContextActionType.DRAW_FAKE -> "DRAW"
                    ContextActionType.SWAP_FAKE -> "SWAP"
                    ContextActionType.STEAL -> "STEAL"
                    ContextActionType.ARREST -> "CATCH"
                    ContextActionType.INSPECT_CASE -> "CHECK"
                    ContextActionType.RESCUE -> "FREE"
                    ContextActionType.EXTRACT -> "EXIT"
                    ContextActionType.NONE -> "ACT"
                }
                GlassRoundButton(
                    label = actionLabel,
                    bg = if (hasAction) AccentMint else GlassSurfaceFrosted,
                    fg = if (hasAction) OnAccentDark else TextSecondary,
                    sizeDp = 70,
                    testTag = "action_button"
                ) { simulation.triggerAction() }
            }
        }

        // Quick-Chat Glass Popup
        if (showQuickChat) {
            GlassPanel(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 22.dp, bottom = 160.dp)
                    .width(230.dp),
                color = GlassSurfaceFrosted,
                cornerRadius = 16.dp,
                contentPadding = PaddingValues(8.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    QUICK_CHAT_CALLOUTS.forEach { callout ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(GlassSurfaceHigh)
                                .clickable {
                                    simulation.triggerQuickChat(callout.text)
                                    showQuickChat = false
                                }
                                .padding(horizontal = 10.dp, vertical = 9.dp)
                        ) {
                            Text(callout.text, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        }
                    }
                }
            }
        }

        // Diegetic Cop Inspection Popup
        val inspecting = hud.inspectingVault
        if (inspecting != null) {
            InspectionGlassCard(
                vault = inspecting,
                onDismiss = { simulation.dismissInspect() },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 12.dp, top = 86.dp)
            )
        }

        // 15-Second Fitting Room Forgery Sketch Modal
        val forgeryItem = hud.showForgeryStudioFor
        if (forgeryItem != null) {
            ForgeryStudioOverlay(
                itemType = forgeryItem,
                equippedBrushId = profile.equippedBrush,
                onBrushTick = { audio.playBrushTick() },
                onSubmit = { result -> simulation.submitForgery(result) }
            )
        }

        // Security Office Vent Latch Jailbreak Modal
        if (hud.showJailbreak) {
            JailbreakOverlay(
                onLockClick = { hit -> audio.playLockpickClick(hit) },
                onEscaped = { simulation.completeJailbreak() }
            )
        }

        // Crisp 3-2-1 Match Intro Overlay (tap anywhere to skip)
        AnimatedVisibility(
            visible = countdownStep > 0 && !showGameMenu,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(BgObsidian.copy(alpha = 0.55f))
                    .clickable { countdownStep = 0 },
                contentAlignment = Alignment.Center
            ) {
                GlassPanel(
                    color = GlassSurfaceFrosted,
                    borderColor = AccentMint.copy(alpha = 0.55f),
                    cornerRadius = 24.dp,
                    contentPadding = PaddingValues(horizontal = 32.dp, vertical = 20.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusChip(
                            text = if (role == MatchRole.MALL_COP) "MALL SECURITY" else "BOOTLEGGER HEIST",
                            tint = if (role == MatchRole.MALL_COP) AccentBlue else AccentMint
                        )
                        Text(
                            text = "$countdownStep",
                            fontFamily = DisplayMonoFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 54.sp,
                            color = AccentAmber
                        )
                        Text(
                            text = hud.objectiveHint,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                }
            }
        }

        // Glass Pause Menu (truly pauses simulation!)
        if (showGameMenu) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(BgObsidian.copy(alpha = 0.78f))
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                GlassPanel(
                    modifier = Modifier.widthIn(max = 430.dp),
                    color = GlassSurfaceFrosted,
                    cornerRadius = 22.dp,
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Paused", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                            StatusChip("${hud.score} PTS · ${hud.matchGrade}", tint = AccentAmber)
                        }
                        PrimaryPillButton(
                            text = "Resume",
                            icon = Icons.Filled.PlayArrow,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { showGameMenu = false }
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SecondaryGlassButton(
                                text = "SFX: ${if (sfxOn) "On" else "Off"}",
                                icon = if (sfxOn) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    sfxOn = !sfxOn
                                    audio.soundEnabled = sfxOn
                                }
                            )
                            SecondaryGlassButton(
                                text = "Music: ${if (musicOn) "On" else "Off"}",
                                icon = if (musicOn) Icons.Filled.MusicNote else Icons.Filled.MusicOff,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    musicOn = !musicOn
                                    audio.musicEnabled = musicOn
                                }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SecondaryGlassButton(
                                text = "Vibe: ${if (hapticsOn) "On" else "Off"}",
                                icon = Icons.Filled.Vibration,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    hapticsOn = !hapticsOn
                                    audio.hapticsEnabled = hapticsOn
                                }
                            )
                            SecondaryGlassButton(
                                text = "Map: ${if (radarVisible) "On" else "Off"}",
                                icon = Icons.Filled.Radar,
                                contentColor = if (radarVisible) AccentMint else TextSecondary,
                                modifier = Modifier.weight(1f),
                                onClick = { radarVisible = !radarVisible }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SecondaryGlassButton(
                                text = "Controls",
                                icon = Icons.AutoMirrored.Filled.HelpOutline,
                                modifier = Modifier.weight(1f),
                                onClick = { showHowToPlay = true }
                            )
                            SecondaryGlassButton(
                                text = "Restart",
                                icon = Icons.Filled.Refresh,
                                contentColor = AccentAmber,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    showGameMenu = false
                                    onRestartMatch()
                                }
                            )
                        }
                        SecondaryGlassButton(
                            text = "Quit to Lobby",
                            icon = Icons.Filled.Close,
                            contentColor = AccentRed,
                            borderColor = AccentRed.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                showGameMenu = false
                                onExitMatch()
                            }
                        )
                    }
                }
            }
        }

        // How to Play Modal
        if (showHowToPlay) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(BgObsidian.copy(alpha = 0.85f))
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                GlassPanel(
                    modifier = Modifier.widthIn(max = 470.dp),
                    color = GlassSurfaceFrosted,
                    cornerRadius = 22.dp,
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("How to Play", style = MaterialTheme.typography.headlineMedium, color = AccentMint)
                        Text("1. Left stick moves with smooth momentum. Drag anywhere on screen to orbit the 3rd-person camera.", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        Text("2. Follow the glowing 3D beacon: Steal a display item, sketch a knockoff in a Fitting Room, swap it back, and escape through an Exit Gate.", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        Text("3. Watch your Stamina bar while sprinting. Grab glowing corridor power-ups (Espresso Speed, Smoke Cloak, VIP Pass) to outplay cops!", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        Text("4. Tap BLEND to cool down cop suspicion in crowds, or as Mall Cop tap SIREN for a speed pulse that reveals nearby thieves.", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        PrimaryPillButton(
                            text = "Got It",
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { showHowToPlay = false }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InspectionGlassCard(
    vault: SimVault,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassPanel(
        modifier = modifier.widthIn(max = 264.dp),
        color = GlassSurfaceFrosted,
        cornerRadius = 16.dp,
        contentPadding = PaddingValues(10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = vault.fakeBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Exposed fake",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = AccentAmber)
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("EXPOSED FAKE", style = MaterialTheme.typography.labelSmall, color = AccentRed)
                    Text(vault.forgeryTitle, style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        when {
                            vault.matchScore < 35 -> "Clearly drawn in 10 seconds..."
                            vault.matchScore < 65 -> "Suspicious knockoff!"
                            else -> "Wait — almost fooled me."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }
            SecondaryGlassButton(text = "Dismiss", modifier = Modifier.fillMaxWidth(), onClick = onDismiss)
        }
    }
}

@Composable
private fun GlassRadar(hud: MatchHudState) {
    Box(
        modifier = Modifier
            .size(96.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(GlassSurfaceFrosted)
            .border(1.dp, GlassBorder, RoundedCornerShape(14.dp))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val scale = (size.width / 2.15f) / (MallWorld.HALF_SIZE + 2f)

            // Subtle mall interior walls & partitions
            MallWorld.walls.forEach { w ->
                if (w.maxX - w.minX > 40f || w.maxZ - w.minZ > 40f) return@forEach
                val left = cx + w.minX * scale
                val top = cy + w.minZ * scale
                val rw = ((w.maxX - w.minX) * scale).coerceAtLeast(1.5f)
                val rh = ((w.maxZ - w.minZ) * scale).coerceAtLeast(1.5f)
                drawRect(
                    color = Color.White.copy(alpha = if (w.isGlass) 0.14f else 0.22f),
                    topLeft = Offset(left, top),
                    size = Size(rw, rh)
                )
            }

            val px = cx + hud.playerX * scale
            val pz = cy + hud.playerZ * scale

            // Noise radius centered accurately on the player!
            drawCircle(
                color = AccentMint.copy(alpha = 0.18f),
                radius = hud.noiseRadius * scale,
                center = Offset(px, pz)
            )

            // Player camera facing cone
            val coneLen = 14.dp.toPx()
            val fx = -sin(hud.playerYaw)
            val fz = -cos(hud.playerYaw)
            val rx = cos(hud.playerYaw)
            val rz = -sin(hud.playerYaw)
            val conePath = Path().apply {
                moveTo(px, pz)
                lineTo(px + (fx * coneLen + rx * coneLen * 0.45f), pz + (fz * coneLen + rz * coneLen * 0.45f))
                lineTo(px + (fx * coneLen - rx * coneLen * 0.45f), pz + (fz * coneLen - rz * coneLen * 0.45f))
                close()
            }
            drawPath(conePath, color = AccentMint.copy(alpha = 0.24f))

            hud.radarBlips.forEach { blip ->
                val bx = cx + blip.x * scale
                val by = cy + blip.z * scale
                val (col, rad) = when (blip.kind) {
                    "VAULT_REAL" -> AccentAmber to 4.0f
                    "VAULT_FAKE" -> AccentMint to 4.2f
                    "VAULT_EXPOSED" -> AccentRed to 4.4f
                    "FIT" -> AccentBlue to 3.4f
                    "EXIT" -> AccentMint to 4.4f
                    "PICKUP" -> Color(0xFFFFE066) to 3.4f
                    "JAIL" -> AccentRed to 3.8f
                    "COP" -> AccentBlue to 4.5f
                    "BOT_THIEF" -> AccentAmber to 3.0f
                    else -> Color.White.copy(alpha = 0.26f) to 1.5f
                }
                drawCircle(color = col, radius = rad.dp.toPx() * 0.55f, center = Offset(bx, by))
            }

            drawCircle(color = AccentMint, radius = 3.8.dp.toPx(), center = Offset(px, pz))
            drawCircle(color = Color.White, radius = 3.8.dp.toPx(), center = Offset(px, pz), style = Stroke(1.2.dp.toPx()))
        }
    }
}

@Composable
private fun CompactHudChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    activeTint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) activeTint else GlassSurfaceFrosted)
            .border(1.dp, if (active) activeTint else GlassBorder, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, contentDescription = label, tint = if (active) OnAccentDark else TextPrimary, modifier = Modifier.size(16.dp))
        Text(
            label,
            fontFamily = DisplayMonoFamily,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) OnAccentDark else TextPrimary
        )
    }
}

@Composable
private fun GlassRoundButton(
    label: String,
    bg: Color,
    fg: Color,
    sizeDp: Int,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, if (fg == OnAccentDark) bg else GlassBorder, CircleShape)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = DisplayMonoFamily,
            fontWeight = FontWeight.Bold,
            fontSize = if (sizeDp >= 68) 12.sp else 10.sp,
            color = fg,
            maxLines = 1
        )
    }
}

@Composable
private fun GlassIconRoundButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    bg: Color,
    fg: Color,
    sizeDp: Int,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, GlassBorder, CircleShape)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDescription, tint = fg, modifier = Modifier.size(22.dp))
    }
}
