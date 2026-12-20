package com.example.game

import android.graphics.Bitmap
import com.example.data.ItemRarity
import com.example.data.MallItemType
import com.example.data.MatchRole
import com.example.data.PlayerEmote

enum class VaultState { REAL, STOLEN_EMPTY, SWAPPED, EXPOSED }
enum class ActorState { ROAMING, BLENDING, DRAWING, CARRIED, THROWN, JAILED, ESCAPED }
enum class NpcBehavior { STROLLING, ADMIRING_EXHIBIT, SITTING_BENCH, FOUNTAIN_LOOP, SELFIE, PANIC_RECORDING, STAMPEDE }
enum class MallEvent(val banner: String) {
    NONE(""),
    FLASH_SALE("FLASH SALE SWARM — FREE COVER"),
    SELFIE_WALL("VIP SELFIE WAVE — LIGHTS FLASHING"),
    LOCKDOWN("LOCKDOWN — EXTRACT AT EXIT GATES")
}
enum class ContextActionType {
    NONE, STEAL, DRAW_FAKE, SWAP_FAKE, STASH_LOOT, RETRIEVE_STASH, SEARCH_STASH,
    INSPECT_CASE, ARREST, THROW_JAIL, RESCUE, EXTRACT
}

data class ContextAction(
    val type: ContextActionType = ContextActionType.NONE,
    val targetId: String = "",
    val label: String = ""
)

data class SimStash(
    val spot: StashSpot,
    var hasItem: Boolean = false,
    var vaultId: String = "",
    var itemType: MallItemType? = null,
    var itemId: String = "",
    var itemLabel: String = "",
    var fakeResult: ForgeryResult? = null,
    var ownerId: String = ""
)

data class WorldMarker(
    val id: String,
    val label: String,
    val kind: String,
    val screenX: Float,
    val screenY: Float,
    val distMeters: Int,
    val isOffscreen: Boolean
)

data class SimVault(
    val spot: VaultSpot,
    var state: VaultState = VaultState.REAL,
    var thiefId: String = "",
    var forgeryGrade: String = "",
    var forgeryTitle: String = "",
    var matchScore: Int = 0,
    var alarmTriggered: Boolean = false,
    var fakeBitmap: Bitmap? = null,
    var fakeBase64: String = "",
    var textureDirty: Boolean = false
)

data class SimNpc(
    val id: Int,
    var x: Float,
    var z: Float,
    var vx: Float = 0f,
    var vz: Float = 0f,
    var yaw: Float,
    var goalX: Float,
    var goalZ: Float,
    var speed: Float,
    var walkPhase: Float,
    var speedNorm: Float = 0f,
    var heightScale: Float = 1f,
    val skinRgb: FloatArray,
    val hairRgb: FloatArray,
    val hoodieRgb: FloatArray,
    val pantsRgb: FloatArray,
    val shoeRgb: FloatArray,
    val hasBag: Boolean,
    val bagRgb: FloatArray,
    var behavior: NpcBehavior = NpcBehavior.STROLLING,
    var pauseTimer: Float = 0f,
    var stuckTimer: Float = 0f,
    var lastProgressX: Float = 0f,
    var lastProgressZ: Float = 0f,
    var panicTimer: Float = 0f,
    var flashCooldown: Float = 0f,
    var isFlashing: Boolean = false,
    var isSitting: Boolean = false
)

data class SimBot(
    val id: String,
    val name: String,
    val isCop: Boolean,
    var x: Float,
    var z: Float,
    var vx: Float = 0f,
    var vz: Float = 0f,
    var yaw: Float,
    var goalX: Float,
    var goalZ: Float,
    var state: ActorState = ActorState.ROAMING,
    var walkPhase: Float = 0f,
    var speedNorm: Float = 0f,
    var carryingRealType: MallItemType? = null,
    var carryingFake: Boolean = false,
    var actionCooldown: Float = 0f,
    var suspicionOnPlayer: Float = 0f,
    var stunTimer: Float = 0f,
    var investigateTimer: Float = 0f,
    var stuckTimer: Float = 0f,
    var lastCheckX: Float = 0f,
    var lastCheckZ: Float = 0f,
    val skinRgb: FloatArray,
    val hairRgb: FloatArray,
    val outfitRgb: FloatArray,
    val hatId: String,
    var lastBubble: String = "",
    var bubbleTimer: Float = 0f,
    var carryingBotId: String = "",
    var carryingPlayer: Boolean = false,
    var throwAnimTimer: Float = 0f,
    var emote: PlayerEmote = PlayerEmote.NONE,
    var emoteTimer: Float = 0f
)

