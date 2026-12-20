package com.example.ui

import android.opengl.GLSurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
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
import kotlin.math.hypot

@Composable
fun MatchScreen(
    role: MatchRole,
    profile: UserProfile,
    onMatchComplete: (MatchRecapData) -> Unit,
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
            audio = audio
        )
    }
    var hud by remember { mutableStateOf(simulation.snapshotHud()) }
    var glViewRef by remember { mutableStateOf<GLSurfaceView?>(null) }
    var showQuickChat by remember { mutableStateOf(false) }
    var showGameMenu by remember { mutableStateOf(false) }
    var showHowToPlay by remember { mutableStateOf(false) }
    var sfxOn by remember { mutableStateOf(audio.soundEnabled) }
    var hapticsOn by remember { mutableStateOf(audio.hapticsEnabled) }
    var radarVisible by remember { mutableStateOf(true) }
    var joyKnob by remember { mutableStateOf(Offset.Zero) }
    var completedSent by remember { mutableStateOf(false) }

    BackHandler {
        when {
            showHowToPlay -> showHowToPlay = false
            showQuickChat -> showQuickChat = false
            else -> showGameMenu = !showGameMenu
        }
    }

    DisposableEffect(lifecycleOwner, glViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glViewRef?.onResume()
                Lifecycle.Event.ON_PAUSE -> glViewRef?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(hud.matchFinished) {
        if (hud.matchFinished && !completedSent) {
            completedSent = true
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
                    fakesMade = hud.fakesMade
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
                        change.consume()
                        simulation.playerYaw -= dragAmount.x * 0.0056f
                        simulation.playerPitch = (simulation.playerPitch + dragAmount.y * 0.0030f).coerceIn(-0.08f, 0.72f)
                    }
                }
        )

        // TOP-LEFT: Minimal Translucent Status Pills + Feed Chip
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(start = 12.dp, top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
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
                if (hud.isBlending) {
                    StatusChip("BLEND", tint = AccentMint)
                }
                if (hud.carryingItem != null) {
                    StatusChip(
                        text = if (hud.carryingFake) "FAKE" else hud.carryingItem!!.name.take(4),
                        tint = if (hud.carryingFake) AccentMint else AccentAmber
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
                        .background(BgObsidian.copy(alpha = 0.62f))
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                ) {
                    Text(
                        hud.statusFeed,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary.copy(alpha = 0.90f),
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
                val center = Offset(size.width / 2 + joyKnob.x, size.height / 2 + joyKnob.y)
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
                    label = if (hud.isSprinting) "RUN" else "WALK",
                    active = hud.isSprinting,
                    activeTint = AccentAmber,
                    testTag = "sprint_button"
                ) { simulation.isSprinting = !simulation.isSprinting }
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
                    GlassRoundButton(
                        label = "SIREN",
                        bg = AccentBlue,
                        fg = OnAccentDark,
                        sizeDp = 56,
                        testTag = "cop_siren_button"
                    ) { simulation.triggerQuickChat("Freeze! Security inspection!") }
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
                    .padding(start = 12.dp, top = 74.dp)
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

        // Glass Pause Menu
        if (showGameMenu) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(BgObsidian.copy(alpha = 0.78f))
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                GlassPanel(
                    modifier = Modifier.widthIn(max = 420.dp),
                    color = GlassSurfaceFrosted,
                    cornerRadius = 22.dp,
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("Match Menu", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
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
                                icon = if (sfxOn) Icons.Filled.VolumeUp else Icons.Filled.VolumeOff,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    sfxOn = !sfxOn
                                    audio.soundEnabled = sfxOn
                                }
                            )
                            SecondaryGlassButton(
                                text = "Vibe: ${if (hapticsOn) "On" else "Off"}",
                                icon = Icons.Filled.Vibration,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    hapticsOn = !hapticsOn
                                    audio.hapticsEnabled = hapticsOn
                                }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SecondaryGlassButton(
                                text = "Map: ${if (radarVisible) "On" else "Off"}",
                                icon = Icons.Filled.Radar,
                                contentColor = if (radarVisible) AccentMint else TextSecondary,
                                modifier = Modifier.weight(1f),
                                onClick = { radarVisible = !radarVisible }
                            )
                            SecondaryGlassButton(
                                text = "Controls",
                                icon = Icons.Filled.HelpOutline,
                                modifier = Modifier.weight(1f),
                                onClick = { showHowToPlay = true }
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
                    modifier = Modifier.widthIn(max = 460.dp),
                    color = GlassSurfaceFrosted,
                    cornerRadius = 22.dp,
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("How to Play", style = MaterialTheme.typography.headlineMedium, color = AccentMint)
                        Text("1. Left stick moves your character with smooth momentum & physics. Drag anywhere on screen to orbit the 3rd-person camera.", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        Text("2. Tap JUMP to vault over crowds, RUN to sprint, and BLEND to act like a real shopper beside NPCs.", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        Text("3. Steal a display item, sketch a ridiculous knockoff inside a Fitting Room, swap it back, and escape through an Exit Gate.", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        Text("4. If caught by a Segway cop, crack the Security vent latch to break out and get a speed boost.", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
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
            .size(92.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(GlassSurfaceFrosted)
            .border(1.dp, GlassBorder, RoundedCornerShape(14.dp))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val scale = (size.width / 2.15f) / (MallWorld.HALF_SIZE + 2f)

            drawCircle(
                color = AccentMint.copy(alpha = 0.16f),
                radius = hud.noiseRadius * scale,
                center = Offset(cx, cy)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.12f),
                radius = size.width * 0.34f,
                style = Stroke(1.dp.toPx())
            )

            hud.radarBlips.forEach { blip ->
                val bx = cx + blip.x * scale
                val by = cy + blip.z * scale
                val (col, rad) = when (blip.kind) {
                    "VAULT_REAL" -> AccentAmber to 4.0f
                    "VAULT_FAKE" -> AccentMint to 4.2f
                    "VAULT_EXPOSED" -> AccentRed to 4.4f
                    "FIT" -> AccentBlue to 3.4f
                    "EXIT" -> AccentMint to 4.4f
                    "JAIL" -> AccentRed to 3.8f
                    "COP" -> AccentBlue to 4.5f
                    "BOT_THIEF" -> AccentAmber to 3.0f
                    else -> Color.White.copy(alpha = 0.28f) to 1.6f
                }
                drawCircle(color = col, radius = rad.dp.toPx() * 0.55f, center = Offset(bx, by))
            }

            val px = cx + hud.playerX * scale
            val pz = cy + hud.playerZ * scale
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
        Icon(icon, contentDescription = contentDescription, tint = fg, modifier = Modifier.size(24.dp))
    }
}
