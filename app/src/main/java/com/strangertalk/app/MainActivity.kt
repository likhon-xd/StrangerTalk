package com.strangertalk.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.strangertalk.app.data.di.AppContainer
import com.strangertalk.app.domain.model.ReportReason
import com.strangertalk.app.domain.model.RoomSession
import com.strangertalk.app.ui.home.HomeScreen
import com.strangertalk.app.ui.navigation.StrangerTalkDestination
import com.strangertalk.app.ui.room.JoinRoomScreen
import com.strangertalk.app.ui.room.RoomScreen
import com.strangertalk.app.ui.safety.SafetyScreen
import com.strangertalk.app.ui.theme.Midnight
import com.strangertalk.app.ui.theme.StrangerTalkTheme
import com.strangertalk.app.viewmodel.HomeViewModel
import com.strangertalk.app.viewmodel.JoinRoomViewModel
import com.strangertalk.app.viewmodel.RoomViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as StrangerTalkApp).container
        setContent {
            StrangerTalkTheme {
                StrangerTalkRoot(container)
            }
        }
    }
}

@Composable
private fun StrangerTalkRoot(container: AppContainer) {
    var backStack by remember {
        mutableStateOf<List<StrangerTalkDestination>>(listOf(StrangerTalkDestination.Home))
    }
    var showSafety by remember { mutableStateOf(false) }

    val navigate: (StrangerTalkDestination) -> Unit = { destination ->
        backStack = backStack + destination
    }
    val replaceWith: (StrangerTalkDestination) -> Unit = { destination ->
        backStack = listOf(destination)
    }
    val pop: () -> Unit = {
        if (backStack.size > 1) backStack = backStack.dropLast(1)
    }

    BackHandler {
        when {
            showSafety -> showSafety = false
            backStack.size > 1 -> pop()
        }
    }

    val current = backStack.last()
    Box(Modifier.fillMaxSize().background(Midnight)) {
        when (current) {
            StrangerTalkDestination.Home -> HomeRoute(
                container = container,
                onStartTalking = { navigate(StrangerTalkDestination.Join) },
                onSafety = { showSafety = true },
            )
            StrangerTalkDestination.Join -> JoinRoute(
                container = container,
                onBack = pop,
                onJoined = { session ->
                    backStack = backStack + StrangerTalkDestination.Room(session)
                },
            )
            is StrangerTalkDestination.Room -> RoomRoute(
                session = current.session,
                container = container,
                onLeft = { replaceWith(StrangerTalkDestination.Home) },
                onSafety = { showSafety = true },
            )
        }

        if (showSafety) {
            SafetyScreen(onBack = { showSafety = false })
        }
    }
}

@Composable
private fun HomeRoute(
    container: AppContainer,
    onStartTalking: () -> Unit,
    onSafety: () -> Unit,
) {
    val viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory(container))
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    HomeScreen(
        uiState = uiState,
        busy = busy,
        onStartTalking = onStartTalking,
        onSafety = onSafety,
        onResetSession = viewModel::resetSession,
        onRetrySignIn = viewModel::startSession,
    )
}

@Composable
private fun JoinRoute(
    container: AppContainer,
    onBack: () -> Unit,
    onJoined: (RoomSession) -> Unit,
) {
    val viewModel: JoinRoomViewModel = viewModel(factory = JoinRoomViewModel.Factory(container))
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    JoinRoomScreen(
        uiState = uiState,
        demoMode = container.demoMode,
        onBack = onBack,
        onEntryTypeChange = viewModel::setEntryType,
        onCodeChange = viewModel::setCode,
        onJoin = { viewModel.join(onJoined) },
        onCreate = viewModel::createInvitation,
    )
}

@Composable
private fun RoomRoute(
    session: RoomSession,
    container: AppContainer,
    onLeft: () -> Unit,
    onSafety: () -> Unit,
) {
    val context = LocalContext.current
    val viewModel: RoomViewModel = viewModel(
        key = "room-${session.roomId}",
        factory = RoomViewModel.Factory(session, container),
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val permissionGranted = remember {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }
    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> viewModel.onPermissionResult(granted) }

    RoomScreen(
        session = session,
        uiState = uiState,
        microphoneGranted = permissionGranted,
        onPress = viewModel::onPress,
        onRelease = viewModel::onRelease,
        onCancel = viewModel::onCancel,
        onToggle = viewModel::onToggleTransmission,
        onPermissionResult = viewModel::onPermissionResult,
        onRequestMicPermission = {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        },
        onAudioFocusLost = viewModel::onAudioFocusLost,
        onLifecycleActive = viewModel::onLifecycleActive,
        onLeave = { viewModel.leave(onLeft) },
        onBlock = viewModel::blockConnection,
        onReportDialog = viewModel::setReportDialogOpen,
        onSubmitReport = { reason: ReportReason, details: String ->
            viewModel.report(reason, details)
        },
        onSafetyInfo = onSafety,
    )
}