data class RemoteHuman(
    val userId: String,
    val displayName: String,
    val isCop: Boolean,
    var x: Float,
    var z: Float,
    var yaw: Float,
    var targetX: Float,
    var targetZ: Float,
    var targetYaw: Float,
    var speedNorm: Float = 0f,
    var walkPhase: Float = 0f,
    var state: ActorState = ActorState.ROAMING,
    var hatId: String = "hat_none",
    var outfitRgb: FloatArray = floatArrayOf(0.17f, 0.90f, 0.65f),
    var isDisguised: Boolean = false,
    var carryingLoot: Boolean = false,
    var carryingFake: Boolean = false,
    var emote: PlayerEmote = PlayerEmote.NONE,
    var lastCallout: String = "",
    var bubbleTimer: Float = 0f
)

data class DecoyGadget(
    var x: Float,
    var z: Float,
    var timeLeft: Float
)

data class FlashFlareFx(
    val x: Float,
    val z: Float,
    var timeLeft: Float
)

data class AlarmUnlockState(
    val vaultId: String,
    val itemLabel: String,
    val rarity: ItemRarity,
    val ringsTotal: Int,
    var ringsCleared: Int = 0,
    var needleAngle: Float = 0f,
    var targetStart: Float = 1.6f,
    var targetWidth: Float = 0.85f,
    var speed: Float = 3.1f
)

data class TeamPingBeacon(
    val x: Float,
    val z: Float,
    val label: String,
    val isGuardTeam: Boolean,
    var timeLeft: Float
)

data class RadarBlip(
    val x: Float,
    val z: Float,
    val kind: String
)

data class MatchHudState(
    val running: Boolean = false,
    val timeRemainingSec: Int = 270,
    val role: MatchRole = MatchRole.BOOTLEGGER,
    val strikes: Int = 0,
    val maxStrikes: Int = 3,
    val swappedCount: Int = 0,
    val totalVaults: Int = 14,
    val playerState: ActorState = ActorState.ROAMING,
    val isBlending: Boolean = false,
    val isDisguised: Boolean = false,
    val canCopyDisguise: Boolean = false,
    val isSprinting: Boolean = false,
    val isCrouching: Boolean = false,
    val isGrounded: Boolean = true,
    val suspicionPercent: Int = 0,
    val decoyCooldownSec: Int = 0,
    val flareCooldownSec: Int = 0,
    val flashBlindAlpha: Float = 0f,
    val carryingItem: MallItemType? = null,
    val carryingItemLabel: String = "",
    val carryingFake: Boolean = false,
    val isConcealingPackage: Boolean = false,
    val playerCarryingName: String = "",
    val isBeingCarried: Boolean = false,
    val carriedByName: String = "",
    val isThrownToJail: Boolean = false,
    val activeStashCount: Int = 0,
    val activeEvent: MallEvent = MallEvent.NONE,
    val panicActive: Boolean = false,
    val sirenFlash: Float = 0f,
    val activeAlarmX: Float? = null,
    val activeAlarmZ: Float? = null,
    val activeEmote: PlayerEmote = PlayerEmote.NONE,
    val contextAction: ContextAction = ContextAction(),
    val unlockState: AlarmUnlockState? = null,
    val statusFeed: String = "Explore the Botanical Gallery & crack luxury cases.",
    val activeCallout: String = "",
    val calloutTimer: Float = 0f,
    val playerX: Float = 0f,
    val playerZ: Float = 26f,
    val playerYaw: Float = 0f,
    val noiseRadius: Float = 0f,
    val radarBlips: List<RadarBlip> = emptyList(),
    val worldMarkers: List<WorldMarker> = emptyList(),
    val inspectingVault: SimVault? = null,
    val showForgeryStudioFor: MallItemType? = null,
    val forgeryTargetVaultId: String = "",
    val showJailbreak: Boolean = false,
    val matchFinished: Boolean = false,
    val winnerLabel: String = "",
    val playerWon: Boolean = false,
    val swapsByPlayer: Int = 0,
    val jailbreaksByPlayer: Int = 0,
    val arrestsByPlayer: Int = 0,
    val totalLootValue: Int = 0,
    val earnedBucks: Int = 0,
    val rpDelta: Int = 0,
    val fakesMade: List<ForgeryResult> = emptyList()
)
