package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class MallItemType(val label: String, val priceLabel: String, val vaultZone: String) {
    SNEAKER("Vault High-Top", "$50,000", "SNEAKER VAULT"),
    HANDBAG("Emerald Mini Tote", "$65,000", "HYPE BAGS"),
    WATCH("Crown Tourbillon", "$80,000", "CROWN WATCHES");

    companion object {
        fun fromRaw(raw: String): MallItemType =
            entries.firstOrNull { it.name == raw } ?: SNEAKER
    }
}

enum class RankTier(val label: String, val minRp: Int, val colorHex: Long) {
    BRONZE("Bronze Hustler", 0, 0xFFCD7F32),
    SILVER("Silver Sneak", 250, 0xFFC0CBD8),
    GOLD("Gold Knockoff", 600, 0xFFFFC83D),
    PLATINUM("Platinum Forger", 1100, 0xFF00E5FF),
    DIAMOND("Diamond Phantom", 1800, 0xFFB36CFF),
    MYTHIC("Mythic Kingpin", 2600, 0xFFFF3B5C);

    companion object {
        fun fromRp(rp: Int): RankTier =
            entries.lastOrNull { rp >= it.minRp } ?: BRONZE

        fun fromRaw(raw: String): RankTier =
            entries.firstOrNull { it.name == raw } ?: BRONZE
    }

    fun nextTier(): RankTier? {
        val idx = entries.indexOf(this)
        return entries.getOrNull(idx + 1)
    }
}

enum class MatchRole(val label: String, val shortLabel: String) {
    RANDOM("Random Role", "AUTO"),
    BOOTLEGGER("Bootlegger", "THIEF"),
    MALL_COP("Mall Cop", "COP");

    companion object {
        fun fromRaw(raw: String): MatchRole =
            entries.firstOrNull { it.name == raw } ?: RANDOM
    }
}

enum class CosmeticCategory(val label: String) {
    HAT("HATS"),
    OUTFIT("OUTFITS"),
    SEGWAY("SEGWAYS"),
    BRUSH("BRUSHES"),
    ARREST_FX("ARREST FX")
}

data class CosmeticItem(
    val id: String,
    val name: String,
    val category: CosmeticCategory,
    val priceBucks: Int,
    val rarity: String,
    val accentHex: Long,
    val tagline: String
)

object CosmeticCatalog {
    val allItems: List<CosmeticItem> = listOf(
        // Hats
        CosmeticItem("hat_none", "Fresh Fade", CosmeticCategory.HAT, 0, "COMMON", 0xFF9BA6B8, "Classic undercover look"),
        CosmeticItem("hat_cone", "Traffic Cone", CosmeticCategory.HAT, 350, "RARE", 0xFFFF7A2E, "Mall construction chic"),
        CosmeticItem("hat_bucket", "Volt Bucket Hat", CosmeticCategory.HAT, 500, "EPIC", 0xFFC8FF00, "Instant hypebeast energy"),
        CosmeticItem("hat_siren", "Cop Siren Beanie", CosmeticCategory.HAT, 750, "LEGEND", 0xFFFF3B5C, "Blinks during stampedes"),
        // Outfits
        CosmeticItem("outfit_street", "Atrium Hoodie", CosmeticCategory.OUTFIT, 0, "COMMON", 0xFF00E5FF, "Standard expo drip"),
        CosmeticItem("outfit_gold", "24K Tracksuit", CosmeticCategory.OUTFIT, 650, "EPIC", 0xFFFFC83D, "Loud, risky, iconic"),
        CosmeticItem("outfit_ninja", "Velvet Stealth", CosmeticCategory.OUTFIT, 900, "LEGEND", 0xFFB36CFF, "Disappear in the VIP line"),
        // Segways
        CosmeticItem("segway_classic", "Mall Cruiser", CosmeticCategory.SEGWAY, 0, "COMMON", 0xFF9BA6B8, "Reliable patrol wheels"),
        CosmeticItem("segway_flamingo", "Neon Flamingo", CosmeticCategory.SEGWAY, 600, "RARE", 0xFFFF5EC4, "Maximum intimidation"),
        CosmeticItem("segway_gold", "Vault Chrome", CosmeticCategory.SEGWAY, 950, "LEGEND", 0xFFFFC83D, "Reflects panic flashes"),
        // Brushes
        CosmeticItem("brush_sharpie", "Thick Sharpie", CosmeticCategory.BRUSH, 0, "COMMON", 0xFF9BA6B8, "Bold sloppy marker strokes"),
        CosmeticItem("brush_glitter", "Glitter Spray", CosmeticCategory.BRUSH, 400, "RARE", 0xFF00E5FF, "Chaotic sparkle decoy"),
        CosmeticItem("brush_drip", "Neon Drip Paint", CosmeticCategory.BRUSH, 650, "EPIC", 0xFFC8FF00, "Looks wildly expensive"),
        CosmeticItem("brush_crayon", "Toddler Crayon", CosmeticCategory.BRUSH, 850, "LEGEND", 0xFFFF3B5C, "Certified cursed scribbles"),
        // Arrest FX
        CosmeticItem("fx_cuffs", "Zip Tie Snap", CosmeticCategory.ARREST_FX, 0, "COMMON", 0xFF9BA6B8, "Standard mall detention"),
        CosmeticItem("fx_confetti", "Confetti Cannon", CosmeticCategory.ARREST_FX, 450, "RARE", 0xFFFFC83D, "Viral arrest celebration"),
        CosmeticItem("fx_selfie", "Paparazzi Flash", CosmeticCategory.ARREST_FX, 800, "LEGEND", 0xFF00E5FF, "Instant trending clip")
    )

