package com.example.ui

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
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Style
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
import androidx.compose.ui.unit.dp
import com.example.data.CosmeticCatalog
import com.example.data.CosmeticCategory
import com.example.data.CosmeticItem
import com.example.data.UserProfile
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.AccentMint
import com.example.ui.theme.AccentRed
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassSurface
import com.example.ui.theme.GlassSurfaceHigh
import com.example.ui.theme.OnAccentDark
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun ArmoryScreen(
    profile: UserProfile,
    onBuyOrEquip: (CosmeticItem) -> Unit
) {
    var selectedCategory by remember { mutableStateOf(CosmeticCategory.HAT) }
    val filtered = remember(selectedCategory) {
        CosmeticCatalog.allItems.filter { it.category == selectedCategory }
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
                CosmeticCategory.entries.forEach { cat ->
                    val active = cat == selectedCategory
                    val shape = RoundedCornerShape(999.dp)
                    Box(
                        modifier = Modifier
                            .height(48.dp)
                            .clip(shape)
                            .background(if (active) AccentMint else GlassSurface)
                            .border(1.dp, if (active) AccentMint else GlassBorder, shape)
                            .clickable { selectedCategory = cat }
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            cat.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (active) OnAccentDark else TextPrimary
                        )
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            StatusChip("ARMORY", tint = AccentAmber)
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 8.dp)
        ) {
            items(filtered, key = { it.id }) { item ->
                val isOwned = item.id in profile.unlockedItems
                val isEquipped = when (item.category) {
                    CosmeticCategory.HAT -> profile.equippedHat == item.id
                    CosmeticCategory.OUTFIT -> profile.equippedOutfit == item.id
                    CosmeticCategory.SEGWAY -> profile.equippedSegway == item.id
                    CosmeticCategory.BRUSH -> profile.equippedBrush == item.id
                    CosmeticCategory.ARREST_FX -> profile.equippedArrestFx == item.id
                }
                val rarityColor = when (item.rarity) {
                    "LEGEND" -> AccentRed
                    "EPIC" -> AccentBlue
                    "RARE" -> AccentMint
                    else -> TextSecondary
                }
                val icon = when (item.category) {
                    CosmeticCategory.HAT -> Icons.Filled.Style
                    CosmeticCategory.OUTFIT -> Icons.Filled.Checkroom
                    CosmeticCategory.SEGWAY -> Icons.AutoMirrored.Filled.DirectionsBike
                    CosmeticCategory.BRUSH -> Icons.Filled.Brush
                    CosmeticCategory.ARREST_FX -> Icons.Filled.FlashOn
                }

                GlassPanel(
                    color = if (isEquipped) GlassSurfaceHigh else GlassSurface,
                    borderColor = if (isEquipped) AccentMint.copy(alpha = 0.65f) else GlassBorder,
                    cornerRadius = 16.dp,
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(rarityColor.copy(alpha = 0.14f))
                                .border(1.dp, rarityColor.copy(alpha = 0.40f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(icon, contentDescription = item.name, tint = rarityColor, modifier = Modifier.size(24.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(item.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary, maxLines = 1)
                                StatusChip(item.rarity, tint = rarityColor)
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(item.tagline, style = MaterialTheme.typography.bodyMedium, color = TextSecondary, maxLines = 1)
                        }
                        Spacer(Modifier.width(8.dp))
                        if (isEquipped) {
                            StatusChip("ON", tint = AccentMint, icon = Icons.Filled.CheckCircle)
                        } else if (isOwned) {
                            SecondaryGlassButton(
                                text = "Equip",
                                contentColor = AccentMint,
                                borderColor = AccentMint.copy(alpha = 0.45f),
                                tag = "armory_btn_${item.id}",
                                onClick = { onBuyOrEquip(item) }
                            )
                        } else {
                            PrimaryPillButton(
                                text = "${item.priceBucks}",
                                icon = Icons.Filled.AttachMoney,
                                accentStart = AccentAmber,
                                accentEnd = AccentAmber,
                                enabled = profile.bucks >= item.priceBucks,
                                tag = "armory_btn_${item.id}",
                                onClick = { onBuyOrEquip(item) }
                            )
                        }
                    }
                }
            }
        }
    }
}
