package com.example.ui

import android.graphics.Color as AndroidColor
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BootlegRepository
import com.example.data.ChatChannel
import com.example.data.CosmeticCatalog
import com.example.data.CosmeticCategory
import com.example.data.CosmeticItem
import com.example.data.DailyMission
import com.example.data.GalleryEntry
import com.example.data.LeaderboardEntry
import com.example.data.MallItemType
import com.example.data.MatchRole
import com.example.data.MatchRoom
import com.example.data.RankTier
import com.example.data.RoomMessage
import com.example.data.RoomPlayer
import com.example.data.UserProfile
import com.example.data.VaultCaseDoc
import com.example.game.BrushStyle
import com.example.game.ForgeryBitmapHelper
import com.example.game.ForgeryResult
import com.example.game.ForgerySticker
import com.example.game.ForgeryStroke
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlin.random.Random

enum class HubTab(val label: String) {
    PLAY("PLAY"),
    ARMORY("ARMORY"),
    GALLERY("GALLERY"),
    MISSIONS("RANK")
}

enum class AppScreen {
    HUB,
    ROOM_LOBBY,
    MATCH,
    RECAP
}

data class MatchRecapData(
    val won: Boolean,
    val winnerLabel: String,
    val role: MatchRole,
    val swapsDone: Int,
    val jailbreaksDone: Int,
    val arrestsDone: Int,
    val bucksEarned: Int,
    val rpDelta: Int,
    val fakesMade: List<ForgeryResult>
)

