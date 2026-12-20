package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.random.Random

class BootlegRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun currentDayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun sanitizeDisplayName(raw: String?): String {
        val cleaned = raw?.trim().orEmpty().take(24)
        return if (cleaned.length >= 2) cleaned else "SneakAgent"
    }

    private fun generateRoomCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return buildString {
            repeat(4) { append(chars[Random.nextInt(chars.length)]) }
        }
    }

    // --- Profile & Progression ---

    fun observeUserProfile(): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snap ->
                    snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureUserProfile(): Result<UserProfile> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
            path = ref.path
            val existing = ref.get().await()
            val today = currentDayKey()
            val fallbackName = sanitizeDisplayName(auth.currentUser?.displayName)

            if (!existing.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to fallbackName,
                    "bucks" to 600L,
                    "gems" to 20L,
                    "rp" to 100L,
                    "rankTier" to "BRONZE",
                    "wins" to 0L,
                    "matchesPlayed" to 0L,
                    "cleanSwaps" to 0L,
                    "jailbreaks" to 0L,
                    "correctArrests" to 0L,
                    "equippedHat" to "hat_none",
                    "equippedOutfit" to "outfit_street",
                    "equippedSegway" to "segway_classic",
                    "equippedBrush" to "brush_sharpie",
                    "equippedArrestFx" to "fx_cuffs",
                    "unlockedItems" to CosmeticCatalog.starterUnlocked,
                    "missionDay" to today,
                    "missionSwaps" to 0L,
                    "missionEscapes" to 0L,
                    "missionArrests" to 0L,
                    "claimedMissions" to emptyList<String>(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.set(payload).await()
                syncLeaderboardSnapshot(uid, fallbackName, "BRONZE", 100L, 0L, 0L, "hat_none", isCreate = true)
            } else {
                val savedDay = existing.getString("missionDay").orEmpty()
                if (savedDay != today) {
                    ref.update(
                        mapOf(
                            "missionDay" to today,
                            "missionSwaps" to 0L,
                            "missionEscapes" to 0L,
                            "missionArrests" to 0L,
                            "claimedMissions" to emptyList<String>(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            val loaded = ref.get().await()
                .toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: UserProfile(id = uid, userId = uid, displayName = fallbackName, missionDay = today)
            Result.success(loaded)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private suspend fun syncLeaderboardSnapshot(
        uid: String,
        displayName: String,
        rankTier: String,
        rp: Long,
        wins: Long,
        cleanSwaps: Long,
        equippedHat: String,
        isCreate: Boolean = false
    ) {
        val lbRef = db.collection("leaderboard").document(uid)
        val exists = if (isCreate) false else lbRef.get().await().exists()
        if (!exists) {
            lbRef.set(
                mapOf(
                    "userId" to uid,
                    "displayName" to sanitizeDisplayName(displayName),
                    "rankTier" to rankTier,
                    "rp" to rp,
                    "wins" to wins,
                    "cleanSwaps" to cleanSwaps,
                    "equippedHat" to equippedHat,
                    "visibility" to "PUBLIC",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } else {
            lbRef.update(
                mapOf(
                    "displayName" to sanitizeDisplayName(displayName),
                    "rankTier" to rankTier,
                    "rp" to rp,
                    "wins" to wins,
                    "cleanSwaps" to cleanSwaps,
                    "equippedHat" to equippedHat,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    suspend fun purchaseOrEquipCosmetic(profile: UserProfile, item: CosmeticItem): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
            path = ref.path
            val unlocked = profile.unlockedItems.toMutableSet()
            val isOwned = item.id in unlocked
            val newBucks = if (isOwned) {
                profile.bucks
            } else {
                if (profile.bucks < item.priceBucks) {
                    return Result.failure(IllegalArgumentException("Not enough Mall Bucks!"))
                }
                unlocked.add(item.id)
                profile.bucks - item.priceBucks
            }
            val fieldName = when (item.category) {
                CosmeticCategory.HAT -> "equippedHat"
                CosmeticCategory.OUTFIT -> "equippedOutfit"
                CosmeticCategory.SEGWAY -> "equippedSegway"
                CosmeticCategory.BRUSH -> "equippedBrush"
                CosmeticCategory.ARREST_FX -> "equippedArrestFx"
            }
            ref.update(
                mapOf(
                    "bucks" to newBucks,
                    "unlockedItems" to unlocked.toList().take(60),
                    fieldName to item.id,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            if (item.category == CosmeticCategory.HAT) {
                syncLeaderboardSnapshot(uid, profile.displayName, profile.rankTier, profile.rp, profile.wins, profile.cleanSwaps, item.id)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun claimMissionReward(profile: UserProfile, mission: DailyMission): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            if (mission.claimed || mission.progress < mission.target) {
                return Result.failure(IllegalStateException("Mission not ready to claim"))
            }
            val ref = db.collection("users").document(uid)
            path = ref.path
            val newRp = (profile.rp + mission.rewardRp).coerceAtMost(100000L)
            val newTier = RankTier.fromRp(newRp.toInt()).name
            val newBucks = (profile.bucks + mission.rewardBucks).coerceAtMost(10000000L)
            val claimed = (profile.claimedMissions + mission.id).distinct().take(10)
            ref.update(
                mapOf(
                    "bucks" to newBucks,
                    "rp" to newRp,
                    "rankTier" to newTier,
                    "claimedMissions" to claimed,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            syncLeaderboardSnapshot(uid, profile.displayName, newTier, newRp, profile.wins, profile.cleanSwaps, profile.equippedHat)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordMatchResult(
        profile: UserProfile,
        won: Boolean,
        swapsDone: Int,
        escapedOrJailbroke: Boolean,
        correctArrestsMade: Int,
        bucksEarned: Int,
        rpDelta: Int
    ): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
            path = ref.path
            val newBucks = (profile.bucks + bucksEarned).coerceIn(0L, 10000000L)
            val newRp = (profile.rp + rpDelta).coerceIn(0L, 100000L)
            val newTier = RankTier.fromRp(newRp.toInt()).name
            val newWins = profile.wins + if (won) 1L else 0L
            val newSwaps = profile.cleanSwaps + swapsDone.coerceAtLeast(0).toLong()
            val newJailbreaks = profile.jailbreaks + if (escapedOrJailbroke) 1L else 0L
            val newArrests = profile.correctArrests + correctArrestsMade.coerceAtLeast(0).toLong()

            ref.update(
                mapOf(
                    "bucks" to newBucks,
                    "rp" to newRp,
                    "rankTier" to newTier,
                    "wins" to newWins,
                    "matchesPlayed" to (profile.matchesPlayed + 1L),
                    "cleanSwaps" to newSwaps,
                    "jailbreaks" to newJailbreaks,
                    "correctArrests" to newArrests,
                    "missionSwaps" to (profile.missionSwaps + swapsDone.coerceAtLeast(0).toLong()),
                    "missionEscapes" to (profile.missionEscapes + if (escapedOrJailbroke) 1L else 0L),
                    "missionArrests" to (profile.missionArrests + correctArrestsMade.coerceAtLeast(0).toLong()),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            syncLeaderboardSnapshot(uid, profile.displayName, newTier, newRp, newWins, newSwaps, profile.equippedHat)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Leaderboard ---

    fun observeLeaderboard(): Flow<List<LeaderboardEntry>> = flow {
        val uid = requireUserId()
        val path = "leaderboard"
        emitAll(
            db.collection(path)
                .whereEqualTo("visibility", "PUBLIC")
                .snapshots()
                .map { snap ->
                    snap.toObjects(LeaderboardEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.rp }
                        .take(25)
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    // --- Community Fake Gallery & Voting ---

    fun observeGallery(): Flow<List<GalleryEntry>> = flow {
        val uid = requireUserId()
        val path = "gallery"
        emitAll(
            db.collection(path)
                .whereEqualTo("visibility", "PUBLIC")
                .snapshots()
                .map { snap ->
                    snap.toObjects(GalleryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun publishFakeToGallery(
        authorName: String,
        itemType: MallItemType,
        title: String,
        forgeryGrade: String,
        matchScore: Int,
        fakeImageBase64: String
    ): Result<Unit> {
        var path = "gallery"
        return try {
            val uid = requireUserId()
            val ref = db.collection("gallery").document()
            path = ref.path
            val safeTitle = title.trim().ifEmpty { "Bootleg ${itemType.label}" }.take(48)
            ref.set(
                mapOf(
                    "authorUid" to uid,
                    "authorName" to sanitizeDisplayName(authorName),
                    "itemType" to itemType.name,
                    "title" to if (safeTitle.length >= 2) safeTitle else "Fake!",
                    "forgeryGrade" to forgeryGrade.take(32).ifEmpty { "Certified Bootleg" },
                    "matchScore" to matchScore.coerceIn(0, 100).toLong(),
                    "fakeImageBase64" to fakeImageBase64.take(195000),
                    "funniestVotes" to 0L,
                    "cursedVotes" to 0L,
                    "masterVotes" to 0L,
                    "voterUids" to emptyList<String>(),
                    "visibility" to "PUBLIC",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun voteGalleryEntry(entry: GalleryEntry, voteField: String): Result<Unit> {
        var path = "gallery/${entry.id}"
        return try {
            val uid = requireUserId()
            if (uid in entry.voterUids) {
                return Result.failure(IllegalStateException("You already voted on this fake!"))
            }
            if (voteField !in listOf("funniestVotes", "cursedVotes", "masterVotes")) {
                return Result.failure(IllegalArgumentException("Invalid vote category"))
            }
            val ref = db.collection("gallery").document(entry.id)
            path = ref.path
            val updatedVoters = (entry.voterUids + uid).distinct().take(200)
            val newFunniest = entry.funniestVotes + if (voteField == "funniestVotes") 1L else 0L
            val newCursed = entry.cursedVotes + if (voteField == "cursedVotes") 1L else 0L
            val newMaster = entry.masterVotes + if (voteField == "masterVotes") 1L else 0L
            ref.update(
                mapOf(
                    "funniestVotes" to newFunniest,
                    "cursedVotes" to newCursed,
                    "masterVotes" to newMaster,
                    "voterUids" to updatedVoters,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Host-Configurable Online Team Rooms ---

    suspend fun createRoom(
        profile: UserProfile,
        preferredRole: MatchRole,
        maxPlayers: Int = 6,
        guardCount: Int = 2,
        botBackfill: Boolean = true
    ): Result<String> {
        var path = "rooms"
        return try {
            val uid = requireUserId()
            val code = generateRoomCode()
            val safeMax = maxPlayers.coerceIn(2, 8)
            val safeGuards = guardCount.coerceIn(1, (safeMax - 1).coerceAtMost(4))
            val safeThieves = (safeMax - safeGuards).coerceIn(1, 7)
            val team = preferredRole.toTeamString()
            val roomRef = db.collection("rooms").document(code)
            path = roomRef.path
            val playerRef = roomRef.collection("players").document(uid)
            val batch = db.batch()
            batch.set(
                roomRef,
                mapOf(
                    "roomCode" to code,
                    "hostUid" to uid,
                    "status" to "LOBBY",
                    "memberUids" to listOf(uid),
                    "maxPlayers" to safeMax.toLong(),
                    "guardCount" to safeGuards.toLong(),
                    "thiefCount" to safeThieves.toLong(),
                    "botBackfill" to botBackfill,
                    "mapSeed" to Random.nextInt(100, 99999).toLong(),
                    "strikes" to 0L,
                    "swappedCount" to 0L,
                    "activeEvent" to "NONE",
                    "winner" to "NONE",
                    "alarmActive" to false,
                    "alarmX" to 0.0,
                    "alarmZ" to 0.0,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                playerRef,
                mapOf(
                    "userId" to uid,
                    "displayName" to sanitizeDisplayName(profile.displayName),
                    "memberUids" to listOf(uid),
                    "role" to if (preferredRole == MatchRole.MALL_COP) "MALL_COP" else "BOOTLEGGER",
                    "team" to team,
                    "ready" to true,
                    "playerState" to "ROAMING",
                    "posX" to 0.0,
                    "posZ" to 26.0,
                    "yaw" to 0.0,
                    "equippedHat" to profile.equippedHat,
                    "outfitHex" to if (team == "GUARD") "#4DA3FF" else "#2CE5A7",
                    "isDisguised" to false,
                    "carryingItemId" to "",
                    "carryingFake" to false,
                    "emote" to "",
                    "pingX" to 0.0,
                    "pingZ" to 0.0,
                    "pingType" to "",
                    "lastHeartbeatMs" to System.currentTimeMillis(),
                    "lastCallout" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            LuxuryCatalog.allItems.forEachIndexed { idx, item ->
                val vid = "vault_${idx + 1}"
                batch.set(
                    roomRef.collection("vaults").document(vid),
                    mapOf(
                        "vaultId" to vid,
                        "memberUids" to listOf(uid),
                        "itemId" to item.id,
                        "itemType" to item.itemType.name,
                        "rarity" to item.rarity.name,
                        "vaultStatus" to "REAL",
                        "alarmTriggered" to false,
                        "thiefUid" to "",
                        "forgeryGrade" to "",
                        "fakeImageBase64" to "",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinRoom(rawCode: String, profile: UserProfile, preferredRole: MatchRole): Result<String> {
        val code = rawCode.trim().uppercase(Locale.US)
        if (!code.matches(Regex("^[A-Z0-9]{4}$"))) {
            return Result.failure(IllegalArgumentException("Enter a valid 4-letter room code."))
        }
        var path = "rooms/$code"
        return try {
            val uid = requireUserId()
            val roomRef = db.collection("rooms").document(code)
            path = roomRef.path
            val roomSnap = roomRef.get().await()
            if (!roomSnap.exists()) {
                return Result.failure(IllegalStateException("Room $code not found."))
            }
            val status = roomSnap.getString("status").orEmpty()
            val maxPlayers = (roomSnap.getLong("maxPlayers") ?: 8L).toInt().coerceIn(2, 8)
            val existingMembers = (roomSnap.get("memberUids") as? List<*>)
                ?.mapNotNull { it as? String }
                ?: emptyList()
            if (uid !in existingMembers) {
                if (status != "LOBBY") {
                    return Result.failure(IllegalStateException("Room $code is already playing."))
                }
                if (existingMembers.size >= maxPlayers) {
                    return Result.failure(IllegalStateException("Room $code is full (${existingMembers.size}/$maxPlayers)."))
                }
            }
            val newMembers = (existingMembers + uid).distinct().take(8)
            val team = preferredRole.toTeamString()
            roomRef.update(
                mapOf(
                    "memberUids" to newMembers,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            // Sync memberUids across existing player and vault documents so list queries include the newcomer
            val existingPlayers = roomRef.collection("players")
                .whereArrayContains("memberUids", existingMembers.firstOrNull() ?: uid)
                .get().await()
            val existingVaults = roomRef.collection("vaults")
                .whereArrayContains("memberUids", existingMembers.firstOrNull() ?: uid)
                .get().await()

            val batch = db.batch()
            existingPlayers.documents.forEach { doc ->
                batch.update(doc.reference, mapOf("memberUids" to newMembers, "updatedAt" to FieldValue.serverTimestamp()))
            }
            existingVaults.documents.forEach { doc ->
                batch.update(doc.reference, mapOf("memberUids" to newMembers, "updatedAt" to FieldValue.serverTimestamp()))
            }
            batch.set(
                roomRef.collection("players").document(uid),
                mapOf(
                    "userId" to uid,
                    "displayName" to sanitizeDisplayName(profile.displayName),
                    "memberUids" to newMembers,
                    "role" to if (preferredRole == MatchRole.MALL_COP) "MALL_COP" else "BOOTLEGGER",
                    "team" to team,
                    "ready" to true,
                    "playerState" to "ROAMING",
                    "posX" to 0.0,
                    "posZ" to 26.0,
                    "yaw" to 0.0,
                    "equippedHat" to profile.equippedHat,
                    "outfitHex" to if (team == "GUARD") "#4DA3FF" else "#2CE5A7",
                    "isDisguised" to false,
                    "carryingItemId" to "",
                    "carryingFake" to false,
                    "emote" to "",
                    "pingX" to 0.0,
                    "pingZ" to 0.0,
                    "pingType" to "",
                    "lastHeartbeatMs" to System.currentTimeMillis(),
                    "lastCallout" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateRoomConfig(
        roomCode: String,
        maxPlayers: Int,
        guardCount: Int,
        botBackfill: Boolean
    ): Result<Unit> {
        var path = "rooms/$roomCode"
        return try {
            requireUserId()
            val safeMax = maxPlayers.coerceIn(2, 8)
            val safeGuards = guardCount.coerceIn(1, (safeMax - 1).coerceAtMost(4))
            val safeThieves = (safeMax - safeGuards).coerceIn(1, 7)
            val ref = db.collection("rooms").document(roomCode)
            path = ref.path
            ref.update(
                mapOf(
                    "maxPlayers" to safeMax.toLong(),
                    "guardCount" to safeGuards.toLong(),
                    "thiefCount" to safeThieves.toLong(),
                    "botBackfill" to botBackfill,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun assignPlayerRole(roomCode: String, targetUid: String, role: MatchRole): Result<Unit> {
        var path = "rooms/$roomCode/players/$targetUid"
        return try {
            requireUserId()
            val safeRole = if (role == MatchRole.MALL_COP) "MALL_COP" else "BOOTLEGGER"
            val team = if (role == MatchRole.MALL_COP) "GUARD" else "THIEF"
            db.collection("rooms").document(roomCode).collection("players").document(targetUid)
                .update(
                    mapOf(
                        "role" to safeRole,
                        "team" to team,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeRoom(roomCode: String): Flow<MatchRoom?> = flow {
        val uid = requireUserId()
        val path = "rooms/$roomCode"
        emitAll(
            db.collection("rooms").document(roomCode)
                .snapshots()
                .map { it.toObject(MatchRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeRoomPlayers(roomCode: String): Flow<List<RoomPlayer>> = flow {
        val uid = requireUserId()
        val path = "rooms/$roomCode/players"
        emitAll(
            db.collection("rooms").document(roomCode).collection("players")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { it.toObjects(RoomPlayer::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeRoomVaults(roomCode: String): Flow<List<VaultCaseDoc>> = flow {
        val uid = requireUserId()
        val path = "rooms/$roomCode/vaults"
        emitAll(
            db.collection("rooms").document(roomCode).collection("vaults")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { it.toObjects(VaultCaseDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeChannelMessages(roomCode: String, channel: ChatChannel): Flow<List<RoomMessage>> = flow {
        val uid = requireUserId()
        val path = "rooms/$roomCode/messages"
        emitAll(
            db.collection("rooms").document(roomCode).collection("messages")
                .whereArrayContains("memberUids", uid)
                .whereEqualTo("channel", channel.wireName)
                .snapshots()
                .map { snap ->
                    snap.toObjects(RoomMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
                        .takeLast(40)
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    // Quietly ignore denied channel switch race during lobby role reassignment
                    emit(emptyList())
                }
        )
    }

    suspend fun pushLocalPlayerState(
        roomCode: String,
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
        val uid = auth.currentUser?.uid ?: return
        try {
            db.collection("rooms").document(roomCode).collection("players").document(uid)
                .update(
                    mapOf(
                        "posX" to x.toDouble().coerceIn(-44.0, 44.0),
                        "posZ" to z.toDouble().coerceIn(-44.0, 44.0),
                        "yaw" to yaw.toDouble().coerceIn(-999.0, 999.0),
                        "playerState" to playerState,
                        "outfitHex" to outfitHex.take(16),
                        "isDisguised" to isDisguised,
                        "carryingItemId" to carryingItemId.take(40),
                        "carryingFake" to carryingFake,
                        "emote" to emote.take(20),
                        "pingX" to pingX.toDouble().coerceIn(-44.0, 44.0),
                        "pingZ" to pingZ.toDouble().coerceIn(-44.0, 44.0),
                        "pingType" to pingType.take(20),
                        "lastHeartbeatMs" to System.currentTimeMillis(),
                        "lastCallout" to lastCallout.take(120),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
        } catch (_: Exception) {
            // Non-fatal throttled sync frame
        }
    }

    suspend fun pushVaultState(
        roomCode: String,
        vaultId: String,
        vaultStatus: String,
        alarmTriggered: Boolean,
        thiefUid: String,
        forgeryGrade: String,
        fakeBase64: String
    ) {
        try {
            db.collection("rooms").document(roomCode).collection("vaults").document(vaultId)
                .update(
                    mapOf(
                        "vaultStatus" to vaultStatus,
                        "alarmTriggered" to alarmTriggered,
                        "thiefUid" to thiefUid.take(128),
                        "forgeryGrade" to forgeryGrade.take(32),
                        "fakeImageBase64" to fakeBase64.take(195000),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
        } catch (_: Exception) {
        }
    }

    suspend fun sendRoomMessage(
        roomCode: String,
        memberUids: List<String>,
        senderName: String,
        senderTeam: String,
        channel: ChatChannel,
        kind: String,
        text: String,
        pingX: Float = 0f,
        pingZ: Float = 0f
    ): Result<Unit> {
        val cleanText = text.trim().take(120)
        if (cleanText.isEmpty()) return Result.success(Unit)
        var path = "rooms/$roomCode/messages"
        return try {
            val uid = requireUserId()
            val msgId = "m_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val ref = db.collection("rooms").document(roomCode).collection("messages").document(msgId)
            path = ref.path
            val safeMembers = (memberUids + uid).distinct().take(8)
            ref.set(
                mapOf(
                    "messageId" to msgId,
                    "memberUids" to safeMembers,
                    "channel" to channel.wireName,
                    "senderUid" to uid,
                    "senderName" to sanitizeDisplayName(senderName),
                    "senderTeam" to if (senderTeam == "GUARD") "GUARD" else "THIEF",
                    "kind" to kind,
                    "text" to cleanText,
                    "pingX" to pingX.toDouble().coerceIn(-44.0, 44.0),
                    "pingZ" to pingZ.toDouble().coerceIn(-44.0, 44.0),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun startRoomMatch(roomCode: String): Result<Unit> {
        var path = "rooms/$roomCode"
        return try {
            requireUserId()
            val ref = db.collection("rooms").document(roomCode)
            path = ref.path
            ref.update(
                mapOf(
                    "status" to "PLAYING",
                    "strikes" to 0L,
                    "swappedCount" to 0L,
                    "activeEvent" to "NONE",
                    "winner" to "NONE",
                    "alarmActive" to false,
                    "alarmX" to 0.0,
                    "alarmZ" to 0.0,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun triggerRoomAlarm(roomCode: String, active: Boolean, x: Float, z: Float) {
        try {
            db.collection("rooms").document(roomCode).update(
                mapOf(
                    "alarmActive" to active,
                    "alarmX" to x.toDouble().coerceIn(-44.0, 44.0),
                    "alarmZ" to z.toDouble().coerceIn(-44.0, 44.0),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (_: Exception) {
        }
    }

    suspend fun leaveRoom(roomCode: String): Result<Unit> {
        var path = "rooms/$roomCode"
        return try {
            val uid = requireUserId()
            val ref = db.collection("rooms").document(roomCode)
            path = ref.path
            val snap = ref.get().await()
            if (snap.exists()) {
                val members = (snap.get("memberUids") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
                val next = members.filter { it != uid }
                if (next.isEmpty()) {
                    ref.delete().await()
                } else {
                    ref.update(
                        mapOf(
                            "memberUids" to next,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }
}
