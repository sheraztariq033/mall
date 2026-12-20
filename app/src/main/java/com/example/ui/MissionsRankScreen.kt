package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.example.data.DailyMission
import com.example.data.LeaderboardEntry
import com.example.data.RankTier
import com.example.data.UserProfile
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.AccentMint
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.DisplayMonoFamily
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassSurface
import com.example.ui.theme.GlassSurfaceHigh
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun MissionsRankScreen(
    profile: UserProfile,
    leaderboard: List<LeaderboardEntry>,
    onClaimMission: (DailyMission) -> Unit
) {
    val tier = RankTier.fromRp(profile.rp.toInt())
    val nextTier = tier.nextTier()
    val progress = if (nextTier != null) {
        ((profile.rp - tier.minRp).toFloat() / (nextTier.minRp - tier.minRp).coerceAtLeast(1)).coerceIn(0f, 1f)
    } else 1f
    val missions = profile.buildDailyMissions()

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Left Column: Season Ladder + Daily Missions
        LazyColumn(
            modifier = Modifier
                .weight(1.1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 8.dp)
        ) {
            item {
                GlassPanel(
                    color = GlassSurfaceHigh,
                    borderColor = AccentMint.copy(alpha = 0.35f),
                    cornerRadius = 18.dp,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(AccentAmber.copy(alpha = 0.18f))
                                    .border(1.dp, AccentAmber.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = AccentAmber, modifier = Modifier.size(24.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                StatusChip("SEASON 01", tint = AccentBlue)
                                Spacer(Modifier.height(3.dp))
                                Text(tier.label, style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                                Text(
                                    if (nextTier != null) "${profile.rp} / ${nextTier.minRp} RP to ${nextTier.label}" else "${profile.rp} RP · MAX TIER",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(BgObsidian)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(progress.coerceAtLeast(0.05f))
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(AccentMint)
                            )
                        }
                    }
                }
            }

            item {
                Text("Daily Missions", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            }

            itemsIndexed(missions, key = { _, m -> m.id }) { _, mission ->
                val done = mission.progress >= mission.target
                GlassPanel(
                    color = if (mission.claimed) GlassSurface.copy(alpha = 0.65f) else GlassSurface,
                    borderColor = if (done && !mission.claimed) AccentMint.copy(alpha = 0.55f) else GlassBorder,
                    cornerRadius = 14.dp,
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.TaskAlt,
                            contentDescription = null,
                            tint = if (mission.claimed || done) AccentMint else TextSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(mission.title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                            Text(
                                "${mission.progress}/${mission.target} · +${mission.rewardBucks} Bucks · +${mission.rewardRp} RP",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AccentAmber
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        if (mission.claimed) {
                            StatusChip("DONE", tint = AccentMint)
                        } else {
                            PrimaryPillButton(
                                text = "Claim",
                                enabled = done,
                                onClick = { onClaimMission(mission) }
                            )
                        }
                    }
                }
            }
        }

        // Right Column: Global Leaderboard
        LazyColumn(
            modifier = Modifier
                .weight(0.9f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 8.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Global Leaderboard", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    StatusChip("TOP RP", tint = AccentAmber)
                }
            }

            if (leaderboard.isEmpty()) {
                item {
                    GlassPanel(cornerRadius = 14.dp, contentPadding = PaddingValues(16.dp)) {
                        Text(
                            "Finish a match to climb onto the Season Rank Leaderboard.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                }
            } else {
                itemsIndexed(leaderboard, key = { _, e -> e.id }) { idx, entry ->
                    val eTier = RankTier.fromRp(entry.rp.toInt())
                    val rankTint = when (idx) {
                        0 -> AccentAmber
                        1 -> AccentMint
                        2 -> AccentBlue
                        else -> TextSecondary
                    }
                    GlassPanel(
                        color = if (idx == 0) GlassSurfaceHigh else GlassSurface,
                        borderColor = if (idx < 3) rankTint.copy(alpha = 0.45f) else GlassBorder,
                        cornerRadius = 14.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Text(
                                    "#${idx + 1}",
                                    fontFamily = DisplayMonoFamily,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = rankTint,
                                    modifier = Modifier.width(34.dp)
                                )
                                Column {
                                    Text(entry.displayName, style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1)
                                    Text("${eTier.label} · ${entry.wins}W", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                                }
                            }
                            StatusChip("${entry.rp} RP", tint = rankTint)
                        }
                    }
                }
            }
        }
    }
}
