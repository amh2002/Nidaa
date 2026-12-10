package com.mawaqiti.plus

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mawaqiti.plus.data.AppLanguage
import com.mawaqiti.plus.data.AppSettings
import com.mawaqiti.plus.data.LayoutMode
import com.mawaqiti.plus.ui.components.DockDestination
import com.mawaqiti.plus.ui.components.NidaaDock
import com.mawaqiti.plus.ui.components.NidaaSplash
import com.mawaqiti.plus.ui.components.isArabicLocale
import androidx.lifecycle.lifecycleScope
import com.nidaa.prayer.update.SemanticVersion
import com.mawaqiti.plus.notify.ClockWidgetProvider
import com.mawaqiti.plus.notify.ClockWidgetUpdater
import com.mawaqiti.plus.notify.NotificationScheduler
import com.mawaqiti.plus.ui.screens.AboutDialog
import com.mawaqiti.plus.ui.screens.AdhkarCatalog
import com.mawaqiti.plus.ui.screens.AdhkarHubScreen
import com.mawaqiti.plus.ui.screens.AdhkarSectionScreen
import com.mawaqiti.plus.ui.screens.CityPickerSheet
import com.mawaqiti.plus.ui.screens.ExactAlarmDialog
import com.mawaqiti.plus.ui.screens.PrayerScreen
import com.mawaqiti.plus.ui.screens.QiblaScreen
import com.mawaqiti.plus.ui.screens.SettingsScreen
import com.mawaqiti.plus.ui.screens.TvHomeScreen
import com.mawaqiti.plus.ui.screens.UpdateReminderDialog
import com.mawaqiti.plus.ui.theme.GoldenPalettes
import com.mawaqiti.plus.ui.theme.GoldenPhase
import com.mawaqiti.plus.ui.theme.GoldenSkyBackground
import com.mawaqiti.plus.ui.theme.LocalGoldenPhase
import com.mawaqiti.plus.ui.theme.LocalStarExclusions
import com.mawaqiti.plus.ui.theme.MawaqitiTheme
import com.mawaqiti.plus.ui.theme.NidaaDimens
import com.mawaqiti.plus.ui.theme.StarExclusions
import com.nidaa.prayer.update.ReleaseInfo
import com.nidaa.prayer.update.UpdateManager
import com.nidaa.prayer.update.UpdateState
import com.nidaa.prayer.update.UpdatesStore

