package com.example

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.BootlegRepository
import com.example.data.attemptAutoSignIn
import com.example.data.signOutFromApp
import com.example.ui.AppScreen
import com.example.ui.ArmoryScreen
import com.example.ui.AuthScreen
import com.example.ui.GalleryScreen
import com.example.ui.HubLeftRail
import com.example.ui.HubTab
import com.example.ui.HubTopBar
import com.example.ui.MainViewModel
import com.example.ui.MatchRecapScreen
import com.example.ui.MatchScreen
import com.example.ui.MissionsRankScreen
import com.example.ui.PlayLobbyScreen
import com.example.ui.SquadRoomLobbyScreen
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.BootlegMallTheme
import com.example.ui.theme.GlassSurfaceHigh
import com.example.ui.theme.TextPrimary
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BootlegMallTheme {
                BootlegAppContent()
            }
        }
    }
}

@Composable
fun BootlegAppContent() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    val firebaseReady = remember { FirebaseApp.getApps(context).isNotEmpty() }
    var currentUser by remember { mutableStateOf(if (firebaseReady) Firebase.auth.currentUser else null) }
    var isDemoMode by remember { mutableStateOf(false) }

    DisposableEffect(firebaseReady) {
        if (!firebaseReady) {
            return@DisposableEffect onDispose {}
        }
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
            if (auth.currentUser != null) isDemoMode = false
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    LaunchedEffect(firebaseReady) {
        if (firebaseReady && currentUser == null && !isDemoMode) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                scope = scope,
                onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                onUnauthenticated = { }
            )
        }
    }

    val user = currentUser
    if (user == null && !isDemoMode) {
        AuthScreen(
            onAuthSuccess = { if (firebaseReady) currentUser = Firebase.auth.currentUser },
            onDemoMode = { isDemoMode = true }
        )
    } else if (isDemoMode && user == null) {
        key("demo_session") {
            val prefs = remember { context.getSharedPreferences("bootleg_demo_prefs", Context.MODE_PRIVATE) }
            val vm: MainViewModel = viewModel(
                key = "demo_session",
                factory = viewModelFactory {
                    initializer { MainViewModel(repository = null, isDemoMode = true, prefs = prefs) }
                }
            )
            AuthenticatedBootlegApp(
                currentUserId = "demo_local_user",
                isDemoMode = true,
                viewModel = vm,
                onSignOut = { isDemoMode = false }
            )
        }
    } else {
        val uid = user!!.uid
        key(uid) {
            val prefs = remember(uid) { context.getSharedPreferences("bootleg_prefs_$uid", Context.MODE_PRIVATE) }
            val vm: MainViewModel = viewModel(
                key = uid,
                factory = viewModelFactory {
                    initializer {
                        MainViewModel(BootlegRepository(context.applicationContext), isDemoMode = false, prefs = prefs)
                    }
                }
            )
            AuthenticatedBootlegApp(
                currentUserId = uid,
                isDemoMode = false,
                viewModel = vm,
                onSignOut = {
                    signOutFromApp(credentialManager, scope) {
                        currentUser = null
                    }
                }
            )
        }
    }
}

@Composable
private fun AuthenticatedBootlegApp(
    currentUserId: String,
    isDemoMode: Boolean,
    viewModel: MainViewModel,
    onSignOut: () -> Unit
) {
    val screen by viewModel.screen.collectAsState()
    val selectedTab by viewModel.selectedTab.collectAsState()
    val profile by viewModel.profile.collectAsState()
    val gallery by viewModel.gallery.collectAsState()
    val leaderboard by viewModel.leaderboard.collectAsState()
    val preferredRole by viewModel.preferredRole.collectAsState()
    val activeRole by viewModel.activeMatchRole.collectAsState()
    val room by viewModel.currentRoom.collectAsState()
    val roomPlayers by viewModel.roomPlayers.collectAsState()
    val recap by viewModel.lastRecap.collectAsState()
    val toast by viewModel.toastMessage.collectAsState()
    val bestScore by viewModel.bestScore.collectAsState()
    val matchSessionId by viewModel.matchSessionId.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(toast) {
        val msg = toast
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissToast()
        }
    }

    when (screen) {
        AppScreen.MATCH -> {
            key(matchSessionId) {
                MatchScreen(
                    role = activeRole,
                    profile = profile,
                    onMatchComplete = { viewModel.onMatchFinished(it) },
                    onRestartMatch = { viewModel.restartMatch() },
                    onExitMatch = { viewModel.exitMatchToHub() }
                )
            }
        }
        AppScreen.ROOM_LOBBY -> {
            SquadRoomLobbyScreen(
                room = room,
                players = roomPlayers,
                isHost = room?.hostUid == currentUserId,
                onStartRoomMatch = { viewModel.startRoomMatch() },
                onLeaveRoom = { viewModel.leaveRoom() }
            )
        }
        AppScreen.RECAP -> {
            val data = recap
            if (data != null) {
                MatchRecapScreen(
                    recap = data,
                    onPublishFake = { viewModel.publishForgeryToGallery(it) },
                    onRematch = { viewModel.rematch() },
                    onReturnHub = { viewModel.returnToHubFromRecap() }
                )
            } else {
                viewModel.returnToHubFromRecap()
            }
        }
        AppScreen.HUB -> {
            Scaffold(
                containerColor = BgObsidian,
                snackbarHost = {
                    SnackbarHost(snackbarHostState) { data ->
                        Snackbar(
                            snackbarData = data,
                            containerColor = GlassSurfaceHigh,
                            contentColor = TextPrimary,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(BgObsidian)
                        .padding(bottom = innerPadding.calculateBottomPadding())
                ) {
                    HubTopBar(profile = profile, isDemoMode = isDemoMode, onSignOut = onSignOut)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .navigationBarsPadding()
                    ) {
                        HubLeftRail(selectedTab = selectedTab, onSelectTab = { viewModel.selectTab(it) })
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                        ) {
                            when (selectedTab) {
                                HubTab.PLAY -> PlayLobbyScreen(
                                    profile = profile,
                                    preferredRole = preferredRole,
                                    bestScore = bestScore,
                                    onSelectRole = { viewModel.selectRole(it) },
                                    onStartQuickMatch = { viewModel.startQuickBotMatch() },
                                    onCreateRoom = { viewModel.createOnlineRoom() },
                                    onJoinRoom = { viewModel.joinOnlineRoom(it) }
                                )
                                HubTab.ARMORY -> ArmoryScreen(
                                    profile = profile,
                                    onBuyOrEquip = { viewModel.buyOrEquipCosmetic(it) }
                                )
                                HubTab.GALLERY -> GalleryScreen(
                                    entries = gallery,
                                    currentUserId = currentUserId,
                                    onVote = { entry, field -> viewModel.voteGallery(entry, field) }
                                )
                                HubTab.MISSIONS -> MissionsRankScreen(
                                    profile = profile,
                                    leaderboard = leaderboard,
                                    onClaimMission = { viewModel.claimMission(it) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
