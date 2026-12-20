package com.example.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.GalleryEntry
import com.example.data.MallItemType
import com.example.game.ForgeryBitmapHelper
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.AccentMint
import com.example.ui.theme.AccentRed
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassSurface
import com.example.ui.theme.GlassSurfaceHigh
import com.example.ui.theme.OnAccentDark
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun GalleryScreen(
    entries: List<GalleryEntry>,
    currentUserId: String,
    onVote: (GalleryEntry, String) -> Unit
) {
    var filterType by remember { mutableStateOf("ALL") }
    val shown = remember(entries, filterType) {
        if (filterType == "ALL") entries else entries.filter { it.itemType == filterType }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("ALL" to "All", "SNEAKER" to "Sneakers", "HANDBAG" to "Bags", "WATCH" to "Watches").forEach { (key, label) ->
                    val active = filterType == key
                    val shape = RoundedCornerShape(999.dp)
                    Box(
                        modifier = Modifier
                            .height(48.dp)
                            .clip(shape)
                            .background(if (active) AccentMint else GlassSurface)
                            .border(1.dp, if (active) AccentMint else GlassBorder, shape)
                            .clickable { filterType = key }
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (active) OnAccentDark else TextPrimary
                        )
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            StatusChip("FAKE GALLERY", tint = AccentBlue)
        }

        if (shown.isEmpty()) {
            GlassPanel(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp,
                contentPadding = PaddingValues(28.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.Brush, contentDescription = null, tint = AccentMint, modifier = Modifier.size(32.dp))
                    Text("No knockoffs uploaded yet", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text(
                        "Sketch a terrible fake inside a Fitting Room during a match and publish it from the recap screen.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 8.dp)
            ) {
                items(shown, key = { it.id }) { entry ->
                    val realRes = when (MallItemType.fromRaw(entry.itemType)) {
                        MallItemType.SNEAKER -> R.drawable.img_item_sneaker
                        MallItemType.HANDBAG -> R.drawable.img_item_handbag
                        MallItemType.WATCH -> R.drawable.img_item_watch
                        MallItemType.CROWN -> R.drawable.img_item_watch
                        MallItemType.PORTRAIT -> R.drawable.img_item_sneaker
                        MallItemType.VASE -> R.drawable.img_item_handbag
                    }
                    val fakeBmp = remember(entry.fakeImageBase64) {
                        ForgeryBitmapHelper.decodeBase64(entry.fakeImageBase64)
                    }
                    val hasVoted = currentUserId in entry.voterUids

                    GlassPanel(
                        cornerRadius = 16.dp,
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(entry.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary, maxLines = 1)
                                    Text("by ${entry.authorName}", style = MaterialTheme.typography.bodyMedium, color = TextSecondary, maxLines = 1)
                                }
                                StatusChip(entry.forgeryGrade.uppercase(), tint = AccentAmber)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(92.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .border(1.dp, GlassBorder, RoundedCornerShape(10.dp))
                                ) {
                                    Image(
                                        painter = painterResource(id = realRes),
                                        contentDescription = "Real luxury item",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    StatusChip(
                                        "REAL",
                                        tint = AccentAmber,
                                        bgColor = BgObsidian.copy(alpha = 0.78f),
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(4.dp)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(92.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.White)
                                        .border(1.dp, GlassBorder, RoundedCornerShape(10.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (fakeBmp != null) {
                                        Image(
                                            bitmap = fakeBmp.asImageBitmap(),
                                            contentDescription = "Finger-drawn fake",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(Icons.Filled.Brush, contentDescription = null, tint = AccentRed)
                                    }
                                    StatusChip(
                                        "${entry.matchScore}%",
                                        tint = AccentRed,
                                        bgColor = BgObsidian.copy(alpha = 0.80f),
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(4.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                GlassVoteButton("${entry.funniestVotes}", Icons.Filled.EmojiEmotions, AccentMint, !hasVoted, Modifier.weight(1f)) {
                                    onVote(entry, "funniestVotes")
                                }
                                GlassVoteButton("${entry.cursedVotes}", Icons.Filled.Warning, AccentRed, !hasVoted, Modifier.weight(1f)) {
                                    onVote(entry, "cursedVotes")
                                }
                                GlassVoteButton("${entry.masterVotes}", Icons.Filled.WorkspacePremium, AccentBlue, !hasVoted, Modifier.weight(1f)) {
                                    onVote(entry, "masterVotes")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassVoteButton(
    count: String,
    icon: ImageVector,
    tint: Color,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (enabled) GlassSurfaceHigh else GlassSurface)
            .border(1.dp, if (enabled) tint.copy(alpha = 0.42f) else GlassBorder, RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = if (enabled) tint else TextSecondary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(count, style = MaterialTheme.typography.labelSmall, color = if (enabled) TextPrimary else TextSecondary)
    }
}