    val starterUnlocked: List<String> = allItems.filter { it.priceBucks == 0 }.map { it.id }

    fun byId(id: String): CosmeticItem? = allItems.firstOrNull { it.id == id }
}

data class DailyMission(
    val id: String,
    val title: String,
    val target: Int,
    val progress: Int,
    val rewardBucks: Int,
    val rewardRp: Int,
    val claimed: Boolean
)

data class QuickChatCallout(
    val id: String,
    val text: String,
    val shortTag: String
)

val QUICK_CHAT_CALLOUTS = listOf(
    QuickChatCallout("qc_guard", "Guard right behind you!", "DANGER"),
    QuickChatCallout("qc_swap", "Fake swapped — act cool!", "SWAP"),
    QuickChatCallout("qc_cursed", "My fake looks SO bad!", "LOL"),
    QuickChatCallout("qc_panic", "Crowd panic! Move NOW!", "RUSH"),
    QuickChatCallout("qc_jail", "Help me jailbreak!", "RESCUE"),
    QuickChatCallout("qc_freeze", "Freeze! Check that bag!", "COP")
)

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "SneakRookie",
    val bucks: Long = 600L,
    val gems: Long = 20L,
    val rp: Long = 100L,
    val rankTier: String = "BRONZE",
    val wins: Long = 0L,
    val matchesPlayed: Long = 0L,
    val cleanSwaps: Long = 0L,
    val jailbreaks: Long = 0L,
    val correctArrests: Long = 0L,
    val equippedHat: String = "hat_none",
    val equippedOutfit: String = "outfit_street",
    val equippedSegway: String = "segway_classic",
    val equippedBrush: String = "brush_sharpie",
    val equippedArrestFx: String = "fx_cuffs",
    val unlockedItems: List<String> = CosmeticCatalog.starterUnlocked,
    val missionDay: String = "",
    val missionSwaps: Long = 0L,
    val missionEscapes: Long = 0L,
    val missionArrests: Long = 0L,
    val claimedMissions: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun buildDailyMissions(): List<DailyMission> = listOf(
        DailyMission(
            id = "m_swap_2",
            title = "Swap 2 Display Cases with Fakes",
            target = 2,
            progress = missionSwaps.toInt().coerceAtMost(2),
            rewardBucks = 250,
            rewardRp = 60,
            claimed = "m_swap_2" in claimedMissions
        ),
        DailyMission(
            id = "m_escape_1",
            title = "Extract or Pull Off 1 Jailbreak",
            target = 1,
            progress = missionEscapes.toInt().coerceAtMost(1),
            rewardBucks = 300,
            rewardRp = 80,
            claimed = "m_escape_1" in claimedMissions
        ),
        DailyMission(
            id = "m_arrest_1",
            title = "Catch 1 Bootlegger as Mall Cop",
            target = 1,
            progress = missionArrests.toInt().coerceAtMost(1),
            rewardBucks = 275,
            rewardRp = 70,
            claimed = "m_arrest_1" in claimedMissions
        )
    )
}

@Keep
@IgnoreExtraProperties
data class LeaderboardEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val rankTier: String = "BRONZE",
    val rp: Long = 0L,
    val wins: Long = 0L,
    val cleanSwaps: Long = 0L,
    val equippedHat: String = "hat_none",
    val visibility: String = "PUBLIC",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GalleryEntry(
    @DocumentId val id: String = "",
    val authorUid: String = "",
    val authorName: String = "",
    val itemType: String = "SNEAKER",
    val title: String = "",
    val forgeryGrade: String = "",
    val matchScore: Long = 0L,
    val fakeImageBase64: String = "",
    val funniestVotes: Long = 0L,
    val cursedVotes: Long = 0L,
    val masterVotes: Long = 0L,
    val voterUids: List<String> = emptyList(),
    val visibility: String = "PUBLIC",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MatchRoom(
    @DocumentId val id: String = "",
    val roomCode: String = "",
    val hostUid: String = "",
    val status: String = "LOBBY",
    val memberUids: List<String> = emptyList(),
    val strikes: Long = 0L,
    val swappedCount: Long = 0L,
    val activeEvent: String = "NONE",
    val winner: String = "NONE",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RoomPlayer(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val memberUids: List<String> = emptyList(),
    val role: String = "RANDOM",
    val ready: Boolean = false,
    val playerState: String = "ROAMING",
    val posX: Double = 0.0,
    val posZ: Double = 0.0,
    val yaw: Double = 0.0,
    val equippedHat: String = "hat_none",
    val lastCallout: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class VaultCaseDoc(
    @DocumentId val id: String = "",
    val vaultId: String = "",
    val memberUids: List<String> = emptyList(),
    val itemType: String = "SNEAKER",
    val vaultStatus: String = "REAL",
    val thiefUid: String = "",
    val forgeryGrade: String = "",
    val fakeImageBase64: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

sealed class UiState<out T> {
    data object Loading : UiState<Nothing>()
    data class Success<T>(val data: T) : UiState<T>()
    data class Error(val message: String) : UiState<Nothing>()
}