import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    /** Incremented for every update-notification / banner deep link. */
    private var openUpdatesSignal by mutableIntStateOf(0)

    /** v2.2.2 (U4): incremented for every reminder-notification deep link. */
    private var openAboutSignal by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleUpdateIntent(intent)
        val viewModel: MawaqitiViewModel by viewModels()
        applyDebugPhase(intent, viewModel)
        applyDebugLayout(intent, viewModel)
        applyDebugPinClockWidget(intent)
        applyDebugSeedReminder(intent)
        applyDebugFontScale(intent, viewModel)
        setContent {
            val vm: MawaqitiViewModel = viewModel()
            val golden by vm.goldenPhase.collectAsState()
            // beta23: the splash is a pure overlay on top of an already composed
            // app, so the ViewModel, the settings read and the first table
            // lookup all run while it is visible. rememberSaveable keeps it from
            // replaying on a configuration change.
            var showSplash by rememberSaveable { mutableStateOf(true) }
            // beta24: one registry shared by the star field and every screen, so
            // no night star can land inside the 24 dp margin of a text box.
            val starExclusions = remember { StarExclusions() }
            MawaqitiTheme(paletteOverride = GoldenPalettes.of(golden)) {
                CompositionLocalProvider(
                    LocalGoldenPhase provides golden,
                    LocalStarExclusions provides starExclusions
                ) {
                    Box(Modifier.fillMaxSize()) {
                        MawaqitiApp(
                            viewModel = vm,
                            openUpdatesSignal = openUpdatesSignal,
                            openAboutSignal = openAboutSignal
                        )
                        if (showSplash) {
                            NidaaSplash(onFinish = { showSplash = false })
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleUpdateIntent(intent)
        val viewModel: MawaqitiViewModel by viewModels()
        applyDebugPhase(intent, viewModel)
        applyDebugLayout(intent, viewModel)
        applyDebugFontScale(intent, viewModel)
    }

    override fun onResume() {
        super.onResume()
        // Returning from the "install unknown apps" system page resumes the
        // install that was waiting for permission.
        UpdateManager.resumeAfterPermission(this)
        // v2.2.2 (W3): opening the app always revives a frozen clock widget.
        // The broadcast is package-scoped, and the provider renders on its own
        // receiver - the UI thread never waits for a bitmap render.
        ClockWidgetUpdater.requestRefresh(this)
        // v2.2.2 (U2): every return to the foreground re-opens the reminder
        // window if 12 hours have passed since the release was detected.
        UpdateManager.evaluateReminder(this)
    }

    /**
     * Deep links into the app.
     *
     * The update notifications and the home banner land on «التحديثات»
     * ([EXTRA_OPEN_UPDATES]); the polite reminder lands on About
     * ([EXTRA_OPEN_ABOUT]). Both are consumed here so a rotation cannot replay
     * them, and both run from onCreate (cold start) and onNewIntent (warm).
     */
    private fun handleUpdateIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_UPDATES, false) == true) {
            intent.removeExtra(EXTRA_OPEN_UPDATES)
            openUpdatesSignal++
        }
        if (intent?.getBooleanExtra(EXTRA_OPEN_ABOUT, false) == true) {
            intent.removeExtra(EXTRA_OPEN_ABOUT)
            openAboutSignal++
        }
    }

    /**
     * Debug-only widget placement hook, used by the v2.2.2 widget verification:
     *
     * ```
     * adb shell am start -n com.nidaa.prayer/.MainActivity --ez nidaa_pin_widget true
     * ```
     *
     * It asks the launcher to pin the clock widget through the platform's own
     * `requestPinAppWidget` confirmation, so the widget can be placed on a
     * headless emulator where a long-press + drag cannot be scripted. No-op in
     * release builds, exactly like [applyDebugPhase].
     */
    private fun applyDebugPinClockWidget(intent: Intent?) {
        if (!BuildConfig.DEBUG) return
        if (intent?.getBooleanExtra(EXTRA_PIN_WIDGET, false) != true) return
        runCatching {
            val manager = getSystemService(AppWidgetManager::class.java) ?: return@runCatching
            val provider = ComponentName(this, ClockWidgetProvider::class.java)
            if (!manager.isRequestPinAppWidgetSupported) return@runCatching
            manager.requestPinAppWidget(provider, null, null)
        }
    }

    /**
     * Debug-only reminder seed, used to verify the U flow on a device:
     *
     * ```
     * adb shell am start -n com.nidaa.prayer/.MainActivity --ez nidaa_seed_reminder true
     * ```
     *
     * It writes a pending 2.2.3 release anchored 13 hours ago into the updater's
     * own store, then re-runs the same evaluation the app runs on resume, so the
     * real policy (not a flag) decides to show the dialog. No-op in release
     * builds, exactly like [applyDebugPhase].
     */
    private fun applyDebugSeedReminder(intent: Intent?) {
        if (!BuildConfig.DEBUG) return
        if (intent?.getBooleanExtra(EXTRA_SEED_REMINDER, false) != true) return
        lifecycleScope.launch {
            runCatching {
                val store = UpdatesStore(this@MainActivity)
                // v2.2.4 (verify1, B7): seed one patch ABOVE the running build.
                // The old fixed 2.2.3 tag equalled the installed version, so
                // UpdateManager's real "is it newer?" test rejected it and the
                // reminder could never be observed on a 2.2.3 build.
                val current = SemanticVersion.parse(BuildConfig.VERSION_NAME)
                    ?: return@runCatching
                val seeded = SemanticVersion.parse(
                    "${current.major}.${current.minor}.${current.patch + 1}"
                ) ?: return@runCatching
                val release = ReleaseInfo(
                    tag = "v$seeded",
                    version = seeded,
                    pageUrl = ReleaseInfo.RELEASES_PAGE,
                    apkUrl = "https://github.com/amh2002/Nidaa/releases/latest/download/nidaa.apk",
                    apkName = "nidaa.apk",
                    sha256 = null
                )
                store.setPending(release)
                store.anchorPendingUpdate(
                    release,
                    System.currentTimeMillis() - 13L * 60L * 60L * 1000L
                )
                UpdateManager.evaluateReminder(this@MainActivity)
            }
        }
    }

    /**
     * Debug-only in-app font multiplier, used by the v2.2.3 font-scale check:
     *
     * ```
     * adb shell am start -n com.nidaa.prayer/.MainActivity --es nidaa_font_scale 1.2
     * ```
     *
     * It changes the same stored setting the Settings screen writes, so the home
     * re-measures through the real code path while it is already on screen. No-op
     * in release builds, exactly like [applyDebugPhase].
     */
    private fun applyDebugFontScale(intent: Intent?, viewModel: MawaqitiViewModel) {
        if (!BuildConfig.DEBUG) return
        val raw = intent?.getStringExtra(EXTRA_FONT_SCALE) ?: return
        val value = raw.toFloatOrNull() ?: return
        viewModel.setFontScale(value)
    }

    /**
     * Debug-only phase pin: `adb shell am start -n com.nidaa.prayer/.MainActivity
     * --es nidaa_phase night|dawn|morning|afternoon|sunset` (or `auto` to clear).
     * The whole function is a no-op in release builds, and the manifest keeps
     * the activity `singleTop`, so re-launching re-delivers the extra through
     * [onNewIntent].
     */
    private fun applyDebugPhase(intent: Intent?, viewModel: MawaqitiViewModel) {
        if (!BuildConfig.DEBUG) return
        val raw = intent?.getStringExtra(EXTRA_PHASE) ?: return
        viewModel.setPhaseOverride(GoldenPhase.fromKey(raw))
    }

    /**
     * beta23 debug-only layout pin, used to capture the TV dashboard without
     * tapping through Settings:
     * `adb shell am start -n com.nidaa.prayer/.MainActivity --es nidaa_layout tv`
     * (or `mobile`). No-op in release builds, exactly like [applyDebugPhase].
     */
    private fun applyDebugLayout(intent: Intent?, viewModel: MawaqitiViewModel) {
        if (!BuildConfig.DEBUG) return
        val raw = intent?.getStringExtra(EXTRA_LAYOUT) ?: return
        val mode = if (raw.equals("tv", ignoreCase = true)) LayoutMode.TV else LayoutMode.MOBILE
        viewModel.setLayoutMode(mode)
    }

    companion object {
        const val EXTRA_PHASE = "nidaa_phase"

        /** Debug-only layout pin (`tv` / `mobile`). */
        const val EXTRA_LAYOUT = "nidaa_layout"

        /** Debug-only: pin the clock widget (see [applyDebugPinClockWidget]). */
        const val EXTRA_PIN_WIDGET = "nidaa_pin_widget"

        /** Debug-only: seed a pending release so the reminder can be shot. */
        const val EXTRA_SEED_REMINDER = "nidaa_seed_reminder"

        /** Debug-only: set the in-app font multiplier (see [applyDebugFontScale]). */
        const val EXTRA_FONT_SCALE = "nidaa_font_scale"

        /** Explicit deep link from update notifications into «التحديثات». */
        const val EXTRA_OPEN_UPDATES = "nidaa_open_updates"

        /** v2.2.2 (U4): explicit deep link from the reminder into About. */
        const val EXTRA_OPEN_ABOUT = "nidaa_open_about"
    }
}

