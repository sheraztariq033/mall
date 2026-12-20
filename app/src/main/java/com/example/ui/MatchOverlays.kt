package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ALL_QUICK_CALLOUTS
import com.example.data.ChatChannel
import com.example.data.GUARD_QUICK_CALLOUTS
import com.example.data.MatchRole
import com.example.data.PlayerEmote
import com.example.data.RoomMessage
import com.example.data.THIEF_QUICK_CALLOUTS
import com.example.game.AlarmUnlockState
import com.example.game.WorldMarker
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
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun AlarmUnlockOverlay(
    state: AlarmUnlockState,
    onTapCrack: () -> Unit,
    onCancel: () -> Unit
) {
    val rarityColor = Color(state.rarity.colorHex)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgObsidian.copy(alpha = 0.68f))
            .displayCutoutPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        GlassPanel(
            modifier = Modifier.width(340.dp),
            color = GlassSurfaceFrosted,
            borderColor = rarityColor.copy(alpha = 0.65f),
            cornerRadius = 22.dp,
            contentPadding = PaddingValues(18.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusChip(text = state.rarity.label, tint = rarityColor)
                    Text(
                        text = "${state.ringsCleared}/${state.ringsTotal} LOCKS",
                        fontFamily = DisplayMonoFamily,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentMint
                    )
                }

                Text(
                    text = state.itemLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Box(
                    modifier = Modifier
                        .size(164.dp)
                        .clickable(onClick = onTapCrack)
                        .testTag("alarm_lock_ring"),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val strokeW = 14.dp.toPx()
                        val pad = strokeW / 2f + 6.dp.toPx()
                        val arcSize = Size(size.width - pad * 2f, size.height - pad * 2f)
                        val topLeft = Offset(pad, pad)
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val radius = arcSize.width / 2f

                        drawArc(
                            color = Color.White.copy(alpha = 0.14f),
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(strokeW)
                        )

                        val startDeg = (state.targetStart * 180f / PI.toFloat())
                        val sweepDeg = (state.targetWidth * 180f / PI.toFloat())
                        drawArc(
                            color = AccentMint,
                            startAngle = startDeg,
                            sweepAngle = sweepDeg,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(strokeW, cap = StrokeCap.Round)
                        )

                        val nx = cx + cos(state.needleAngle) * radius
                        val ny = cy + sin(state.needleAngle) * radius
                        drawCircle(color = AccentAmber, radius = 9.dp.toPx(), center = Offset(nx, ny))
                        drawCircle(color = Color.White, radius = 4.dp.toPx(), center = Offset(nx, ny))
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.LockOpen, contentDescription = "Crack lock", tint = AccentMint, modifier = Modifier.size(28.dp))
                        Text(
                            "TAP IN GREEN",
                            fontFamily = DisplayMonoFamily,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SecondaryGlassButton(
                        text = "Cancel",
                        modifier = Modifier.weight(0.85f),
                        tag = "alarm_lock_cancel_button",
                        onClick = onCancel
                    )
                    PrimaryPillButton(
                        text = "CRACK",
                        icon = Icons.Filled.LockOpen,
                        minHeight = 48.dp,
                        modifier = Modifier.weight(1.2f),
                        tag = "alarm_lock_crack_button",
                        onClick = onTapCrack
                    )
                }
            }
        }
    }
}

