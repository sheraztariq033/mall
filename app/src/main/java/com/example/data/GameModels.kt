package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class MallItemType(val label: String, val priceLabel: String, val vaultZone: String) {
    SNEAKER("Vault High-Top", "$50,000", "WEST WING"),
    HANDBAG("Emerald Mini Tote", "$52,000", "EAST COUTURE"),
    WATCH("Crown Tourbillon", "$105,000", "WATCH VAULT"),
    CROWN("Imperial Ruby Crown", "$135,000", "COURTYARD"),
    PORTRAIT("Pop-Art Portrait", "$68,000", "POP-ART SALON"),
    VASE("Botanical Glass Vase", "$74,000", "ATRIUM GARDEN");

    companion object {
        fun fromRaw(raw: String): MallItemType =
            entries.firstOrNull { it.name == raw } ?: SNEAKER
    }
}

enum class ItemRarity(
    val label: String,
    val colorHex: Long,
    val lockRings: Int,
    val holdSeconds: Float
) {
    COMMON("COMMON", 0xFF9BA6B8, 0, 0f),
    RARE("RARE", 0xFF4DA3FF, 1, 1.0f),
    EPIC("EPIC", 0xFFB36CFF, 1, 1.35f),
    LEGENDARY("LEGENDARY", 0xFFFFB547, 2, 1.75f);

    companion object {
        fun fromRaw(raw: String): ItemRarity =
            entries.firstOrNull { it.name == raw } ?: COMMON
    }
}

data class LuxuryItemDef(
    val id: String,
    val name: String,
    val itemType: MallItemType,
    val rarity: ItemRarity,
    val valueDollars: Int,
    val wing: String,
    val accentHex: Long
) {
    val priceLabel: String get() = "$${valueDollars / 1000}K"
}

object LuxuryCatalog {
    val allItems: List<LuxuryItemDef> = listOf(
        // Common ($25K–$35K)
        LuxuryItemDef("item_air_vault", "Air Vault High", MallItemType.SNEAKER, ItemRarity.COMMON, 28000, "WEST WING", 0xFFFFB547),
        LuxuryItemDef("item_volt_runner", "Volt Runner 01", MallItemType.SNEAKER, ItemRarity.COMMON, 32000, "WEST WING", 0xFF2CE5A7),
        LuxuryItemDef("item_street_shades", "Chrome Shades", MallItemType.PORTRAIT, ItemRarity.COMMON, 25000, "WEST WING", 0xFF4DA3FF),
        LuxuryItemDef("item_gold_vinyl", "Gold Vinyl LP", MallItemType.PORTRAIT, ItemRarity.COMMON, 35000, "WEST WING", 0xFFFFC83D),
        // Rare ($48K–$55K)
        LuxuryItemDef("item_emerald_tote", "Emerald Mini Tote", MallItemType.HANDBAG, ItemRarity.RARE, 48000, "EAST WING", 0xFF2CE5A7),
        LuxuryItemDef("item_obsidian_clutch", "Obsidian Clutch", MallItemType.HANDBAG, ItemRarity.RARE, 52000, "EAST WING", 0xFFFF5468),
        LuxuryItemDef("item_perfume_urn", "Velvet Perfume Urn", MallItemType.VASE, ItemRarity.RARE, 55000, "ATRIUM", 0xFF9E7BFF),
        // Epic ($68K–$82K)
        LuxuryItemDef("item_pop_portrait", "Pop-Art Portrait", MallItemType.PORTRAIT, ItemRarity.EPIC, 68000, "WEST WING", 0xFFFF6EC7),
        LuxuryItemDef("item_botanical_vase", "Botanical Vase", MallItemType.VASE, ItemRarity.EPIC, 74000, "COURTYARD", 0xFF39D98A),
        LuxuryItemDef("item_sapphire_chrono", "Sapphire Chrono", MallItemType.WATCH, ItemRarity.EPIC, 82000, "EAST WING", 0xFF4DA3FF),
        // Legendary ($105K–$150K)
        LuxuryItemDef("item_crown_tourbillon", "Crown Tourbillon", MallItemType.WATCH, ItemRarity.LEGENDARY, 105000, "EAST WING", 0xFF00E5FF),
        LuxuryItemDef("item_golden_sneaker", "Golden Sneaker", MallItemType.SNEAKER, ItemRarity.LEGENDARY, 120000, "ATRIUM", 0xFFFFD166),
        LuxuryItemDef("item_ruby_crown", "Imperial Ruby Crown", MallItemType.CROWN, ItemRarity.LEGENDARY, 135000, "COURTYARD", 0xFFFF4D6D),
        LuxuryItemDef("item_starlight_tiara", "Starlight Tiara", MallItemType.CROWN, ItemRarity.LEGENDARY, 150000, "COURTYARD", 0xFFE2F1FF)
    )

    fun byId(id: String): LuxuryItemDef? = allItems.firstOrNull { it.id == id }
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
    MALL_COP("Mall Cop", "GUARD");

