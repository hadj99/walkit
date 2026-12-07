package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.remote.RoutesApiService
import com.example.data.repository.LocalStrideRepository
import com.example.data.repository.MapsGroundingRepository
import com.example.data.repository.StrideRepository
import com.example.data.repository.StrideStore
import com.example.security.configureAppCheck
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOut
import com.example.ui.screens.DailyLogScreen
import com.example.ui.screens.HistoryChartsScreen
import com.example.ui.screens.MapExplorerScreen
import com.example.ui.theme.StrideMapTheme
import com.example.ui.viewmodel.StrideViewModel
import com.example.ui.viewmodel.UiState
import com.example.util.StepCalculator
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Configure Firebase App Check before setContent, ViewModels, or Firebase calls.
        // Standalone builds have no Firebase project, so skip it entirely there.
        if (BuildConfig.FIREBASE_CONFIGURED) {
            configureAppCheck(this, intent)
        }

        setContent {
            StrideMapTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppNavigation()
                }
            }
        }
    }
}

private enum class StrideTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
) {
    MAP("Map", Icons.Filled.Explore, Icons.Outlined.Explore, "nav_tab_map"),
    LOG("Daily Log", Icons.AutoMirrored.Filled.DirectionsWalk, Icons.AutoMirrored.Outlined.DirectionsWalk, "nav_tab_log"),
    CHARTS("Charts", Icons.Filled.BarChart, Icons.Outlined.BarChart, "nav_tab_charts")
}

private const val GUEST_USER_ID = "guest"

@Composable
fun AppNavigation() {
    // Standalone builds (no google-services.json) have no Firebase project to talk to,
    // so they run straight into an on-device, no-account mode.
    if (!BuildConfig.FIREBASE_CONFIGURED) {
        AuthenticatedStrideApp(
            currentUserId = GUEST_USER_ID,
            userDisplayName = "Guest (offline)",
            isGuest = true
        )
        return
    }

    val auth = remember { Firebase.auth }
    var currentUser by remember { mutableStateOf(auth.currentUser) }

    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = auth.currentUser })
    } else {
        key(user.uid) {
            AuthenticatedStrideApp(
                currentUserId = user.uid,
                userDisplayName = user.displayName ?: user.email ?: "Walker"
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedStrideApp(
    currentUserId: String,
    userDisplayName: String,
    isGuest: Boolean = false
) {
    val viewModel: StrideViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val store: StrideStore = if (BuildConfig.FIREBASE_CONFIGURED) {
                    val databaseId = app.getString(R.string.firestore_database_id)
                    StrideRepository(FirebaseFirestore.getInstance(databaseId))
                } else {
                    LocalStrideRepository(app)
                }
                StrideViewModel(
                    repository = store,
                    groundingRepository = MapsGroundingRepository(),
                    routesApiService = RoutesApiService.create(),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val plannerState by viewModel.plannerState.collectAsStateWithLifecycle()
    val groundingState by viewModel.groundingState.collectAsStateWithLifecycle()
    val historyState by viewModel.historyState.collectAsStateWithLifecycle()
    val savedRoutesState by viewModel.savedRoutesState.collectAsStateWithLifecycle()
    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    val todayKey = remember { StepCalculator.todayDateKey() }
    val todaySteps = (historyState as? UiState.Success)?.data
        ?.firstOrNull { it.dateKey == todayKey }
        ?.steps ?: 0L

    var currentTab by remember { mutableStateOf(StrideTab.MAP) }
    var showAccountMenu by remember { mutableStateOf(false) }

    BackHandler(enabled = currentTab != StrideTab.MAP) {
        currentTab = StrideTab.MAP
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    actions = {
                        Box {
                            IconButton(
                                onClick = { showAccountMenu = true },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("account_menu_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Logout,
                                    contentDescription = "Account menu",
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = showAccountMenu,
                                onDismissRequest = { showAccountMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Signed in as $userDisplayName",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    },
                                    onClick = { showAccountMenu = false },
                                    enabled = false
                                )
                                DropdownMenuItem(
                                    text = { Text("Sign out") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.Logout,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        showAccountMenu = false
                                        if (!isGuest) signOut(credentialManager, scope)
                                    },
                                    enabled = !isGuest,
                                    modifier = Modifier.testTag("sign_out_menu_item")
                                )
                            }
                        }
                    }
                )
            },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 4.dp
                    ) {
                        StrideTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        StrideTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (currentTab) {
                        StrideTab.MAP -> MapExplorerScreen(
                            plannerState = plannerState,
                            groundingState = groundingState,
                            todaySteps = todaySteps,
                            onTargetStepsChanged = viewModel::setTargetSteps,
                            onRoundTripChanged = viewModel::setRoundTrip,
                            onOriginUpdated = viewModel::updateOrigin,
                            onMapDestinationSelected = viewModel::computeWalkingRoute,
                            onGenerateReachPin = viewModel::generateGoalReachPin,
                            onClearRoute = viewModel::clearActiveRoute,
                            onSaveRoute = viewModel::saveActiveRoute,
                            onLogRouteSteps = { newTotal, note ->
                                viewModel.logStepsForToday(newTotal, note)
                            },
                            onDiscoverDestinations = viewModel::discoverGroundedDestinations,
                            onSaveCalibration = viewModel::updateCalibration
                        )

                        StrideTab.LOG -> DailyLogScreen(
                            plannerState = plannerState,
                            historyState = historyState,
                            savedRoutesState = savedRoutesState,
                            onAddStepsToday = viewModel::addStepsToToday,
                            onSetStepsForDate = viewModel::logStepsForDate,
                            onSensorStepsUpdate = viewModel::updateLiveSensorSteps,
                            onToggleRouteCompleted = viewModel::toggleRouteCompleted,
                            onOpenRouteOnMap = { dest, name, uri ->
                                viewModel.computeWalkingRoute(dest, name, uri)
                                currentTab = StrideTab.MAP
                            },
                            onDeleteRoute = viewModel::deleteRoute
                        )

                        StrideTab.CHARTS -> HistoryChartsScreen(
                            plannerState = plannerState,
                            historyState = historyState,
                            onRangeSelected = viewModel::setChartRange,
                            onDateSelected = viewModel::selectChartDate
                        )
                    }
                }
            }
        }
    }
}
