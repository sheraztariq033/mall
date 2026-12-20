package com.example.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.MallItemType
import com.example.game.ForgeryResult
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.AccentMint
import com.example.ui.theme.AccentRed
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassSurface
import com.example.ui.theme.GlassSurfaceHigh
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun MatchRecapScreen(
    recap: MatchRecapData,
    onPublishFake: (ForgeryResult) -> Unit,
    onRematch: () -> Unit,
    onReturnHub: () -> Unit
) {
    var publishedIds by remember { mutableStateOf(setOf<String>()) }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(BgObsidian)
            .statusBarsPadding()
            .navigationBarsPadding()
            .displayCutoutPadding()
            .padding(18.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Left Column: Match Result & Rewards Summary
        GlassPanel(
            modifier = Modifier
                .weight(0.95f)
                .fillMaxHeight(),
            color = GlassSurfaceHigh,
            borderColor = (if (recap.won) AccentMint else AccentRed).copy(alpha = 0.45f),
            cornerRadius = 22.dp,
            contentPadding = PaddingValues(20.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusChip(
                            text = if (recap.won) "HEIST CLEARED" else "SECURITY WINS",
                            tint = if (recap.won) AccentMint else AccentRed
                        )
                        StatusChip(
                            text = "RANK ${recap.matchGrade}",
                            tint = AccentAmber
                        )
                        if (recap.isNewBestScore) {
                            StatusChip(
                                text = "NEW BEST!",
                                tint = AccentMint
                            )
                        }
                    }
                    Text(
                        text = if (recap.won) "Clean Getaway" else "Busted",
                        style = MaterialTheme.typography.displayLarge,
                        color = TextPrimary
                    )
                    Text(
                        text = recap.winnerLabel,
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextSecondary
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CompactStatTile("SCORE", "${recap.score}", AccentMint, Modifier.weight(1f))
                        CompactStatTile("BUCKS", "+${recap.bucksEarned}", AccentAmber, Modifier.weight(1f))
                        CompactStatTile("RP", "+${recap.rpDelta}", AccentBlue, Modifier.weight(1f))
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CompactStatTile("SWAPS", "${recap.swapsDone}", TextPrimary, Modifier.weight(1f))
                        CompactStatTile("MAX COMBO", "${recap.maxCombo}x", AccentAmber, Modifier.weight(1f))
                        CompactStatTile("ARRESTS", "${recap.arrestsDone}", AccentRed, Modifier.weight(1f))
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryPillButton(
                        text = if (recap.won) "Play Again" else "Try Again",
                        icon = Icons.Filled.Refresh,
                        accentStart = if (recap.won) AccentMint else AccentAmber,
                        accentEnd = if (recap.won) AccentMint else AccentAmber,
                        tag = "rematch_button",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onRematch
                    )
                    SecondaryGlassButton(
                        text = "Return to Lobby",
                        tag = "return_hub_button",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onReturnHub
                    )
                }
            }
        }

        // Right Column: Knockoff Gallery Comparison List
        GlassPanel(
            modifier = Modifier
                .weight(1.1f)
                .fillMaxHeight(),
            color = GlassSurface,
            cornerRadius = 22.dp,
            contentPadding = PaddingValues(16.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Match Knockoffs", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    StatusChip("${recap.fakesMade.size} DRAWN", tint = AccentAmber)
                }

                if (recap.fakesMade.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "No fakes drawn this match — swipe a vault item and head to a fitting room next round.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(recap.fakesMade) { fake ->
                            val realRes = when (fake.itemType) {
                                MallItemType.SNEAKER -> R.drawable.img_item_sneaker
                                MallItemType.HANDBAG -> R.drawable.img_item_handbag
                                MallItemType.WATCH -> R.drawable.img_item_watch
                            }
                            val key = fake.base64Jpeg.take(24)
                            val uploaded = key in publishedIds

                            GlassPanel(
                                color = GlassSurfaceHigh,
                                cornerRadius = 14.dp,
                                contentPadding = PaddingValues(10.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(fake.title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                        StatusChip(fake.grade.uppercase(), tint = AccentAmber)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Image(
                                            painter = painterResource(id = realRes),
                                            contentDescription = "Real luxury item",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(82.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                        )
                                        Image(
                                            bitmap = fake.bitmap.asImageBitmap(),
                                            contentDescription = "Your finger-drawn bootleg",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(82.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color.White)
                                                .border(1.dp, GlassBorder, RoundedCornerShape(10.dp))
                                        )
                                    }
                                    PrimaryPillButton(
                                        text = if (uploaded) "Published" else "Publish to Gallery",
                                        icon = Icons.Filled.CloudUpload,
                                        enabled = !uploaded,
                                        tag = "publish_fake_button",
                                        modifier = Modifier.fillMaxWidth(),
                                        onClick = {
                                            publishedIds = publishedIds + key
                                            onPublishFake(fake)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
