package com.strangertalk.app

import android.Manifest
import android.content.pm.PackageManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.net.Uri
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import com.strangertalk.app.ui.room.AutoJoinScreen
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
    val context = LocalContext.current
    val viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory(container))
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val openExternalUrl: (String) -> Unit = { url ->
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No browser is available to open this link.", Toast.LENGTH_LONG).show()
        }
    }
    HomeScreen(
        uiState = uiState,
        busy = busy,
        onStartTalking = onStartTalking,
        onSafety = onSafety,
        onResetSession = viewModel::resetSession,
        onRetrySignIn = viewModel::startSession,
        onOpenUpdate = openExternalUrl,
        onOpenExternalUrl = openExternalUrl,
        onSubmitPendingReview = viewModel::submitPendingReview,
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
    var automaticJoin by remember { mutableStateOf(true) }

    LaunchedEffect(automaticJoin) {
        if (automaticJoin) viewModel.joinModerated(onJoined)
    }
    DisposableEffect(viewModel) {
        onDispose { viewModel.cancelJoining() }
    }

    if (automaticJoin) {
        AutoJoinScreen(
            joining = uiState.joining,
            error = uiState.error,
            onBack = {
                viewModel.cancelJoining()
                onBack()
            },
            onRetry = { viewModel.joinModerated(onJoined) },
            onUseInvite = {
                viewModel.cancelJoining()
                automaticJoin = false
            },
        )
    } else {
        JoinRoomScreen(
            uiState = uiState,
            demoMode = container.demoMode,
            onBack = onBack,
            onEntryTypeChange = viewModel::setEntryType,
            onCodeChange = viewModel::setCode,
            onJoin = { viewModel.join(onJoined) },
            onCreate = { viewModel.createInvitation(onJoined) },
        )
    }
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
    var permissionGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        permissionGranted = granted
        viewModel.onPermissionResult(granted)
    }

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
        onSetReviewPromptOpen = viewModel::setReviewPromptOpen,
        onOpenReviewForm = viewModel::openReviewForm,
        onSetReviewFormOpen = viewModel::setReviewFormOpen,
        onSubmitReview = viewModel::submitReview,
        onSafetyInfo = onSafety,
    )
}
