package fit.daft.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import fit.daft.app.data.ShadeStyle
import fit.daft.app.data.ThemeMode
import fit.daft.app.domain.RunningMetricsEngine
import fit.daft.app.ui.DaftViewModel
import fit.daft.app.ui.LiveRideState
import fit.daft.app.ui.WatchStatus
import fit.daft.app.ui.components.formatDuration
import fit.daft.app.ui.screens.FeedScreen
import fit.daft.app.ui.screens.PlanScreen
import fit.daft.app.ui.screens.ProgressScreen
import fit.daft.app.ui.screens.RideAnalysisScreen
import fit.daft.app.ui.screens.RideScreen
import fit.daft.app.ui.screens.SettingsScreen
import fit.daft.app.ui.theme.DaftFitTheme
import fit.daft.app.ui.theme.LocalDaftColors
import fit.daft.app.ui.theme.LocalShadeStyle
import kotlinx.serialization.Serializable

@Serializable
data object RideRoute

@Serializable
data object FeedRoute

@Serializable
data object PlanRoute

@Serializable
data object ProgressRoute

@Serializable
data object SettingsRoute

@Serializable
data class RideAnalysisRoute(val rideId: Long)

private data class TopNavItem(
    val route: Any,
    val labelRes: Int,
    val icon: ImageVector,
    val tag: String,
)

class MainActivity : ComponentActivity() {
    private lateinit var vm: DaftViewModel

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        vm = ViewModelProvider(this)[DaftViewModel::class.java]
        handleOAuthIntent(intent)
        setContent {
            val windowSize = calculateWindowSizeClass(this)
            DaftAppRoot(
                vm = vm,
                useNavRail = windowSize.widthSizeClass != WindowWidthSizeClass.Compact,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOAuthIntent(intent)
    }

    private fun handleOAuthIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme.equals("daftfit", ignoreCase = true) && data.host.equals("oauth", ignoreCase = true)) {
            vm.handleOAuthCallback(data)
        }
    }
}