@Composable
fun MawaqitiApp(
    viewModel: MawaqitiViewModel = viewModel(),
    openUpdatesSignal: Int = 0,
    openAboutSignal: Int = 0
) {
    val storedSettings by viewModel.settingsState.collectAsState()
    val settings = storedSettings ?: AppSettings()
    val city by viewModel.city.collectAsState()
    val day by viewModel.day.collectAsState()
    val today by viewModel.today.collectAsState()
    val goldenPhase by viewModel.goldenPhase.collectAsState()
    val previewingAdhan by viewModel.previewing.collectAsState()
    val isArabic = isArabicLocale()

    // beta 7.95: isolated updater state. The toggle is read from the updater's
    // own DataStore; the banner only appears for an actually newer release.
    val activityContext = LocalContext.current
    val appContext = activityContext.applicationContext
    val updatesStore = remember(appContext) { UpdatesStore(appContext) }
    val updatesEnabled by updatesStore.enabled.collectAsState(initial = true)
    val lastInstall by updatesStore.lastInstallAttempt.collectAsState(initial = null)
    val updateState by UpdateManager.state.collectAsState()
    val permissionPrompt by UpdateManager.permissionPrompt.collectAsState()
    val updateRelease: ReleaseInfo? = when (val current = updateState) {
        is UpdateState.Available -> current.release
        is UpdateState.Downloading -> current.release
        is UpdateState.ReadyToInstall -> current.release
        is UpdateState.NeedsPermission -> current.release
        is UpdateState.Installing -> current.release
        else -> null
    }
    LaunchedEffect(appContext) {
        UpdateManager.loadPending(appContext)
    }

    var permissionDialogFor by remember { mutableStateOf(0L) }
    LaunchedEffect(permissionPrompt) {
        if (permissionPrompt > 0) permissionDialogFor = permissionPrompt
    }

    var selectedTab by rememberSaveable { mutableIntStateOf(DockDestination.HOME.tab) }
    var showCityPicker by rememberSaveable { mutableStateOf(false) }
    // beta24: the About dialog replaces the beta10 About screen.
    var showAbout by rememberSaveable { mutableStateOf(false) }
    // beta32 (Task 1): the adhkar hub is a dock destination now. Only the open
    // section is extra state, and it resets the moment the dock leaves the tab.
    var adhkarSection by rememberSaveable { mutableStateOf<String?>(null) }

    // beta30 (Task 1): the exact-alarm gate.
    //
    // The grant is re-read on every resume, which is exactly when the user
    // comes back from the system page. While it is missing the themed dialog
    // explains the need and deep-links there; the moment it is granted the
    // dialog disappears, the rolling 48-hour plan is rebuilt and no inexact
    // alarm is left behind. Below API 31 `canScheduleExact` is always true, so
    // this whole block is inert on the older devices.
    val lifecycleOwner = LocalLifecycleOwner.current
    var exactAlarmTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) exactAlarmTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val exactAlarmAllowed = remember(exactAlarmTick) {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            NotificationScheduler.canScheduleExact(appContext)
    }
    var exactDialogDismissed by rememberSaveable { mutableStateOf(false) }
    var showExactAlarmDialog by rememberSaveable { mutableStateOf(false) }
    var wasExactAllowed by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(exactAlarmAllowed, exactAlarmTick) {
        val previous = wasExactAllowed
        wasExactAllowed = exactAlarmAllowed
        if (previous == false && exactAlarmAllowed) {
            NotificationScheduler.scheduleAllAsync(appContext)
        }
        if (!exactAlarmAllowed && !exactDialogDismissed) showExactAlarmDialog = true
    }

    // Notification / banner deep link: land on Settings, where «التحديثات» lives.
    LaunchedEffect(openUpdatesSignal) {
        if (openUpdatesSignal > 0) {
            showCityPicker = false
            selectedTab = DockDestination.SETTINGS.tab
        }
    }

    // v2.2.2 (U4): the reminder deep link. Home -> Settings -> About is the
    // stack the owner asked for: About is a dialog over Settings, so back closes
    // the dialog, the next back returns to Home through the existing handler.
    LaunchedEffect(openAboutSignal) {
        if (openAboutSignal > 0) {
            showCityPicker = false
            selectedTab = DockDestination.SETTINGS.tab
            showAbout = true
        }
    }

    // v2.2.2 (U2/U3): the polite reminder, driven by the updater's own state.
    val reminder by UpdateManager.reminder.collectAsState()
    LaunchedEffect(appContext) { UpdateManager.evaluateReminder(appContext) }

    BackHandler(enabled = selectedTab != DockDestination.HOME.tab) {
        selectedTab = DockDestination.HOME.tab
    }

    // beta32: back from an open section returns to the hub. Registered after
    // the tab handler above, so it wins while a section is open.
    BackHandler(enabled = adhkarSection != null) { adhkarSection = null }

    // First launch: pin the app to Arabic explicitly, then persist through
    // AppCompat's autoStoreLocales + our DataStore flag. Using the exact
    // emitted object avoids overwriting a stored English choice.
    LaunchedEffect(storedSettings) {
        val value = storedSettings
        if (value != null && !value.languageInitialized) {
            viewModel.setLanguage(AppLanguage.ARABIC)
        }
    }

    SetSystemBarAppearance(dark = GoldenPalettes.of(goldenPhase).dark)
    ApplyLayoutOrientation(settings.layoutMode)

    // beta 7.9: the user's in-app multiplier composes with the system font
    // scale; settings is observed here, so a change re-renders immediately.
    val systemDensity = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(
            density = systemDensity.density,
            fontScale = systemDensity.fontScale * settings.fontScale
        )
    ) {
    Box(modifier = Modifier.fillMaxSize()) {
        GoldenSkyBackground()

        Scaffold(
            containerColor = Color.Transparent,
            // beta12: the floating dock lives in the Scaffold's bottomBar slot.
            // The slot is transparent apart from the pill itself, and the dock
            // owns the navigation-bar inset plus its 14 dp bottom margin, so the
            // Scaffold hands that whole height to the screens as content
            // padding: nothing can ever hide behind the dock, including the
            // official-timetable note at the end of the home column.
            bottomBar = {
                // beta24: About is a dialog over the home screen now, so the
                // dock is present on every tab and no screen loses its height.
                NidaaDock(
                    selectedTab = selectedTab,
                    onSelect = { destination ->
                        // Leaving the hub closes any open section, so the tab
                        // always re-enters on the section list.
                        if (destination.tab != DockDestination.ADHKAR.tab) {
                            adhkarSection = null
                        }
                        selectedTab = destination.tab
                    }
                )
            }
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                // beta12: one lookup drives the whole content switch; unknown
                // tabs fall back to Home, so a corrupted saved state can never
                // leave a blank screen or steal a future dock slot. beta24 took
                // About out of this switch - it is a dialog now.
                when (DockDestination.forTab(selectedTab)) {
                    // beta32 (Task 1): the hub. One section at a time on top of
                    // the hub list; both live inside the tab, so the dock never
                    // moves and Home keeps the whole height.
                    DockDestination.ADHKAR -> {
                        val section = AdhkarCatalog.section(adhkarSection)
                        if (section == null) {
                            AdhkarHubScreen(
                                onOpenSection = { adhkarSection = it.stem }
                            )
                        } else {
                            AdhkarSectionScreen(
                                section = section,
                                onBack = { adhkarSection = null }
                            )
                        }
                    }

                    DockDestination.QIBLA -> QiblaScreen(
                        city = city,
                        isArabic = isArabic,
                        onBack = { selectedTab = DockDestination.HOME.tab }
                    )

                    DockDestination.SETTINGS -> SettingsScreen(
                        settings = settings,
                        city = city,
                        day = day,
                        isArabic = isArabic,
                        onBack = { selectedTab = DockDestination.HOME.tab },
                        onOpenCityPicker = { showCityPicker = true },
                        onSelectLanguage = viewModel::setLanguage,
                        onSelectClockFormat = viewModel::setClockFormat,
                        onSelectFontScale = viewModel::setFontScale,
                        onSelectWidgetLanguage = viewModel::setWidgetLanguage,
                        onSummerTimeChange = viewModel::setSummerTime,
                        onNotificationsEnabled = viewModel::setNotificationsEnabled,
                        onSelectAdhanSound = viewModel::setAdhanSound,
                        onEventEnabled = viewModel::setEventEnabled,
                        onEventMode = viewModel::setEventMode,
                        onApplyModeToEnabled = viewModel::applyModeToEnabledEvents,
                        onAdhanVolumeChange = viewModel::setAdhanVolume,
                        previewingAdhan = previewingAdhan,
                        onToggleAdhanPreview = viewModel::toggleAdhanPreview,
                        onStopAdhanPreview = viewModel::stopAdhanPreview,
                        updatesEnabled = updatesEnabled,
                        updateState = updateState,
                        onUpdatesEnabled = { enabled ->
                            UpdateManager.setEnabled(appContext, enabled)
                        },
                        onCheckForUpdates = { UpdateManager.checkNow(appContext, manual = true) },
                        onDownloadUpdate = { UpdateManager.download(appContext) },
                        onInstallUpdate = { UpdateManager.install(activityContext) },
                        onOpenReleasesPage = { UpdateManager.openReleasesPage(appContext) },
                        lastInstallAttempt = lastInstall,
                        onOpenInstallSettings = {
                            UpdateManager.openPermissionSettings(activityContext)
                        },
                        onSelectTheme = viewModel::setTheme,
                        onSelectLayout = viewModel::setLayoutMode,
                        onSelectPreAlert = viewModel::setPreAlertMinutes,
                        onSelectHomeDhikr = viewModel::setHomeDhikr,
                        onSelectHomeCountdown = viewModel::setHomeCountdown,
                        onSelectHomeMoonPhase = viewModel::setHomeMoonPhase,
                        onSelectArabicIndic = viewModel::setArabicIndicNumerals,
                    )

                    DockDestination.HOME, null -> {
                        // beta21: the TV dashboard (and its landscape orientation
                        // hint) lives only in TV mode. Below 600 dp of *window*
                        // width - e.g. a phone in portrait - we fall back to the
                        // unchanged mobile home, so nothing can overlap. Mobile
                        // mode never reaches this branch at all.
                        val home: @Composable () -> Unit = {
                            PrayerScreen(
                                city = city,
                                day = day,
                                date = today,
                                isArabic = isArabic,
                                clockFormat = settings.clockFormat,
                                onChooseCity = { showCityPicker = true },
                                onOpenAbout = { showAbout = true },
                                updateRelease = updateRelease,
                                onOpenUpdate = { selectedTab = DockDestination.SETTINGS.tab },
                                // beta25: the adaptive content slot reads the same
                                // settings flow as the rest of the app.
                                homeDhikr = settings.homeDhikr,
                                homeCountdown = settings.homeCountdown,
                                homeMoonPhase = settings.homeMoonPhase,
                                // beta30: home-only numerals. The widget and the
                                // notification path never receive this flag.
                                arabicIndic = settings.arabicIndicNumerals
                            )
                        }
                        if (settings.layoutMode == LayoutMode.TV) {
                            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                if (maxWidth >= TV_MIN_WIDTH) {
                                    TvHomeScreen(
                                        city = city,
                                        day = day,
                                        date = today,
                                        isArabic = isArabic,
                                        clockFormat = settings.clockFormat,
                                        onChooseCity = { showCityPicker = true },
                                        onOpenAbout = { showAbout = true },
                                        updateRelease = updateRelease,
                                        onOpenUpdate = {
                                            selectedTab = DockDestination.SETTINGS.tab
                                        },
                                        arabicIndic = settings.arabicIndicNumerals
                                    )
                                } else {
                                    home()
                                }
                            }
                        } else {
                            home()
                        }
                    }
                }
            }
        }
    }

    if (showCityPicker) {
        CityPickerSheet(
            cities = viewModel.cities,
            selectedCity = city,
            isArabic = isArabic,
            onDismiss = { showCityPicker = false },
            onSelect = viewModel::selectCity
        )
    }

    if (showAbout) {
        AboutDialog(onDismiss = { showAbout = false })
    }

    reminder?.let { due ->
        UpdateReminderDialog(
            versionName = due.remoteVersionName,
            onUpdateNow = {
                UpdateManager.reminderUpdateNow(appContext)
                selectedTab = DockDestination.SETTINGS.tab
            },
            onLater = { UpdateManager.reminderLater() },
            onIgnore = { UpdateManager.reminderIgnore(appContext) }
        )
    }

    if (showExactAlarmDialog && !exactAlarmAllowed) {
        ExactAlarmDialog(
            onAllow = {
                showExactAlarmDialog = false
                NotificationScheduler.openExactAlarmSettings(activityContext)
            },
            onDismiss = {
                showExactAlarmDialog = false
                exactDialogDismissed = true
            }
        )
    }

    if (permissionDialogFor > 0) {
        AlertDialog(
            onDismissRequest = { permissionDialogFor = 0L },
            title = { Text(stringResource(R.string.update_permission_title)) },
            text = { Text(stringResource(R.string.update_permission_message)) },
            confirmButton = {
                TextButton(onClick = {
                    permissionDialogFor = 0L
                    UpdateManager.openPermissionSettings(activityContext)
                }) {
                    Text(stringResource(R.string.update_permission_open_settings))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    permissionDialogFor = 0L
                    UpdateManager.openReleasesPage(activityContext)
                }) {
                    Text(stringResource(R.string.update_permission_open_releases))
                }
            }
        )
    }
    }
}

