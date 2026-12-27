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
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.strangertalk.app.data.di.AppContainer
import com.strangertalk.app.domain.model.ReportReason
import com.strangertalk.app.domain.model.RoomSession
import com.strangertalk.app.domain.model.OnlineCountState
import com.strangertalk.app.ui.home.HomeScreen
import com.strangertalk.app.ui.match.MatchingScreen
import com.strangertalk.app.ui.navigation.StrangerTalkDestination
import com.strangertalk.app.ui.room.RoomScreen
import com.strangertalk.app.ui.safety.SafetyScreen
import com.strangertalk.app.ui.theme.Midnight
import com.strangertalk.app.ui.theme.StrangerTalkTheme
import com.strangertalk.app.viewmodel.HomeViewModel
import com.strangertalk.app.viewmodel.MatchViewModel
import com.strangertalk.app.viewmodel.RoomViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as StrangerTalkApp).container
        val themePreferences = getSharedPreferences(THEME_PREFERENCES, MODE_PRIVATE)
        setContent {
            val systemDarkTheme = isSystemInDarkTheme()
            var darkTheme by remember {
                mutableStateOf(themePreferences.getBoolean(DARK_THEME_KEY, systemDarkTheme))
            }
            val toggleTheme = {
                darkTheme = !darkTheme
                themePreferences.edit().putBoolean(DARK_THEME_KEY, darkTheme).apply()
            }
            StrangerTalkTheme(darkTheme = darkTheme) {
                StrangerTalkRoot(container, darkTheme, toggleTheme)
            }
        }
    }

    private companion object {
        const val THEME_PREFERENCES = "strangertalk_preferences"
        const val DARK_THEME_KEY = "dark_theme"
    }
}

@Composable
private fun StrangerTalkRoot(
    container: AppContainer,
    darkTheme: Boolean,
    onToggleTheme: () -> Unit,
) {
    val onlineCount by container.presenceRepository.onlineCount.collectAsStateWithLifecycle()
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
                darkTheme = darkTheme,
                onToggleTheme = onToggleTheme,
                onStartTalking = { navigate(StrangerTalkDestination.Join) },
                onSafety = { showSafety = true },
            )
            StrangerTalkDestination.Join -> MatchRoute(
                container = container,
                darkTheme = darkTheme,
                onToggleTheme = onToggleTheme,
                onBack = pop,
                onMatched = { session ->
                    backStack = backStack + StrangerTalkDestination.Room(session)
                },
            )
            is StrangerTalkDestination.Room -> RoomRoute(
                session = current.session,
                container = container,
                onlineCount = onlineCount,
                darkTheme = darkTheme,
                onToggleTheme = onToggleTheme,
                onLeft = { replaceWith(StrangerTalkDestination.Home) },
                onSafety = { showSafety = true },
            )
        }

        if (showSafety) {
            SafetyScreen(
                onBack = { showSafety = false },
                darkTheme = darkTheme,
                onToggleTheme = onToggleTheme,
            )
        }
    }
}

@Composable
private fun HomeRoute(
    container: AppContainer,
    darkTheme: Boolean,
    onToggleTheme: () -> Unit,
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
        darkTheme = darkTheme,
        onToggleTheme = onToggleTheme,
        onStartTalking = onStartTalking,
        onSafety = onSafety,
        onRetrySignIn = viewModel::startSession,
        onOpenUpdate = openExternalUrl,
        onOpenExternalUrl = openExternalUrl,
        onInstallUpdate = viewModel::installUpdate,
        onSubmitPendingReview = viewModel::submitPendingReview,
    )
}

@Composable
private fun MatchRoute(
    container: AppContainer,
    darkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onBack: () -> Unit,
    onMatched: (RoomSession) -> Unit,
) {
    val viewModel: MatchViewModel = viewModel(factory = MatchViewModel.Factory(container))
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.findStranger(onMatched)
    }
    DisposableEffect(viewModel) {
        onDispose { viewModel.cancelMatching() }
    }

    MatchingScreen(
        uiState = uiState,
        darkTheme = darkTheme,
        onToggleTheme = onToggleTheme,
        onBack = {
            viewModel.cancelMatching()
            onBack()
        },
        onRetry = { viewModel.findStranger(onMatched) },
    )
}

@Composable
private fun RoomRoute(
    session: RoomSession,
    container: AppContainer,
    onlineCount: OnlineCountState,
    darkTheme: Boolean,
    onToggleTheme: () -> Unit,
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
        uiState = uiState,
        onlineCount = onlineCount,
        darkTheme = darkTheme,
        onToggleTheme = onToggleTheme,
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
        onCaptionConsent = viewModel::setCaptionConsent,
        onLocalCaption = viewModel::onLocalCaption,
    )
}