    fun toTeamString(): String = if (this == MALL_COP) "GUARD" else "THIEF"

    companion object {
        fun fromRaw(raw: String): MatchRole =
            entries.firstOrNull { it.name == raw } ?: RANDOM
    }
}

enum class ChatChannel(val wireName: String, val label: String) {
    ALL("ALL", "ALL"),
    GUARD_RADIO("GUARD_RADIO", "RADIO"),
    THIEF_TEAM("THIEF_TEAM", "SQUAD");

    companion object {
        fun fromRaw(raw: String): ChatChannel =
            entries.firstOrNull { it.wireName == raw } ?: ALL
    }
}

enum class PlayerEmote(val wireName: String, val label: String, val emoji: String) {
    NONE("", "", ""),
    WAVE("WAVE", "Wave", "👋"),
    DANCE("DANCE", "Dance", "💃"),
    LAUGH("LAUGH", "Laugh", "😂"),
    SELFIE("SELFIE", "Selfie", "🤳"),
    PHONE("PHONE", "Scroll", "📱"),
    LOOK("LOOK", "Peek", "👀"),
    SHRUG("SHRUG", "Shrug", "🤷"),
    SALUTE("SALUTE", "Salute", "🫡");

    companion object {
        fun fromRaw(raw: String): PlayerEmote =
            entries.firstOrNull { it.wireName == raw } ?: NONE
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

val THIEF_QUICK_CALLOUTS = listOf(
    QuickChatCallout("t_decoy", "Distracting Guards with decoy!", "DECOY"),
    QuickChatCallout("t_cracked", "Alarm case cracked — moving!", "OPEN"),
    QuickChatCallout("t_west", "Watch West Wing door!", "WEST"),
    QuickChatCallout("t_swap", "Fake swapped — blend in!", "SWAP"),
    QuickChatCallout("t_rescue", "Help jailbreak Security!", "FREE"),
    QuickChatCallout("t_exit", "Meet at Extraction Gate!", "EXIT")
)

val GUARD_QUICK_CALLOUTS = listOf(
    QuickChatCallout("g_fountain", "Suspect near Fountain!", "SPOT"),
    QuickChatCallout("g_west", "Sweeping West Wing!", "WEST"),
    QuickChatCallout("g_east", "Checking East Vaults!", "EAST"),
    QuickChatCallout("g_north", "Alarm at Courtyard!", "ALERT"),
    QuickChatCallout("g_fake", "Found a terrible fake!", "FAKE"),
    QuickChatCallout("g_backup", "Need backup on my ping!", "HELP")
)

val ALL_QUICK_CALLOUTS = listOf(
    QuickChatCallout("a_cool", "Just admiring the flowers!", "CHILL"),
    QuickChatCallout("a_hat", "Nice hat, totally not sus!", "LOL"),
    QuickChatCallout("a_selfie", "Selfie by the fountain!", "PIC"),
    QuickChatCallout("a_wrong", "Wrong arrest! Cameras rolling!", "OOOH")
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
    val maxPlayers: Long = 6L,
    val guardCount: Long = 2L,
    val thiefCount: Long = 4L,
    val botBackfill: Boolean = true,
    val mapSeed: Long = 1337L,
    val strikes: Long = 0L,
    val swappedCount: Long = 0L,
    val activeEvent: String = "NONE",
    val winner: String = "NONE",
    val alarmActive: Boolean = false,
    val alarmX: Double = 0.0,
    val alarmZ: Double = 0.0,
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
    val team: String = "THIEF",
    val ready: Boolean = false,
    val playerState: String = "ROAMING",
    val posX: Double = 0.0,
    val posZ: Double = 18.0,
    val yaw: Double = 0.0,
    val equippedHat: String = "hat_none",
    val outfitHex: String = "#2CE5A7",
    val isDisguised: Boolean = false,
    val carryingItemId: String = "",
    val carryingFake: Boolean = false,
    val emote: String = "",
    val pingX: Double = 0.0,
    val pingZ: Double = 0.0,
    val pingType: String = "",
    val lastHeartbeatMs: Long = 0L,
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
    val itemId: String = "item_air_vault",
    val itemType: String = "SNEAKER",
    val rarity: String = "COMMON",
    val vaultStatus: String = "REAL",
    val alarmTriggered: Boolean = false,
    val thiefUid: String = "",
    val forgeryGrade: String = "",
    val fakeImageBase64: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RoomMessage(
    @DocumentId val id: String = "",
    val messageId: String = "",
    val memberUids: List<String> = emptyList(),
    val channel: String = "ALL",
    val senderUid: String = "",
    val senderName: String = "",
    val senderTeam: String = "THIEF",
    val kind: String = "TEXT",
    val text: String = "",
    val pingX: Double = 0.0,
    val pingZ: Double = 0.0,
    @ServerTimestamp val createdAt: Timestamp? = null
)

sealed class UiState<out T> {
    data object Loading : UiState<Nothing>()
    data class Success<T>(val data: T) : UiState<T>()
    data class Error(val message: String) : UiState<Nothing>()
}