@Composable
fun DaftAppRoot(
    vm: DaftViewModel,
    useNavRail: Boolean,
) {
    val overview by vm.overview.collectAsStateWithLifecycle()
    val liveRide by vm.liveRide.collectAsStateWithLifecycle()
    val ble by vm.bleState.collectAsStateWithLifecycle()
    val gps by vm.gpsState.collectAsStateWithLifecycle()
    val connectors by vm.connectorsState.collectAsStateWithLifecycle()
    val healthConnect by vm.healthConnectState.collectAsStateWithLifecycle()
    val garmin by vm.garminState.collectAsStateWithLifecycle()
    val liveBeacon by vm.liveBeaconState.collectAsStateWithLifecycle()
    val gearItems by vm.gearItems.collectAsStateWithLifecycle()
    val gearComponents by vm.gearComponents.collectAsStateWithLifecycle()
    val questSummary by vm.questSummary.collectAsStateWithLifecycle()
    val nostrIdentity by vm.nostrIdentity.collectAsStateWithLifecycle()
    val nostrFollows by vm.nostrFollows.collectAsStateWithLifecycle()
    val nostrFeed by vm.nostrFeed.collectAsStateWithLifecycle()
    val nostrRelays by vm.nostrRelays.collectAsStateWithLifecycle()
    val phoneLink by vm.phoneLinkState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    fun openOAuthBrowser(uriResult: Result<Uri>) {
        uriResult.fold(
            onSuccess = { uri ->
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                }.onFailure {
                    vm.showToast("No browser available to complete OAuth sign-in")
                }
            },
            onFailure = { e ->
                vm.showToast(e.message ?: "Unable to start OAuth sign-in")
            },
        )
    }

    DaftFitTheme(
        themeMode = overview.profile.themeMode,
        shadeStyle = overview.profile.shadeStyle,
        palette = overview.profile.palette,
    ) {
        val colors = LocalDaftColors.current
        val navController = rememberNavController()
        val snackbarHostState = remember { SnackbarHostState() }
        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentDestination = backStackEntry?.destination

        LaunchedEffect(liveRide.toastMessage) {
            val msg = liveRide.toastMessage
            if (msg != null) {
                snackbarHostState.showSnackbar(msg)
                vm.clearToast()
            }
        }

        val navItems = remember {
            listOf(
                TopNavItem(RideRoute, R.string.nav_ride, Icons.Default.DirectionsBike, "nav_ride"),
                TopNavItem(FeedRoute, R.string.nav_feed, Icons.Default.DynamicFeed, "nav_feed"),
                TopNavItem(PlanRoute, R.string.nav_plan, Icons.Default.CalendarMonth, "nav_plan"),
                TopNavItem(ProgressRoute, R.string.nav_progress, Icons.AutoMirrored.Filled.ShowChart, "nav_progress"),
            )
        }

        val isTopLevel = currentDestination == null ||
            currentDestination.hasRoute<RideRoute>() ||
            currentDestination.hasRoute<FeedRoute>() ||
            currentDestination.hasRoute<PlanRoute>() ||
            currentDestination.hasRoute<ProgressRoute>()

        val isOnRideTab = currentDestination == null || currentDestination.hasRoute<RideRoute>()

        fun navigateTopLevel(route: Any) {
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }

        val activeTabLabel = when {
            currentDestination?.hasRoute<FeedRoute>() == true -> "FEED"
            currentDestination?.hasRoute<PlanRoute>() == true -> "PLAN"
            currentDestination?.hasRoute<ProgressRoute>() == true -> "PROGRESS"
            else -> "RIDE"
        }

        Scaffold(
            modifier = Modifier.fillMaxSize().background(colors.bg),
            containerColor = colors.bg,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                if (isTopLevel) {
                    FlatShadeBrandTopBar(
                        activeTab = activeTabLabel,
                        themeMode = overview.profile.themeMode,
                        shadeStyle = overview.profile.shadeStyle,
                        onToggleTheme = {
                            val next = if (overview.profile.themeMode == ThemeMode.DARK) ThemeMode.LIGHT else ThemeMode.DARK
                            vm.updateThemeMode(next)
                        },
                        onToggleShade = {
                            val next = if (overview.profile.shadeStyle == ShadeStyle.SWISS) ShadeStyle.HARD else ShadeStyle.SWISS
                            vm.updateShadeStyle(next)
                        },
                    )
                }
            },
            bottomBar = {
                if (!useNavRail && isTopLevel) {
                    Column {
                        if (liveRide.status != WatchStatus.IDLE && !isOnRideTab) {
                            ActiveRideMiniBar(
                                ride = liveRide,
                                onReturnToRide = { navigateTopLevel(RideRoute) },
                            )
                        }
                        HorizontalDivider(
                            color = if (overview.profile.shadeStyle == ShadeStyle.HARD) colors.borderStrong else colors.line,
                            thickness = if (overview.profile.shadeStyle == ShadeStyle.HARD) 1.5.dp else 1.dp,
                        )
                        NavigationBar(
                            containerColor = colors.surface,
                            contentColor = colors.ink,
                            tonalElevation = 0.dp,
                        ) {
                            navItems.forEach { item ->
                                val selected = currentDestination?.hasRoute(item.route::class) == true
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(item.route) },
                                    icon = { Icon(item.icon, contentDescription = stringResource(item.labelRes)) },
                                    label = { Text(stringResource(item.labelRes), style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.testTag(item.tag),
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = colors.accent,
                                        selectedTextColor = colors.accent,
                                        unselectedIconColor = colors.muted,
                                        unselectedTextColor = colors.muted,
                                        indicatorColor = colors.surface2,
                                    ),
                                )
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(colors.bg),
            ) {
                if (useNavRail && isTopLevel) {
                    NavigationRail(
                        containerColor = colors.surface,
                        contentColor = colors.ink,
                        modifier = Modifier.fillMaxHeight(),
                    ) {
                        Spacer(Modifier.height(12.dp))
                        navItems.forEach { item ->
                            val selected = currentDestination?.hasRoute(item.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(item.route) },
                                icon = { Icon(item.icon, contentDescription = stringResource(item.labelRes)) },
                                label = { Text(stringResource(item.labelRes), style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag(item.tag),
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = colors.accent,
                                    selectedTextColor = colors.accent,
                                    unselectedIconColor = colors.muted,
                                    unselectedTextColor = colors.muted,
                                    indicatorColor = colors.surface2,
                                ),
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (useNavRail && liveRide.status != WatchStatus.IDLE && !isOnRideTab) {
                        ActiveRideMiniBar(
                            ride = liveRide,
                            onReturnToRide = { navigateTopLevel(RideRoute) },
                            modifier = Modifier.widthIn(max = 840.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .widthIn(max = if (useNavRail) 1140.dp else 840.dp),
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = RideRoute,
                        ) {
                            composable<RideRoute> {
                                RideScreen(
                                    ride = liveRide,
                                    overview = overview,
                                    ble = ble,
                                    gps = gps,
                                    liveBeacon = liveBeacon,
                                    gearItems = gearItems,
                                    ttsEnabled = overview.profile.ttsEnabled,
                                    phoneLinkActive = phoneLink.running,
                                    onStartResume = vm::startOrResumeRide,
                                    onPause = vm::pauseRide,
                                    onLap = vm::markLap,
                                    onFinishSave = vm::finishAndSaveRide,
                                    onDiscard = vm::discardRide,
                                    onToggleSim = vm::toggleSimulator,
                                    onToggleGps = vm::toggleGps,
                                    onToggleTts = vm::toggleTts,
                                    onSelectSport = vm::setSportType,
                                    onSelectGear = vm::selectGearForRide,
                                    onModeChange = vm::setTrainerMode,
                                    onToggleLock = vm::toggleModeLock,
                                    onAdjustTarget = vm::adjustTarget,
                                    onAdjustTreadmillSpeed = vm::adjustTreadmillSpeed,
                                    onAdjustTreadmillIncline = vm::adjustTreadmillIncline,
                                    onUpdateTileLayout = vm::updateTileLayout,
                                    onUpdateTileDensity = vm::updateTileDensity,
                                    onResetTileLayout = vm::resetTileLayout,
                                    onToggleBeacon = vm::toggleLiveBeacon,
                                    onUpdateBeaconSettings = vm::updateBeaconSettings,
                                    onClearWorkout = { vm.loadWorkoutOnRide(null, null) },
                                    onEasierWorkout = vm::applyEasierWorkout,
                                    onSwapRecovery = vm::swapForRecoverySpin,
                                    onMoveWorkout = vm::movePlannedToNextFreeDay,
                                    onDismissReadiness = vm::dismissReadinessBanner,
                                    onOpenSettings = { navController.navigate(SettingsRoute) },
                                    onOpenPlan = { navigateTopLevel(PlanRoute) },
                                )
                            }

                            composable<FeedRoute> {
                                FeedScreen(
                                    overview = overview,
                                    gearItems = gearItems,
                                    gearComponents = gearComponents,
                                    nostrIdentity = nostrIdentity,
                                    nostrFollows = nostrFollows,
                                    nostrFeed = nostrFeed,
                                    useNavRail = useNavRail,
                                    onOpenRideDetail = { rideId -> navController.navigate(RideAnalysisRoute(rideId)) },
                                    onLoadWorkout = { workout, planId ->
                                        vm.loadWorkoutOnRide(workout, planId)
                                        navigateTopLevel(RideRoute)
                                    },
                                    onLogHealth = vm::logHealthDay,
                                    onImportRideUri = vm::importRideFromUri,
                                    onFollowNpub = vm::followNpub,
                                    onUnfollow = vm::unfollowPubkey,
                                    onRefreshFollowing = vm::refreshFollowingFeed,
                                    onStartRideNow = { navigateTopLevel(RideRoute) },
                                    onOpenSettings = { navController.navigate(SettingsRoute) },
                                )
                            }

                            composable<PlanRoute> {
                                PlanScreen(
                                    overview = overview,
                                    intervalsConnected = connectors.intervalsConnected,
                                    isSyncing = connectors.isSyncing,
                                    onLoadWorkout = { workout, planId ->
                                        vm.loadWorkoutOnRide(workout, planId)
                                        navigateTopLevel(RideRoute)
                                    },
                                    onScheduleWorkout = vm::scheduleWorkout,
                                    onDeletePlan = vm::deletePlannedWorkout,
                                    onSaveCustomWorkout = vm::saveCustomWorkout,
                                    onDeleteCustomWorkout = vm::deleteCustomWorkout,
                                    onSyncIntervals = vm::syncIntervals,
                                    onImportZwoUri = vm::importWorkoutZwoFromUri,
                                    onExportZwoUri = vm::exportWorkoutZwoToUri,
                                    onOpenRideDetail = { rideId -> navController.navigate(RideAnalysisRoute(rideId)) },
                                    onOpenSettings = { navController.navigate(SettingsRoute) },
                                )
                            }

                            composable<ProgressRoute> {
                                ProgressScreen(
                                    overview = overview,
                                    gearItems = gearItems,
                                    gearComponents = gearComponents,
                                    questSummary = questSummary,
                                    onLoadWorkout = { workout ->
                                        vm.loadWorkoutOnRide(workout, null)
                                        navigateTopLevel(RideRoute)
                                    },
                                    onLogHealth = vm::logHealthDay,
                                    onAddGear = vm::addGearItem,
                                    onSetDefaultGear = vm::setDefaultGear,
                                    onSetGearRetired = vm::setGearRetired,
                                    onDeleteGear = vm::deleteGearItem,
                                    onAddGearComponent = vm::addGearComponent,
                                    onLogComponentService = vm::logComponentService,
                                    onDeleteGearComponent = vm::deleteGearComponent,
                                    onClaimQuest = vm::claimQuest,
                                    onOpenSettings = { navController.navigate(SettingsRoute) },
                                )
                            }

                            composable<SettingsRoute> {
                                SettingsScreen(
                                    profile = overview.profile,
                                    ble = ble,
                                    simulatorEnabled = liveRide.simulatorEnabled,
                                    connectors = connectors,
                                    healthConnect = healthConnect,
                                    garmin = garmin,
                                    nostrIdentity = nostrIdentity,
                                    nostrRelays = nostrRelays,
                                    phoneLink = phoneLink,
                                    onBack = { navController.popBackStack() },
                                    onUpdateProfile = vm::updateProfile,
                                    onThemeModeChange = vm::updateThemeMode,
                                    onShadeStyleChange = vm::updateShadeStyle,
                                    onPaletteChange = vm::updatePalette,
                                    onStartScan = vm::startBleScan,
                                    onStopScan = vm::stopBleScan,
                                    onConnectSensor = vm::connectSensor,
                                    onDisconnectSensors = vm::disconnectSensors,
                                    onToggleSimulator = vm::toggleSimulator,
                                    onSaveStravaCredentials = vm::saveStravaCredentials,
                                    onConnectStrava = { openOAuthBrowser(vm.buildStravaAuthUri()) },
                                    onSyncStrava = vm::syncStrava,
                                    onDisconnectStrava = vm::disconnectStrava,
                                    onSaveIntervalsCredentials = vm::saveIntervalsCredentials,
                                    onConnectIntervals = { openOAuthBrowser(vm.buildIntervalsAuthUri()) },
                                    onSyncIntervals = vm::syncIntervals,
                                    onDisconnectIntervals = vm::disconnectIntervals,
                                    onRefreshHealthConnect = vm::refreshHealthConnectStatus,
                                    onSyncHealthConnect = vm::syncHealthConnect,
                                    onSaveGarminCredentials = vm::saveGarminCredentials,
                                    onConnectGarmin = { openOAuthBrowser(vm.buildGarminAuthUri()) },
                                    onDisconnectGarmin = vm::disconnectGarmin,
                                    onImportGarminFile = vm::importGarminFileFromUri,
                                    onPickBackupFolder = vm::setBackupFolderUri,
                                    onBackupNowSaf = vm::backupNowToSafFolder,
                                    onClearBackupFolder = vm::clearBackupFolder,
                                    onGenerateNostr = vm::generateNostrIdentity,
                                    onImportNsec = vm::importNostrNsec,
                                    onExportNsec = vm::exportNostrNsec,
                                    onClearNostr = vm::clearNostrIdentity,
                                    onAddRelay = vm::addNostrRelay,
                                    onRemoveRelay = vm::removeNostrRelay,
                                    onExportEncryptedBackup = vm::exportEncryptedBackupToUri,
                                    onImportEncryptedBackup = vm::importEncryptedBackupFromUri,
                                    onPublishBackupToRelays = vm::publishEncryptedBackupToRelays,
                                    onTogglePhoneLink = vm::togglePhoneLink,
                                    onShowToast = vm::showToast,
                                )
                            }

                            composable<RideAnalysisRoute> { entry ->
                                val route = entry.toRoute<RideAnalysisRoute>()
                                val rideFlow = remember(route.rideId) { vm.observeRide(route.rideId) }
                                val rideRecord by rideFlow.collectAsStateWithLifecycle(initialValue = null)
                                val gearName = remember(rideRecord?.gearId, gearItems) {
                                    rideRecord?.gearId?.let { gid -> gearItems.firstOrNull { it.id == gid }?.name }
                                }
                                RideAnalysisScreen(
                                    ride = rideRecord,
                                    gearName = gearName,
                                    ftp = overview.profile.ftp,
                                    weightKg = overview.profile.weightKg,
                                    connectors = connectors,
                                    onBack = { navController.popBackStack() },
                                    onSaveFeedback = { rpe, notes -> vm.updateRideFeedback(route.rideId, rpe, notes) },
                                    onExportFit = { uri -> vm.exportRideToUri(route.rideId, uri, "fit") },
                                    onExportGpx = { uri -> vm.exportRideToUri(route.rideId, uri, "gpx") },
                                    onRenderShareCard = { vm.renderShareCardUri(route.rideId) },
                                    onShowToast = vm::showToast,
                                    onUploadStrava = { vm.uploadRideToStrava(route.rideId) },
                                    onUploadIntervals = { vm.uploadRideToIntervals(route.rideId) },
                                    onShareNostr = { vm.shareRideToNostr(route.rideId) },
                                    onDelete = {
                                        vm.deleteRide(route.rideId)
                                        navController.popBackStack()
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveRideMiniBar(
    ride: LiveRideState,
    onReturnToRide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDaftColors.current
    Surface(
        onClick = onReturnToRide,
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("active_ride_mini_bar"),
        color = colors.surface2,
        border = BorderStroke(1.dp, colors.accent),
        shape = RoundedCornerShape(0.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    imageVector = Icons.Default.FiberManualRecord,
                    contentDescription = null,
                    tint = if (ride.status == WatchStatus.RUNNING) colors.danger else colors.warn,
                    modifier = Modifier.size(12.dp),
                )
                Text(
                    text = if (ride.status == WatchStatus.RUNNING) {
                        "LIVE ${ride.sportType.shortLabel}"
                    } else {
                        "PAUSED"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.accent,
                )
            }
            val primaryStat = if (ride.sportType.isRunning) {
                "${RunningMetricsEngine.formatPace(ride.currentPaceSecPerKm)} /km"
            } else {
                "${ride.power3s} W"
            }
            Text(
                text = "$primaryStat · ${if (ride.heartRate > 0) "${ride.heartRate} bpm · " else ""}${formatDuration(ride.elapsedSec)}",
                style = MaterialTheme.typography.labelLarge,
                color = colors.ink,
            )
        }
    }
}

@Composable
private fun FlatShadeBrandTopBar(
    activeTab: String,
    themeMode: ThemeMode,
    shadeStyle: ShadeStyle,
    onToggleTheme: () -> Unit,
    onToggleShade: () -> Unit,
) {
    val colors = LocalDaftColors.current
    val currentShade = LocalShadeStyle.current
    val borderColor = if (currentShade == ShadeStyle.HARD) colors.borderStrong else colors.line
    val isDark = themeMode == ThemeMode.DARK

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left: Industrial Brand Wordmark + Vermilion Square Mark + / TAB
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "DAFT.fit",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.ink,
                    fontWeight = FontWeight.ExtraBold,
                )
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(colors.accent),
                )
                Text(
                    text = "/ $activeTab",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.muted,
                )
            }

            // Right: Live Theme Mode & Shade Style Switchers (48.dp touch targets)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(
                    onClick = onToggleShade,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("topbar_shade_toggle"),
                    shape = RoundedCornerShape(2.dp),
                    color = if (shadeStyle == ShadeStyle.HARD) colors.ink else colors.recessed,
                    border = BorderStroke(if (currentShade == ShadeStyle.HARD) 1.5.dp else 1.dp, borderColor),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Layers,
                            contentDescription = "Toggle Swiss Tonal or Hard Shade",
                            tint = if (shadeStyle == ShadeStyle.HARD) colors.inkInverse else colors.ink,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = shadeStyle.shortLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (shadeStyle == ShadeStyle.HARD) colors.inkInverse else colors.ink,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                Surface(
                    onClick = onToggleTheme,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("topbar_theme_toggle"),
                    shape = RoundedCornerShape(2.dp),
                    color = colors.recessed,
                    border = BorderStroke(if (currentShade == ShadeStyle.HARD) 1.5.dp else 1.dp, borderColor),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = if (isDark) Icons.Default.DarkMode else Icons.Default.LightMode,
                            contentDescription = "Toggle Light or Dark mode",
                            tint = colors.accent,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = if (isDark) "DARK" else "LIGHT",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.ink,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
        HorizontalDivider(
            color = borderColor,
            thickness = if (currentShade == ShadeStyle.HARD) 1.5.dp else 1.dp,
        )
    }
}