class MainViewModel(
    private val repository: BootlegRepository? = null,
    val isDemoMode: Boolean = false
) : ViewModel() {

    private val _profile = MutableStateFlow(UserProfile())
    val profile: StateFlow<UserProfile> = _profile.asStateFlow()

    private val _gallery = MutableStateFlow<List<GalleryEntry>>(emptyList())
    val gallery: StateFlow<List<GalleryEntry>> = _gallery.asStateFlow()

    private val _leaderboard = MutableStateFlow<List<LeaderboardEntry>>(emptyList())
    val leaderboard: StateFlow<List<LeaderboardEntry>> = _leaderboard.asStateFlow()

    private val _currentRoom = MutableStateFlow<MatchRoom?>(null)
    val currentRoom: StateFlow<MatchRoom?> = _currentRoom.asStateFlow()

    private val _roomPlayers = MutableStateFlow<List<RoomPlayer>>(emptyList())
    val roomPlayers: StateFlow<List<RoomPlayer>> = _roomPlayers.asStateFlow()

    private val _roomVaults = MutableStateFlow<List<VaultCaseDoc>>(emptyList())
    val roomVaults: StateFlow<List<VaultCaseDoc>> = _roomVaults.asStateFlow()

    private val _chatMessages = MutableStateFlow<List<RoomMessage>>(emptyList())
    val chatMessages: StateFlow<List<RoomMessage>> = _chatMessages.asStateFlow()

    private val _screen = MutableStateFlow(AppScreen.HUB)
    val screen: StateFlow<AppScreen> = _screen.asStateFlow()

    private val _selectedTab = MutableStateFlow(HubTab.PLAY)
    val selectedTab: StateFlow<HubTab> = _selectedTab.asStateFlow()

    private val _preferredRole = MutableStateFlow(MatchRole.BOOTLEGGER)
    val preferredRole: StateFlow<MatchRole> = _preferredRole.asStateFlow()

    private val _activeMatchRole = MutableStateFlow(MatchRole.BOOTLEGGER)
    val activeMatchRole: StateFlow<MatchRole> = _activeMatchRole.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _lastRecap = MutableStateFlow<MatchRecapData?>(null)
    val lastRecap: StateFlow<MatchRecapData?> = _lastRecap.asStateFlow()

    private var roomJob: Job? = null
    private var roomPlayersJob: Job? = null
    private var roomVaultsJob: Job? = null
    private var roomChatJob: Job? = null
    private var lastObservedTeam: String = ""

    init {
        if (isDemoMode || repository == null) {
            seedLocalDemoState()
        } else {
            bootstrapCloud(repository)
        }
    }

    private fun seedLocalDemoState() {
        _profile.value = UserProfile(
            id = "demo_local_user",
            userId = "demo_local_user",
            displayName = "DemoHustler",
            bucks = 1850L,
            gems = 50L,
            rp = 640L,
            rankTier = "GOLD",
            wins = 3L,
            matchesPlayed = 5L,
            cleanSwaps = 7L,
            jailbreaks = 2L,
            correctArrests = 4L,
            equippedHat = "hat_bucket",
            unlockedItems = CosmeticCatalog.starterUnlocked + "hat_bucket",
            missionDay = "DEMO",
            missionSwaps = 2L,
            missionEscapes = 1L,
            missionArrests = 0L,
            claimedMissions = emptyList()
        )
        _leaderboard.value = listOf(
            LeaderboardEntry("lb1", "lb1", "VoltGhost", "MYTHIC", 2740L, 42L, 98L, "hat_siren"),
            LeaderboardEntry("lb2", "lb2", "SwooshBandit", "DIAMOND", 1920L, 27L, 64L, "hat_bucket"),
            LeaderboardEntry("lb3", "lb3", "SargeSegway", "PLATINUM", 1280L, 19L, 12L, "hat_cone"),
            LeaderboardEntry("demo_local_user", "demo_local_user", "DemoHustler", "GOLD", 640L, 3L, 7L, "hat_bucket"),
            LeaderboardEntry("lb4", "lb4", "LaceKing", "SILVER", 410L, 2L, 5L, "hat_none")
        ).sortedByDescending { it.rp }

        val sneakerFake = ForgeryBitmapHelper.renderForgery(
            MallItemType.SNEAKER,
            listOf(
                ForgeryStroke(listOf(0.22f to 0.56f, 0.45f to 0.40f, 0.72f to 0.58f), AndroidColor.parseColor("#C8FF00"), 0.06f, BrushStyle.SHARPIE),
                ForgeryStroke(listOf(0.30f to 0.34f, 0.36f to 0.48f), AndroidColor.parseColor("#FF3B5C"), 0.05f, BrushStyle.DRIP)
            ),
            listOf(ForgerySticker("😂", 0.58f, 0.42f))
        )
        val crownFake = ForgeryBitmapHelper.renderForgery(
            MallItemType.CROWN,
            listOf(
                ForgeryStroke(listOf(0.22f to 0.68f, 0.34f to 0.32f, 0.50f to 0.54f, 0.66f to 0.30f, 0.78f to 0.68f), AndroidColor.parseColor("#FFB547"), 0.05f, BrushStyle.GLITTER)
            ),
            listOf(ForgerySticker("💎", 0.50f, 0.56f))
        )
        val watchFake = ForgeryBitmapHelper.renderForgery(
            MallItemType.WATCH,
            listOf(
                ForgeryStroke(listOf(0.42f to 0.46f, 0.58f to 0.54f), AndroidColor.parseColor("#FFC83D"), 0.06f, BrushStyle.NEON)
            ),
            listOf(ForgerySticker("💀", 0.50f, 0.50f))
        )
        _gallery.value = listOf(
            GalleryEntry("demo_g1", "bot1", "VoltGhost", "SNEAKER", "Air Wobble 99", sneakerFake.grade, sneakerFake.matchScore.toLong(), sneakerFake.base64Jpeg, 14L, 22L, 3L, emptyList()),
            GalleryEntry("demo_g2", "bot2", "SwooshBandit", "CROWN", "Paper Ruby Crown", crownFake.grade, crownFake.matchScore.toLong(), crownFake.base64Jpeg, 29L, 11L, 7L, emptyList()),
            GalleryEntry("demo_g3", "bot3", "LaceKing", "WATCH", "Faulex Tick", watchFake.grade, watchFake.matchScore.toLong(), watchFake.base64Jpeg, 27L, 15L, 2L, emptyList())
        )
        _toastMessage.value = "Demo Mode ready — test the full Grand Botanical Gallery!"
    }

    private fun bootstrapCloud(repo: BootlegRepository) {
        viewModelScope.launch {
            repo.ensureUserProfile()
                .onSuccess { _profile.value = it }
                .onFailure { _toastMessage.value = "Loaded local guest stats (offline)" }
        }
        repo.observeUserProfile()
            .onEach { prof -> if (prof != null) _profile.value = prof }
            .catch { err -> handleFlowError(err) }
            .launchIn(viewModelScope)

        repo.observeGallery()
            .onEach { _gallery.value = it }
            .catch { err -> handleFlowError(err) }
            .launchIn(viewModelScope)

        repo.observeLeaderboard()
            .onEach { _leaderboard.value = it }
            .catch { err -> handleFlowError(err) }
            .launchIn(viewModelScope)
    }

    private fun handleFlowError(error: Throwable) {
        val fsErr = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsErr == null && error is CancellationException) throw error
        _toastMessage.value = fsErr?.localizedMessage ?: "Cloud sync hiccup — retrying"
    }

    fun selectTab(tab: HubTab) { _selectedTab.value = tab }
    fun selectRole(role: MatchRole) { _preferredRole.value = role }
    fun dismissToast() { _toastMessage.value = null }

    fun startQuickBotMatch() {
        val resolved = if (_preferredRole.value == MatchRole.RANDOM) {
            if (Math.random() < 0.72) MatchRole.BOOTLEGGER else MatchRole.MALL_COP
        } else _preferredRole.value
        _activeMatchRole.value = resolved
        _chatMessages.value = emptyList()
        _screen.value = AppScreen.MATCH
    }

    fun createOnlineRoom() {
        if (isDemoMode || repository == null) {
            val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
            val code = buildString { repeat(4) { append(chars[Random.nextInt(chars.length)]) } }
            val p = _profile.value
            val role = if (_preferredRole.value == MatchRole.MALL_COP) MatchRole.MALL_COP else MatchRole.BOOTLEGGER
            _currentRoom.value = MatchRoom(
                id = code, roomCode = code, hostUid = p.userId, status = "LOBBY",
                memberUids = listOf(p.userId), maxPlayers = 6L, guardCount = 2L, thiefCount = 4L, botBackfill = true
            )
            _roomPlayers.value = listOf(
                RoomPlayer(
                    id = p.userId, userId = p.userId, displayName = p.displayName,
                    role = role.name, team = role.toTeamString(), ready = true, equippedHat = p.equippedHat
                )
            )
            _chatMessages.value = emptyList()
            _screen.value = AppScreen.ROOM_LOBBY
            _toastMessage.value = "Demo Squad $code ready! Configure teams & launch."
            return
        }
        viewModelScope.launch {
            repository.createRoom(_profile.value, _preferredRole.value)
                .onSuccess { code ->
                    attachRoomObservers(code)
                    _screen.value = AppScreen.ROOM_LOBBY
                    _toastMessage.value = "Room $code created! Pick team sizes or share code."
                }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Could not create room" }
        }
    }

    fun joinOnlineRoom(code: String) {
        if (isDemoMode || repository == null) {
            val clean = code.trim().uppercase()
            if (clean.length != 4) {
                _toastMessage.value = "Enter a valid 4-letter room code."
                return
            }
            val p = _profile.value
            val role = if (_preferredRole.value == MatchRole.MALL_COP) MatchRole.MALL_COP else MatchRole.BOOTLEGGER
            _currentRoom.value = MatchRoom(
                id = clean, roomCode = clean, hostUid = p.userId, status = "LOBBY",
                memberUids = listOf(p.userId), maxPlayers = 6L, guardCount = 2L, thiefCount = 4L, botBackfill = true
            )
            _roomPlayers.value = listOf(
                RoomPlayer(
                    id = p.userId, userId = p.userId, displayName = p.displayName,
                    role = role.name, team = role.toTeamString(), ready = true, equippedHat = p.equippedHat
                )
            )
            _chatMessages.value = emptyList()
            _screen.value = AppScreen.ROOM_LOBBY
            _toastMessage.value = "Joined Demo Room $clean (AI bots enabled)."
            return
        }
        viewModelScope.launch {
            repository.joinRoom(code, _profile.value, _preferredRole.value)
                .onSuccess { joinedCode ->
                    attachRoomObservers(joinedCode)
                    _screen.value = AppScreen.ROOM_LOBBY
                    _toastMessage.value = "Joined squad room $joinedCode!"
                }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Room join failed" }
        }
    }

    fun updateRoomConfig(maxPlayers: Int, guardCount: Int, botBackfill: Boolean) {
        val room = _currentRoom.value ?: return
        val safeMax = maxPlayers.coerceIn(2, 8)
        val safeGuards = guardCount.coerceIn(1, (safeMax - 1).coerceAtMost(4))
        val safeThieves = (safeMax - safeGuards).coerceIn(1, 7)
        if (isDemoMode || repository == null) {
            _currentRoom.value = room.copy(
                maxPlayers = safeMax.toLong(),
                guardCount = safeGuards.toLong(),
                thiefCount = safeThieves.toLong(),
                botBackfill = botBackfill
            )
            return
        }
        viewModelScope.launch {
            repository.updateRoomConfig(room.roomCode, safeMax, safeGuards, botBackfill)
                .onFailure { _toastMessage.value = "Could not update team setup" }
        }
    }

    fun assignPlayerRole(targetUid: String, role: MatchRole) {
        val room = _currentRoom.value ?: return
        val normalized = if (role == MatchRole.MALL_COP) MatchRole.MALL_COP else MatchRole.BOOTLEGGER
        if (isDemoMode || repository == null) {
            _roomPlayers.value = _roomPlayers.value.map {
                if (it.userId == targetUid) it.copy(role = normalized.name, team = normalized.toTeamString()) else it
            }
            return
        }
        viewModelScope.launch {
            repository.assignPlayerRole(room.roomCode, targetUid, normalized)
                .onFailure { _toastMessage.value = "Could not switch role" }
        }
    }

    private fun attachRoomObservers(code: String) {
        val repo = repository ?: return
        roomJob?.cancel()
        roomPlayersJob?.cancel()
        roomVaultsJob?.cancel()
        roomChatJob?.cancel()
        lastObservedTeam = ""

        roomJob = repo.observeRoom(code)
            .onEach { room ->
                _currentRoom.value = room
                if (room?.status == "PLAYING" && _screen.value == AppScreen.ROOM_LOBBY) {
                    launchFromRoom()
                }
            }
            .catch { err -> handleFlowError(err) }
            .launchIn(viewModelScope)

        roomPlayersJob = repo.observeRoomPlayers(code)
            .onEach { players ->
                _roomPlayers.value = players
                val myUid = _profile.value.userId
                val myTeam = players.firstOrNull { it.userId == myUid }?.team ?: "THIEF"
                if (myTeam != lastObservedTeam) {
                    lastObservedTeam = myTeam
                    attachChatObserver(repo, code, myTeam)
                }
            }
            .catch { err -> handleFlowError(err) }
            .launchIn(viewModelScope)

        roomVaultsJob = repo.observeRoomVaults(code)
            .onEach { _roomVaults.value = it }
            .catch { err -> handleFlowError(err) }
            .launchIn(viewModelScope)
    }

    private fun attachChatObserver(repo: BootlegRepository, code: String, myTeam: String) {
        roomChatJob?.cancel()
        val teamChannel = if (myTeam == "GUARD") ChatChannel.GUARD_RADIO else ChatChannel.THIEF_TEAM
        roomChatJob = combine(
            repo.observeChannelMessages(code, ChatChannel.ALL),
            repo.observeChannelMessages(code, teamChannel)
        ) { allMsgs, teamMsgs ->
            (allMsgs + teamMsgs)
                .distinctBy { it.messageId }
                .sortedBy { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
                .takeLast(45)
        }
            .onEach { _chatMessages.value = it }
            .catch { }
            .launchIn(viewModelScope)
    }

    private fun launchFromRoom() {
        val myUid = _profile.value.userId
        val mySlot = _roomPlayers.value.firstOrNull { it.userId == myUid }
        val resolved = when (mySlot?.role) {
            "MALL_COP" -> MatchRole.MALL_COP
            "BOOTLEGGER" -> MatchRole.BOOTLEGGER
            else -> if (mySlot?.team == "GUARD") MatchRole.MALL_COP else MatchRole.BOOTLEGGER
        }
        _activeMatchRole.value = resolved
        _screen.value = AppScreen.MATCH
    }

    fun startRoomMatch() {
        val code = _currentRoom.value?.roomCode ?: return
        if (isDemoMode || repository == null) {
            launchFromRoom()
            return
        }
        viewModelScope.launch {
            repository.startRoomMatch(code)
                .onSuccess { launchFromRoom() }
                .onFailure { _toastMessage.value = "Failed to launch squad match" }
        }
    }

    fun sendRoomChat(
        channel: ChatChannel,
        kind: String,
        text: String,
        pingX: Float = 0f,
        pingZ: Float = 0f
    ) {
        val trimmed = text.trim().take(120)
        if (trimmed.isEmpty()) return
        val prof = _profile.value
        val myTeam = _activeMatchRole.value.toTeamString()
        val safeChannel = when (channel) {
            ChatChannel.ALL -> ChatChannel.ALL
            ChatChannel.GUARD_RADIO -> if (myTeam == "GUARD") ChatChannel.GUARD_RADIO else ChatChannel.THIEF_TEAM
            ChatChannel.THIEF_TEAM -> if (myTeam == "THIEF") ChatChannel.THIEF_TEAM else ChatChannel.GUARD_RADIO
        }
        val room = _currentRoom.value
        if (isDemoMode || repository == null || room == null) {
            val localMsg = RoomMessage(
                id = "local_${System.currentTimeMillis()}",
                messageId = "local_${System.currentTimeMillis()}",
                memberUids = listOf(prof.userId),
                channel = safeChannel.wireName,
                senderUid = prof.userId,
                senderName = prof.displayName,
                senderTeam = myTeam,
                kind = kind,
                text = trimmed,
                pingX = pingX.toDouble(),
                pingZ = pingZ.toDouble(),
                createdAt = Timestamp.now()
            )
            _chatMessages.value = (_chatMessages.value + localMsg).takeLast(45)
            return
        }
        viewModelScope.launch {
            repository.sendRoomMessage(
                roomCode = room.roomCode,
                memberUids = room.memberUids,
                senderName = prof.displayName,
                senderTeam = myTeam,
                channel = safeChannel,
                kind = kind,
                text = trimmed,
                pingX = pingX,
                pingZ = pingZ
            )
        }
    }

    fun pushLivePlayerState(
        x: Float,
        z: Float,
        yaw: Float,
        playerState: String,
        outfitHex: String,
        isDisguised: Boolean,
        carryingItemId: String,
        carryingFake: Boolean,
        emote: String,
        lastCallout: String,
        pingX: Float = 0f,
        pingZ: Float = 0f,
        pingType: String = ""
    ) {
        val code = _currentRoom.value?.roomCode ?: return
        val repo = repository ?: return
        if (isDemoMode) return
        viewModelScope.launch {
            repo.pushLocalPlayerState(
                roomCode = code, x = x, z = z, yaw = yaw, playerState = playerState,
                outfitHex = outfitHex, isDisguised = isDisguised, carryingItemId = carryingItemId,
                carryingFake = carryingFake, emote = emote, lastCallout = lastCallout,
                pingX = pingX, pingZ = pingZ, pingType = pingType
            )
        }
    }

    fun pushVaultUpdate(
        vaultId: String,
        vaultStatus: String,
        alarmTriggered: Boolean,
        forgeryGrade: String = "",
        fakeBase64: String = ""
    ) {
        val code = _currentRoom.value?.roomCode ?: return
        val repo = repository ?: return
        if (isDemoMode) return
        viewModelScope.launch {
            repo.pushVaultState(
                roomCode = code,
                vaultId = vaultId,
                vaultStatus = vaultStatus,
                alarmTriggered = alarmTriggered,
                thiefUid = _profile.value.userId,
                forgeryGrade = forgeryGrade,
                fakeBase64 = fakeBase64
            )
        }
    }

    fun pushRoomAlarm(active: Boolean, x: Float, z: Float) {
        val code = _currentRoom.value?.roomCode ?: return
        val repo = repository ?: return
        if (isDemoMode) return
        viewModelScope.launch {
            repo.triggerRoomAlarm(code, active, x, z)
        }
    }

    fun leaveRoom() {
        val code = _currentRoom.value?.roomCode
        roomJob?.cancel()
        roomPlayersJob?.cancel()
        roomVaultsJob?.cancel()
        roomChatJob?.cancel()
        lastObservedTeam = ""
        _currentRoom.value = null
        _roomPlayers.value = emptyList()
        _roomVaults.value = emptyList()
        _chatMessages.value = emptyList()
        _screen.value = AppScreen.HUB
        if (code != null && !isDemoMode && repository != null) {
            viewModelScope.launch { repository.leaveRoom(code) }
        }
    }

    fun exitMatchToHub() {
        _screen.value = AppScreen.HUB
    }

    fun onMatchFinished(recap: MatchRecapData) {
        _lastRecap.value = recap
        _screen.value = AppScreen.RECAP
        if (isDemoMode || repository == null) {
            val cur = _profile.value
            val newRp = (cur.rp + recap.rpDelta).coerceAtLeast(0L)
            val updated = cur.copy(
                bucks = cur.bucks + recap.bucksEarned,
                rp = newRp,
                rankTier = RankTier.fromRp(newRp.toInt()).name,
                wins = cur.wins + if (recap.won) 1L else 0L,
                matchesPlayed = cur.matchesPlayed + 1L,
                cleanSwaps = cur.cleanSwaps + recap.swapsDone,
                jailbreaks = cur.jailbreaks + if (recap.jailbreaksDone > 0 || recap.won) 1L else 0L,
                correctArrests = cur.correctArrests + recap.arrestsDone,
                missionSwaps = cur.missionSwaps + recap.swapsDone,
                missionEscapes = cur.missionEscapes + if (recap.jailbreaksDone > 0 || recap.won) 1L else 0L,
                missionArrests = cur.missionArrests + recap.arrestsDone
            )
            _profile.value = updated
            return
        }
        viewModelScope.launch {
            repository.recordMatchResult(
                profile = _profile.value,
                won = recap.won,
                swapsDone = recap.swapsDone,
                escapedOrJailbroke = recap.jailbreaksDone > 0 || recap.won,
                correctArrestsMade = recap.arrestsDone,
                bucksEarned = recap.bucksEarned,
                rpDelta = recap.rpDelta
            )
        }
    }

    fun publishForgeryToGallery(fake: ForgeryResult) {
        if (isDemoMode || repository == null) {
            val p = _profile.value
            val newEntry = GalleryEntry(
                id = "demo_${System.currentTimeMillis()}",
                authorUid = p.userId,
                authorName = p.displayName,
                itemType = fake.itemType.name,
                title = fake.title,
                forgeryGrade = fake.grade,
                matchScore = fake.matchScore.toLong(),
                fakeImageBase64 = fake.base64Jpeg,
                funniestVotes = 0L,
                cursedVotes = 0L,
                masterVotes = 0L,
                voterUids = emptyList()
            )
            _gallery.value = listOf(newEntry) + _gallery.value
            _toastMessage.value = "Added \"${fake.title}\" to Demo Gallery!"
            return
        }
        viewModelScope.launch {
            repository.publishFakeToGallery(
                authorName = _profile.value.displayName,
                itemType = fake.itemType,
                title = fake.title,
                forgeryGrade = fake.grade,
                matchScore = fake.matchScore,
                fakeImageBase64 = fake.base64Jpeg
            ).onSuccess {
                _toastMessage.value = "Uploaded \"${fake.title}\" to Fake Gallery!"
            }.onFailure {
                _toastMessage.value = "Gallery upload failed: ${it.localizedMessage}"
            }
        }
    }

    fun voteGallery(entry: GalleryEntry, voteField: String) {
        if (isDemoMode || repository == null) {
            val uid = _profile.value.userId
            if (uid in entry.voterUids) {
                _toastMessage.value = "You already voted on this fake!"
                return
            }
            _gallery.value = _gallery.value.map { item ->
                if (item.id != entry.id) item else item.copy(
                    funniestVotes = item.funniestVotes + if (voteField == "funniestVotes") 1L else 0L,
                    cursedVotes = item.cursedVotes + if (voteField == "cursedVotes") 1L else 0L,
                    masterVotes = item.masterVotes + if (voteField == "masterVotes") 1L else 0L,
                    voterUids = item.voterUids + uid
                )
            }
            _toastMessage.value = "Demo vote counted!"
            return
        }
        viewModelScope.launch {
            repository.voteGalleryEntry(entry, voteField)
                .onSuccess { _toastMessage.value = "Vote counted!" }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Already voted!" }
        }
    }

    fun buyOrEquipCosmetic(item: CosmeticItem) {
        if (isDemoMode || repository == null) {
            val cur = _profile.value
            val owned = item.id in cur.unlockedItems
            if (!owned && cur.bucks < item.priceBucks) {
                _toastMessage.value = "Not enough Mall Bucks!"
                return
            }
            val unlocked = if (owned) cur.unlockedItems else (cur.unlockedItems + item.id).distinct()
            val bucks = if (owned) cur.bucks else cur.bucks - item.priceBucks
            _profile.value = when (item.category) {
                CosmeticCategory.HAT -> cur.copy(bucks = bucks, unlockedItems = unlocked, equippedHat = item.id)
                CosmeticCategory.OUTFIT -> cur.copy(bucks = bucks, unlockedItems = unlocked, equippedOutfit = item.id)
                CosmeticCategory.SEGWAY -> cur.copy(bucks = bucks, unlockedItems = unlocked, equippedSegway = item.id)
                CosmeticCategory.BRUSH -> cur.copy(bucks = bucks, unlockedItems = unlocked, equippedBrush = item.id)
                CosmeticCategory.ARREST_FX -> cur.copy(bucks = bucks, unlockedItems = unlocked, equippedArrestFx = item.id)
            }
            _toastMessage.value = "${if (owned) "Equipped" else "Unlocked"} ${item.name}!"
            return
        }
        viewModelScope.launch {
            repository.purchaseOrEquipCosmetic(_profile.value, item)
                .onSuccess {
                    val verb = if (item.id in _profile.value.unlockedItems) "Equipped" else "Unlocked & equipped"
                    _toastMessage.value = "$verb ${item.name}!"
                }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Could not equip item" }
        }
    }

    fun claimMission(mission: DailyMission) {
        if (isDemoMode || repository == null) {
            if (mission.claimed || mission.progress < mission.target) return
            val cur = _profile.value
            val newRp = cur.rp + mission.rewardRp
            _profile.value = cur.copy(
                bucks = cur.bucks + mission.rewardBucks,
                rp = newRp,
                rankTier = RankTier.fromRp(newRp.toInt()).name,
                claimedMissions = (cur.claimedMissions + mission.id).distinct()
            )
            _toastMessage.value = "Claimed +${mission.rewardBucks} Bucks & +${mission.rewardRp} RP!"
            return
        }
        viewModelScope.launch {
            repository.claimMissionReward(_profile.value, mission)
                .onSuccess { _toastMessage.value = "Claimed +${mission.rewardBucks} Bucks & +${mission.rewardRp} RP!" }
                .onFailure { _toastMessage.value = it.localizedMessage ?: "Mission unavailable" }
        }
    }

    fun returnToHubFromRecap() { _screen.value = AppScreen.HUB }
    fun rematch() { startQuickBotMatch() }
}
