package com.example.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.LocalPolice
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.TheaterComedy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CosmeticCatalog
import com.example.data.MatchRole
import com.example.data.MatchRoom
import com.example.data.RoomPlayer
import com.example.data.UserProfile
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.AccentMint
import com.example.ui.theme.AccentRed
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.DisplayMonoFamily
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassSurface
import com.example.ui.theme.GlassSurfaceHigh
import com.example.ui.theme.OnAccentDark
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale

@Composable
fun PlayLobbyScreen(
    profile: UserProfile,
    preferredRole: MatchRole,
    bestScore: Int = 0,
    onSelectRole: (MatchRole) -> Unit,
    onStartQuickMatch: () -> Unit,
    onCreateRoom: () -> Unit,
    onJoinRoom: (String) -> Unit
) {
    var joinCode by remember { mutableStateOf("") }
    var joinExpanded by remember { mutableStateOf(false) }

    val hatName = CosmeticCatalog.byId(profile.equippedHat)?.name ?: "Fresh Fade"
    val brushName = CosmeticCatalog.byId(profile.equippedBrush)?.name ?: "Thick Sharpie"

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Left Column: Wide Expo Arena Card + Loot Strip + Career Stats
        Column(
            modifier = Modifier
                .weight(1.28f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .border(1.dp, GlassBorder, RoundedCornerShape(18.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_mall_lobby_hero),
                    contentDescription = "Bootleg Mall Expo Arena",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, BgObsidian.copy(alpha = 0.86f))
                            )
                        )
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusChip("3RD PERSON", tint = AccentMint)
                    StatusChip("74+ NPCS", tint = AccentAmber)
                    StatusChip("6v2 HEIST", tint = AccentBlue)
                    if (bestScore > 0) {
                        StatusChip("BEST $bestScore", tint = AccentMint)
                    }
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(14.dp)
                ) {
                    Text("Grand Atrium Expo", style = MaterialTheme.typography.headlineLarge, color = TextPrimary)
                    Text(
                        "Loadout · $hatName  •  $brushName",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }

            // Loot Previews
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LootThumb(R.drawable.img_item_sneaker, "$50K", "Sneaker", Modifier.weight(1f))
                LootThumb(R.drawable.img_item_handbag, "$65K", "Handbag", Modifier.weight(1f))
                LootThumb(R.drawable.img_item_watch, "$80K", "Watch", Modifier.weight(1f))
            }

            // Compact Career Stats Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CompactStatTile("WINS", "${profile.wins}", AccentMint, Modifier.weight(1f))
                CompactStatTile("FAKES", "${profile.cleanSwaps}", AccentAmber, Modifier.weight(1f))
                CompactStatTile("ESCAPES", "${profile.jailbreaks}", AccentBlue, Modifier.weight(1f))
                CompactStatTile("ARRESTS", "${profile.correctArrests}", AccentRed, Modifier.weight(1f))
            }
        }

        // Right Column: Role Selector, Big Launch CTA, Online Squad Codes
        Column(
            modifier = Modifier
                .weight(0.95f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GlassPanel(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Preferred Role", style = MaterialTheme.typography.titleSmall, color = TextSecondary)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RoleSelectTile(
                            label = "Thief",
                            sub = "Draw & Swap",
                            icon = Icons.Filled.TheaterComedy,
                            selected = preferredRole == MatchRole.BOOTLEGGER,
                            accent = AccentMint,
                            tag = "role_bootlegger",
                            modifier = Modifier.weight(1f)
                        ) { onSelectRole(MatchRole.BOOTLEGGER) }
                        RoleSelectTile(
                            label = "Cop",
                            sub = "Segway",
                            icon = Icons.Filled.LocalPolice,
                            selected = preferredRole == MatchRole.MALL_COP,
                            accent = AccentBlue,
                            tag = "role_mall_cop",
                            modifier = Modifier.weight(1f)
                        ) { onSelectRole(MatchRole.MALL_COP) }
                        RoleSelectTile(
                            label = "Auto",
                            sub = "Random",
                            icon = Icons.Filled.Shuffle,
                            selected = preferredRole == MatchRole.RANDOM,
                            accent = AccentAmber,
                            tag = "role_random",
                            modifier = Modifier.weight(1f)
                        ) { onSelectRole(MatchRole.RANDOM) }
                    }
                }
            }

            PrimaryPillButton(
                text = "START HEIST",
                icon = Icons.Filled.PlayArrow,
                minHeight = 58.dp,
                tag = "start_match_button",
                modifier = Modifier.fillMaxWidth(),
                onClick = onStartQuickMatch
            )

            GlassPanel(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Squad Room Codes", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        StatusChip("ONLINE", tint = AccentBlue)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SecondaryGlassButton(
                            text = "Create",
                            icon = Icons.Filled.Add,
                            contentColor = AccentMint,
                            tag = "create_room_button",
                            modifier = Modifier.weight(1f),
                            onClick = onCreateRoom
                        )
                        SecondaryGlassButton(
                            text = "Join Code",
                            icon = Icons.Filled.Groups,
                            contentColor = AccentAmber,
                            tag = "toggle_join_room_button",
                            modifier = Modifier.weight(1f),
                            onClick = { joinExpanded = !joinExpanded }
                        )
                    }
                    if (joinExpanded) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = joinCode,
                                onValueChange = { if (it.length <= 4) joinCode = it.uppercase(Locale.US) },
                                placeholder = { Text("K9X2", color = TextMuted) },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = AccentMint,
                                    unfocusedBorderColor = GlassBorder,
                                    focusedContainerColor = BgObsidian,
                                    unfocusedContainerColor = BgObsidian,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("join_room_input")
                            )
                            PrimaryPillButton(
                                text = "Join",
                                enabled = joinCode.length == 4,
                                tag = "submit_join_room_button",
                                onClick = { onJoinRoom(joinCode) }
                            )
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                        Text(
                            "Host up to 8 friends with a 4-letter code. Bots fill empty slots.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SquadRoomLobbyScreen(
    room: MatchRoom?,
    players: List<RoomPlayer>,
    isHost: Boolean,
    onStartRoomMatch: () -> Unit,
    onLeaveRoom: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(BgObsidian)
            .statusBarsPadding()
            .navigationBarsPadding()
            .displayCutoutPadding()
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Left: 2-Column 8-Slot Squad Grid
        Column(
            modifier = Modifier
                .weight(1.45f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IconButton(
                    onClick = onLeaveRoom,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("leave_room_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(GlassSurfaceHigh)
                            .border(1.dp, GlassBorder, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Leave room", tint = TextPrimary)
                    }
                }
                Text("Squad Lobby", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                StatusChip("${players.size}/8 LIVE", tint = AccentMint)
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(8) { slot ->
                    val p = players.getOrNull(slot)
                    val isThiefSlot = slot < 6
                    GlassPanel(
                        color = if (p != null) GlassSurfaceHigh else GlassSurface,
                        borderColor = if (p != null) AccentMint.copy(alpha = 0.45f) else GlassBorder,
                        cornerRadius = 14.dp,
                        contentPadding = PaddingValues(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    Icons.Filled.Person,
                                    contentDescription = null,
                                    tint = if (p != null) AccentMint else TextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    p?.displayName ?: if (isThiefSlot) "AI Bootlegger" else "AI Mall Cop",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (p != null) TextPrimary else TextMuted,
                                    maxLines = 1
                                )
                            }
                            StatusChip(
                                text = p?.role ?: if (isThiefSlot) "THIEF" else "COP",
                                tint = if (isThiefSlot) AccentAmber else AccentBlue
                            )
                        }
                    }
                }
            }
        }

        // Right: Room Code & Launch Panel
        GlassPanel(
            modifier = Modifier
                .weight(0.75f)
                .fillMaxHeight(),
            cornerRadius = 20.dp,
            contentPadding = PaddingValues(20.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("ROOM CODE", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        room?.roomCode ?: "----",
                        fontFamily = DisplayMonoFamily,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.displayLarge,
                        color = AccentMint
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Share this code with friends to join the same heist lobby.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }

                PrimaryPillButton(
                    text = if (isHost) "LAUNCH HEIST" else "WAITING...",
                    icon = Icons.Filled.PlayArrow,
                    enabled = isHost || players.size <= 1,
                    minHeight = 54.dp,
                    tag = "launch_squad_match_button",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onStartRoomMatch
                )
            }
        }
    }
}

@Composable
private fun LootThumb(resId: Int, price: String, label: String, modifier: Modifier = Modifier) {
    GlassPanel(
        modifier = modifier,
        color = GlassSurface,
        cornerRadius = 12.dp,
        contentPadding = PaddingValues(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Image(
                painter = painterResource(id = resId),
                contentDescription = label,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp))
            )
            Column {
                Text(price, fontFamily = DisplayMonoFamily, style = MaterialTheme.typography.labelSmall, color = AccentAmber)
                Text(label, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, maxLines = 1)
            }
        }
    }
}

@Composable
private fun RoleSelectTile(
    label: String,
    sub: String,
    icon: ImageVector,
    selected: Boolean,
    accent: Color,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(if (selected) accent else GlassSurfaceHigh)
            .border(1.dp, if (selected) accent else GlassBorder, shape)
            .clickable { onClick() }
            .padding(vertical = 10.dp, horizontal = 6.dp)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = if (selected) OnAccentDark else TextPrimary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(3.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) OnAccentDark else TextPrimary,
            maxLines = 1
        )
        Text(
            sub,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) OnAccentDark.copy(alpha = 0.78f) else TextSecondary,
            maxLines = 1
        )
    }
}