@Composable
fun TeamCommsDrawer(
    role: MatchRole,
    messages: List<RoomMessage>,
    currentUserId: String,
    isLiveRoom: Boolean,
    onSendText: (ChatChannel, String) -> Unit,
    onSendQuickChat: (ChatChannel, String) -> Unit,
    onPingHere: (ChatChannel) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val teamChannel = if (role == MatchRole.MALL_COP) ChatChannel.GUARD_RADIO else ChatChannel.THIEF_TEAM
    val teamLabel = if (role == MatchRole.MALL_COP) "RADIO" else "SQUAD"
    val teamTint = if (role == MatchRole.MALL_COP) AccentBlue else AccentMint
    var selectedChannel by remember(role) { mutableStateOf(teamChannel) }
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    val visibleMessages = remember(messages, selectedChannel) {
        messages.filter { msg ->
            when (selectedChannel) {
                ChatChannel.ALL -> msg.channel == ChatChannel.ALL.wireName
                ChatChannel.GUARD_RADIO -> msg.channel == ChatChannel.GUARD_RADIO.wireName
                ChatChannel.THIEF_TEAM -> msg.channel == ChatChannel.THIEF_TEAM.wireName
            }
        }
    }

    LaunchedEffect(visibleMessages.size) {
        if (visibleMessages.isNotEmpty()) {
            listState.animateScrollToItem(visibleMessages.lastIndex)
        }
    }

    val quickCallouts = when (selectedChannel) {
        ChatChannel.ALL -> ALL_QUICK_CALLOUTS
        ChatChannel.GUARD_RADIO -> GUARD_QUICK_CALLOUTS
        ChatChannel.THIEF_TEAM -> THIEF_QUICK_CALLOUTS
    }

    GlassPanel(
        modifier = modifier
            .statusBarsPadding()
            .navigationBarsPadding()
            .displayCutoutPadding()
            .width(308.dp)
            .fillMaxHeight()
            .padding(vertical = 10.dp, horizontal = 8.dp),
        color = GlassSurfaceFrosted.copy(alpha = 0.94f),
        borderColor = GlassBorder,
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(12.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Comms", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    StatusChip(
                        text = if (isLiveRoom) "LIVE" else "LOCAL",
                        tint = if (isLiveRoom) AccentMint else AccentAmber
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("comms_close_button")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Close comms", tint = TextPrimary)
                }
            }

            // Channel Tabs (strictly isolates team channel by role)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ChannelTabPill(
                    label = teamLabel,
                    selected = selectedChannel == teamChannel,
                    accent = teamTint,
                    tag = "comms_tab_team",
                    modifier = Modifier.weight(1f)
                ) { selectedChannel = teamChannel }
                ChannelTabPill(
                    label = "ALL CHAT",
                    selected = selectedChannel == ChatChannel.ALL,
                    accent = AccentAmber,
                    tag = "comms_tab_all",
                    modifier = Modifier.weight(1f)
                ) { selectedChannel = ChatChannel.ALL }
            }

            // Live Scrollable Feed
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(BgObsidian.copy(alpha = 0.56f))
                    .border(1.dp, GlassBorder.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                    .padding(8.dp)
            ) {
                if (visibleMessages.isEmpty()) {
                    Text(
                        text = if (selectedChannel == ChatChannel.ALL) {
                            "Public channel — everyone sees this."
                        } else {
                            "Private ${teamLabel.lowercase()} channel — only your team sees this."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                        modifier = Modifier.align(Alignment.Center)
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(visibleMessages, key = { it.messageId.ifBlank { "${it.senderUid}_${it.text}_${it.hashCode()}" } }) { msg ->
                            val isMine = msg.senderUid == currentUserId
                            val tagColor = when {
                                msg.kind == "PING" -> AccentRed
                                msg.senderTeam == "GUARD" -> AccentBlue
                                else -> AccentMint
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isMine) tagColor.copy(alpha = 0.16f) else GlassSurfaceHigh.copy(alpha = 0.72f))
                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        msg.senderName.ifBlank { "Player" },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tagColor,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                    if (msg.kind == "PING" || msg.kind == "EMOTE") {
                                        Text(
                                            msg.kind,
                                            fontFamily = DisplayMonoFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AccentAmber,
                                            fontSize = 9.sp
                                        )
                                    }
                                }
                                Text(
                                    msg.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary
                                )
                            }
                        }
                    }
                }
            }

            // Quick Callouts + 1-Tap Ping Here
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AccentRed.copy(alpha = 0.22f))
                        .border(1.dp, AccentRed.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                        .clickable { onPingHere(selectedChannel) }
                        .padding(horizontal = 10.dp)
                        .testTag("comms_ping_here_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Filled.Place, contentDescription = "Ping location", tint = AccentRed, modifier = Modifier.size(16.dp))
                        Text("PING", fontFamily = DisplayMonoFamily, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall, color = AccentRed)
                    }
                }
                quickCallouts.forEach { callout ->
                    Box(
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(GlassSurfaceHigh)
                            .border(1.dp, GlassBorder, RoundedCornerShape(12.dp))
                            .clickable { onSendQuickChat(selectedChannel, callout.text) }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            callout.shortTag,
                            fontFamily = DisplayMonoFamily,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary
                        )
                    }
                }
            }

            // Short Typed Text Input + Send
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { if (it.length <= 100) draft = it },
                    placeholder = { Text("Message...", color = TextMuted, maxLines = 1) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = teamTint,
                        unfocusedBorderColor = GlassBorder,
                        focusedContainerColor = BgObsidian,
                        unfocusedContainerColor = BgObsidian,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("comms_text_input")
                )
                IconButton(
                    onClick = {
                        val text = draft.trim()
                        if (text.isNotEmpty()) {
                            onSendText(selectedChannel, text)
                            draft = ""
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (draft.isNotBlank()) teamTint else GlassSurfaceHigh)
                        .testTag("comms_send_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send message",
                        tint = if (draft.isNotBlank()) OnAccentDark else TextMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ChannelTabPill(
    label: String,
    selected: Boolean,
    accent: Color,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) accent else GlassSurfaceHigh)
            .border(1.dp, if (selected) accent else GlassBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontFamily = DisplayMonoFamily,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) OnAccentDark else TextPrimary,
            maxLines = 1
        )
    }
}