/**
 * beta21: the minimum *window* width for the TV dashboard.
 *
 * 600 dp is the platform's "large screen" line. A narrower window - notably a
 * phone held in portrait while TV mode is selected - keeps the unchanged mobile
 * home, so the landscape composition can never be squeezed into an overlap.
 */
private val TV_MIN_WIDTH = NidaaDimens.tvDashboardMinWidth

/**
 * beta21: applies the orientation policy of the selected layout.
 *
 * - جوال: exactly the manifest's portrait lock (the setter is skipped because
 *   the activity already reports PORTRAIT, so mobile behaviour is untouched).
 * - تلفاز on a television or a large screen: prefer landscape, rotating with
 *   the sensor so both landscape sides work.
 * - تلفاز on a phone: no lock at all; the user can rotate, and the home falls
 *   back to the mobile layout whenever the window is too narrow.
 */
@Composable
private fun ApplyLayoutOrientation(layoutMode: LayoutMode) {
    val context = LocalContext.current
    val activity = context.findActivity()
    val configuration = LocalConfiguration.current
    val smallestWidth = configuration.smallestScreenWidthDp
    val isTelevision =
        (configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) ==
            Configuration.UI_MODE_TYPE_TELEVISION

    LaunchedEffect(layoutMode, activity, smallestWidth, isTelevision) {
        val host = activity ?: return@LaunchedEffect
        val requested = when {
            layoutMode == LayoutMode.MOBILE -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            isTelevision || smallestWidth >= 600 ->
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        if (host.requestedOrientation != requested) {
            host.requestedOrientation = requested
        }
    }
}

@Composable
private fun SetSystemBarAppearance(dark: Boolean) {
    val view = LocalView.current
    val context = LocalContext.current
    val window = context.findActivity()?.window

    SideEffect {
        if (window != null) {
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}