@Composable
fun EmoteStripPopup(
    onPickEmote: (PlayerEmote) -> Unit,
    modifier: Modifier = Modifier
) {
    val emotes = remember { PlayerEmote.entries.filter { it != PlayerEmote.NONE } }
    GlassPanel(
        modifier = modifier.widthIn(max = 420.dp),
        color = GlassSurfaceFrosted,
        cornerRadius = 999.dp,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            emotes.forEach { emote ->
                Column(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(48.dp)
                        .widthIn(min = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(GlassSurfaceHigh)
                        .clickable { onPickEmote(emote) }
                        .padding(horizontal = 8.dp)
                        .testTag("emote_${emote.wireName.lowercase()}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(emote.emoji, fontSize = 18.sp, lineHeight = 18.sp)
                    Text(
                        text = emote.label.uppercase().take(6),
                        fontFamily = DisplayMonoFamily,
                        fontSize = 8.sp,
                        lineHeight = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun WorldMarkersOverlay(
    markers: List<WorldMarker>,
    modifier: Modifier = Modifier
) {
    if (markers.isEmpty()) return
    val density = LocalDensity.current
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }

        markers.forEach { marker ->
            val (accent, bgAlpha, isBubble) = when (marker.kind) {
                "EXIT" -> Triple(AccentMint, 0.84f, false)
                "JAIL" -> Triple(AccentRed, 0.88f, false)
                "FIT" -> Triple(AccentBlue, 0.84f, false)
                "STASH" -> Triple(AccentAmber, 0.84f, false)
                "EMOTE" -> Triple(AccentAmber, 0.90f, true)
                "BUBBLE" -> Triple(TextPrimary, 0.86f, true)
                else -> Triple(TextSecondary, 0.78f, false)
            }
            val text = if (isBubble || marker.distMeters <= 0) {
                marker.label
            } else {
                "${marker.label} ${marker.distMeters}m"
            }
            val halfW = with(density) { (if (isBubble) 56.dp else 44.dp).toPx() }
            val halfH = with(density) { 14.dp.toPx() }
            val xPx = (marker.screenX * widthPx - halfW).roundToInt()
            val yPx = (marker.screenY * heightPx - halfH).roundToInt()

            Box(
                modifier = Modifier
                    .offset { IntOffset(xPx, yPx) }
                    .clip(RoundedCornerShape(999.dp))
                    .background(BgObsidian.copy(alpha = bgAlpha))
                    .border(
                        width = if (marker.isOffscreen) 1.5.dp else 1.dp,
                        color = accent.copy(alpha = if (marker.isOffscreen) 0.95f else 0.70f),
                        shape = RoundedCornerShape(999.dp)
                    )
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (marker.isOffscreen && !isBubble) "▸ $text" else text,
                    fontFamily = if (isBubble) MaterialTheme.typography.labelSmall.fontFamily else DisplayMonoFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (isBubble) 11.sp else 10.sp,
                    color = if (marker.kind == "BUBBLE") TextPrimary else accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

