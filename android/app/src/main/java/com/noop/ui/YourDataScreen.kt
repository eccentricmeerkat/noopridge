package com.noop.ui

import android.content.Intent
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import com.noop.analytics.AgreementState
import com.noop.analytics.FusionSource
import com.noop.data.ImportSummary
import com.noop.ingest.ActivityFileImporter
import com.noop.ingest.AiAssistantExporter
import com.noop.ingest.AppleHealthImporter
import com.noop.ingest.HealthConnectImporter
import com.noop.ingest.HealthConnectWriter
import com.noop.ingest.LiftingImporter
import com.noop.ingest.NutritionCsvImporter
import com.noop.ingest.SavedExportFile
import com.noop.ingest.TakeDataOutFiles
import com.noop.ingest.WearableExportImporter
import com.noop.ingest.WhoopCsvExporter
import com.noop.ingest.WhoopCsvImporter
import com.noop.ingest.XiaomiBandImporter
import com.noop.ui.haptic.AlertDialog
import com.noop.ui.ridge.RidgeIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

/**
 * RS-12g (`YourData.dc.html`): single-page **Your data** screen replacing the former three tabs
 * (Sources, Fused, Imported), plus the **Where your numbers come from** sub-view.
 *
 * - **Bring data in:** WHOOP history (additive), Health Connect (expandable), Another app or file
 *   (expandable 10-source list with drawn Amazfit icon and Nutrition CSV hook), Count steps with this phone.
 * - **Take data out:** Spreadsheet (.zip of CSVs including journal), PDF report (30 days),
 *   For your AI assistant (7/30/90 day JSON with zero keys/device IDs/notifications/people list).
 * - **Where your numbers come from:** day owner, provenance labels (`MetricDataTagPill`), agreement + Compare,
 *   Latest imports grid, Insights link, "What the labels mean" (`ridgeMetricsRoute(openKinds = true)`),
 *   and 4.0 vs 5.0/MG (opens About).
 * - **Bottom:** Backup and Restore card opening RS-12f (`Destination.BackupSync`).
 */
@Composable
fun YourDataScreen(
    vm: AppViewModel,
    onOpenInsights: () -> Unit,
    onOpenLimitations: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenLabels: () -> Unit = {},
    onOpenAbout: () -> Unit = onOpenLimitations,
    @Suppress("UNUSED_PARAMETER") fused: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showWhereFrom by rememberSaveable { mutableStateOf(false) }
    var hcOpen by rememberSaveable { mutableStateOf(false) }
    var anotherAppOpen by rememberSaveable { mutableStateOf(false) }
    var phoneStepsOn by remember { mutableStateOf(NoopPrefs.phoneSteps(context)) }

    // Health Connect state
    val hcAutoSync by vm.hcAutoSync.collectAsStateWithLifecycle()
    val hcSyncHours by vm.hcSyncHours.collectAsStateWithLifecycle()
    val hcLastSync by vm.hcLastSync.collectAsStateWithLifecycle()
    val hcWriteback by vm.hcWriteback.collectAsStateWithLifecycle()
    val hcWbStatus by vm.hcWritebackStatus.collectAsStateWithLifecycle()
    var hcReadCategories by remember { mutableStateOf(HealthConnectImporter.selectedCategories(context)) }
    var hcGrantedCount by remember { mutableIntStateOf(0) }
    var confirmDisconnectHc by remember { mutableStateOf(false) }
    var confirmDeleteApple by remember { mutableStateOf(false) }
    val healthConnectAvailable = remember {
        HealthConnectImporter.sdkStatus(context) == HealthConnectClient.SDK_AVAILABLE
    }

    // Store counts
    var whoopDays by remember { mutableStateOf<Int?>(null) }
    var whoopWorkouts by remember { mutableStateOf<Int?>(null) }
    var appleDays by remember { mutableStateOf<Int?>(null) }
    var appleWorkouts by remember { mutableStateOf<Int?>(null) }
    var hcDays by remember { mutableStateOf<Int?>(null) }
    var hcWorkouts by remember { mutableStateOf<Int?>(null) }
    var hcMindSessions by remember { mutableStateOf<Int?>(null) }
    var nutritionDays by remember { mutableStateOf<Int?>(null) }
    var nutritionWeighIns by remember { mutableStateOf<Int?>(null) }
    var liftingWorkouts by remember { mutableStateOf<Int?>(null) }
    var activityFiles by remember { mutableStateOf<Int?>(null) }
    var xiaomiDays by remember { mutableStateOf<Int?>(null) }
    var wearableByBrand by remember { mutableStateOf<Map<WearableExportImporter.Brand, Int>>(emptyMap()) }
    var wearPending by rememberSaveable { mutableStateOf<String?>(null) }
    var liftingApps by remember { mutableStateOf(LiftingAppsImported.read(context)) }

    // Fused record + latest imports for "Where your numbers come from"
    var fusedRecord by remember {
        mutableStateOf(FusedRecord(rows = emptyList(), dayOwner = null as FusionSource?, contributingSourceCount = 0))
    }
    var latestImports by remember { mutableStateOf<List<LatestImportTile>>(emptyList()) }
    var comparingRow by remember { mutableStateOf<FusedRow?>(null) }

    // Take data out sheet state
    var activeTakeOut by remember { mutableStateOf<TakeDataOutKind?>(null) }
    var aiDays by rememberSaveable { mutableIntStateOf(30) }
    var creatingExport by remember { mutableStateOf(false) }
    var savedExport by remember { mutableStateOf<SavedExportFile?>(null) }
    var exportError by remember { mutableStateOf<String?>(null) }

    // Background import progress state
    val importRunning by DataImportRunner.running.collectAsStateWithLifecycle()
    val importProgress by DataImportRunner.progress.collectAsStateWithLifecycle()
    var localBusy by remember { mutableStateOf(false) }
    val busy = localBusy || importRunning != null

    val unitSystem = remember { UnitPrefs.system(context) }
    val sourceApple = stringResource(R.string.data_ridge_src_apple)
    val sourceHc = stringResource(R.string.data_ridge_src_hc)
    val importedLabels = mapOf(
        "steps" to stringResource(R.string.data_ridge_k_steps),
        "active_kcal" to stringResource(R.string.data_ridge_k_active),
        "resting_hr" to stringResource(R.string.data_ridge_k_rhr),
        "hrv" to stringResource(R.string.data_ridge_k_hrv),
        "weight" to stringResource(R.string.data_ridge_k_weight),
        "vo2max" to stringResource(R.string.data_ridge_k_vo2),
        "body_fat" to stringResource(R.string.data_ridge_k_fat),
        "spo2" to stringResource(R.string.data_ridge_k_spo2),
    )

    suspend fun refreshAll() {
        val nowS = System.currentTimeMillis() / 1000L
        whoopDays = vm.repo.daysMerged(vm.activeStrapId).size
        whoopWorkouts = vm.repo.workoutsUnion(vm.activeStrapId, 0L, nowS).size
        appleDays = vm.repo.appleDailyCount("apple-health", "0000-01-01", "9999-12-31")
        appleWorkouts = vm.repo.workoutsCount("apple-health", 0L, nowS)
        hcDays = vm.repo.appleDailyCount("health-connect", "0000-01-01", "9999-12-31")
        hcWorkouts = vm.repo.workoutsCount("health-connect", 0L, nowS)
        hcMindSessions = vm.repo.mindSessionsAll().count { it.source == com.noop.data.MindSessionRow.SOURCE_HEALTH_CONNECT }
        nutritionDays = maxOf(
            vm.repo.metricSeriesKeyCount(NutritionCsvImporter.SOURCE_ID, "calories_in"),
            vm.repo.foodDaysCountForSource(NutritionCsvImporter.SOURCE_ID),
        )
        nutritionWeighIns = vm.repo.metricSeriesKeyCount(NutritionCsvImporter.SOURCE_ID, "weight")
        liftingWorkouts = vm.repo.workoutsCount(LiftingImporter.SOURCE_ID, 0L, nowS)
        activityFiles = vm.repo.workoutsCount(ActivityFileImporter.SOURCE_ID, 0L, nowS)
        xiaomiDays = vm.repo.metricSeriesKeyCount(XiaomiBandImporter.DEFAULT_DEVICE_ID, "steps")
        wearableByBrand = WearableExportImporter.Brand.values().associateWith {
            vm.repo.metricSeriesKeyCount(it.sourceId, "rhr") +
                vm.repo.metricSeriesKeyCount(it.sourceId, "sleep_total_min")
        }
        fusedRecord = runCatching { vm.fusedRecordForToday() }.getOrDefault(fusedRecord)
        latestImports = loadLatestImports(vm, unitSystem, sourceApple, sourceHc, importedLabels)
    }

    fun hcRefreshGrants() {
        scope.launch {
            val granted = runCatching {
                HealthConnectImporter.client(context).permissionController.getGrantedPermissions()
            }.getOrDefault(emptySet())
            HealthConnectImporter.migrateSelectionFromGrants(context, granted)
            hcReadCategories = HealthConnectImporter.selectedCategories(context)
            val wanted = HealthConnectImporter.permissionsFor(hcReadCategories)
            hcGrantedCount = granted.count { it in wanted }
        }
    }

    LaunchedEffect(Unit) {
        vm.refreshHcWritebackStatus()
        hcRefreshGrants()
        refreshAll()
    }

    // Intercept system Back when inside "Where your numbers come from" sub-view.
    BackHandler(enabled = showWhereFrom) { showWhereFrom = false }

    // Background import launcher with step progress + rescore/baseline rebuild afterward.
    fun runTrackedImport(key: String, title: String, block: suspend () -> ImportSummary) {
        val steps = listOf(
            "Reading the file",
            "Importing rows",
            "Rebuilding scores & baselines",
            "Finishing",
        )
        val started = DataImportRunner.startWithProgress(
            label = key,
            title = title,
            steps = steps,
            block = block,
            onRescore = {
                withContext(Dispatchers.Main) {
                    vm.loadWorkouts()
                    vm.syncNow()
                }
            },
            onError = { ImportSummary.failure("Import", it.message ?: "failed") },
        ) { summary ->
            if (summary.totalRows > 0) {
                val countsText = summary.counts.entries.joinToString(", ") { "${it.key}=${it.value}" }
                vm.ble.externalLog("Import ${summary.source}: $countsText")
            } else {
                vm.ble.externalLog("Import ${summary.source} failed: ${summary.message}")
            }
            emitImportTrace(context, vm, summary)
            refreshAll()
            Toast.makeText(context, summary.message, Toast.LENGTH_LONG).show()
        }
        if (!started) {
            Toast.makeText(context, context.getString(R.string.import_already_running), Toast.LENGTH_LONG).show()
        }
    }

    // Document pickers
    val whoopImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            wearPending = "whoop"
            runTrackedImport("whoop", "Importing your WHOOP export") {
                WhoopCsvImporter.importZip(context, uri, vm.repo)
            }
        }
    }
    val appleImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runTrackedImport("apple", "Importing Apple Health data") {
            AppleHealthImporter.importExport(context, uri, vm.repo)
        }
    }
    val nutritionImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runTrackedImport("nut", "Importing nutrition CSV") {
            NutritionCsvImporter.importCsv(context, uri, vm.repo)
        }
    }
    val wearableImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runTrackedImport(wearPending ?: "wearable", "Importing your export") {
            WearableExportImporter.importExport(context, uri, vm.repo)
        }
    }
    val xiaomiImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runTrackedImport("mi", "Importing your Mi Band export") {
            XiaomiBandImporter.importExport(context, uri, vm.repo)
        }
    }
    val liftingImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runTrackedImport(wearPending ?: "lifting", "Importing lifting logs") {
            LiftingImporter.importExport(context, uri, vm.repo).also { summary ->
                val app = wearPending
                if (summary.totalRows > 0 && app != null) liftingApps = LiftingAppsImported.add(context, app)
            }
        }
    }
    val activityFileImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) runTrackedImport("gps", "Importing GPS files") {
            ActivityFileImporter.importMany(context, uris, vm.repo).also { summary ->
                if (summary.totalRows > 0) registerActivityFileSource(vm)
            }
        }
    }

    // Health Connect permissions
    val hcPermissionLauncher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract(),
    ) { _ ->
        scope.launch {
            val granted = runCatching {
                HealthConnectImporter.client(context).permissionController.getGrantedPermissions()
            }.getOrDefault(emptySet())
            val selectedPermissions = HealthConnectImporter.permissionsFor(hcReadCategories)
            if (granted.any { it in selectedPermissions }) {
                runTrackedImport("hc", "Syncing Health Connect") {
                    HealthConnectImporter.import(context, vm.repo, ProfileStore.from(context).heightCm)
                }
            } else {
                Toast.makeText(context, "Permission needed: allow NOOP in Health Connect, then tap Sync again.", Toast.LENGTH_LONG).show()
            }
            hcRefreshGrants()
        }
    }

    fun startHealthConnect() {
        scope.launch {
            val granted = runCatching {
                HealthConnectImporter.client(context).permissionController.getGrantedPermissions()
            }.getOrDefault(emptySet())
            HealthConnectImporter.migrateSelectionFromGrants(context, granted)
            hcReadCategories = HealthConnectImporter.selectedCategories(context)
            val historyPrefs = NoopPrefs.of(context)
            val toRequest = HealthConnectImporter.permissionsToRequest(
                hcReadCategories, granted, historyPrefs.getBoolean("hc.historyAsked", false),
            )
            if (toRequest.isEmpty()) {
                runTrackedImport("hc", "Syncing Health Connect") {
                    HealthConnectImporter.import(context, vm.repo, ProfileStore.from(context).heightCm)
                }
            } else {
                HealthConnectImporter.markPermissionsAsked(context, hcReadCategories)
                historyPrefs.edit().putBoolean("hc.historyAsked", true).apply()
                hcPermissionLauncher.launch(toRequest)
            }
        }
    }

    val hcWritePermissionLauncher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract(),
    ) { granted ->
        NoopPrefs.setHcVo2MaxAsked(context, true)
        if (granted.containsAll(HealthConnectWriter.PERMISSIONS)) {
            vm.writebackHealthConnectNow()
        } else {
            vm.setHcWriteback(false)
            Toast.makeText(context, "Health Connect write access not granted.", Toast.LENGTH_LONG).show()
        }
    }

    val hcVo2MaxPermissionLauncher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract(),
    ) { _ ->
        NoopPrefs.setHcVo2MaxAsked(context, true)
        vm.writebackHealthConnectNow()
    }

    fun startWriteback() {
        scope.launch {
            val granted = runCatching {
                HealthConnectImporter.client(context).permissionController.getGrantedPermissions()
            }.getOrDefault(emptySet())
            if (granted.containsAll(HealthConnectWriter.PERMISSIONS + HealthConnectWriter.EXERCISE_PERMISSIONS)) {
                if (!granted.containsAll(HealthConnectWriter.VO2MAX_PERMISSIONS) &&
                    !NoopPrefs.hcVo2MaxAsked(context)
                ) {
                    hcVo2MaxPermissionLauncher.launch(HealthConnectWriter.VO2MAX_PERMISSIONS)
                } else {
                    vm.writebackHealthConnectNow()
                }
            } else {
                hcWritePermissionLauncher.launch(
                    HealthConnectWriter.PERMISSIONS + HealthConnectWriter.EXERCISE_PERMISSIONS +
                        HealthConnectWriter.VO2MAX_PERMISSIONS,
                )
            }
        }
    }

    // Derived UI state
    val hasWhoop = (whoopDays ?: 0) > 0 || (whoopWorkouts ?: 0) > 0
    val hasApple = (appleDays ?: 0) > 0 || (appleWorkouts ?: 0) > 0
    val hasNutrition = (nutritionDays ?: 0) > 0 || (nutritionWeighIns ?: 0) > 0
    val hasHcRows = (hcDays ?: 0) > 0 || (hcWorkouts ?: 0) > 0 || (hcMindSessions ?: 0) > 0
    val hcState = com.noop.ingest.HealthConnectState.of(
        HealthConnectImporter.sdkStatus(context), hcGrantedCount, hasHcRows, busy,
    )
    val hasHc = com.noop.ingest.HealthConnectState.isConnected(hcState)

    val whoopSub = if (hasWhoop) {
        stringResource(R.string.rs12g_whoop_subtitle_done, whoopDays ?: 0, whoopWorkouts ?: 0)
    } else {
        stringResource(R.string.rs12g_whoop_subtitle_idle)
    }
    val hcSub = if (hasHc && hcLastSync > 0L) {
        stringResource(
            R.string.rs12g_hc_subtitle_on,
            DateUtils.getRelativeTimeSpanString(hcLastSync).toString(),
            hcSyncHours,
        )
    } else {
        stringResource(R.string.rs12g_hc_subtitle_off)
    }

    fun pick(key: String, launcher: androidx.activity.result.ActivityResultLauncher<Array<String>>) {
        wearPending = key
        launcher.launch(arrayOf("*/*"))
    }
    val brandDone = { b: WearableExportImporter.Brand -> (wearableByBrand[b] ?: 0) > 0 }
    val anotherAppRows = listOf(
        WearableImportRow(
            "apple", uiString(R.string.l10n_data_sources_screen_apple_health_b19b87da),
            stringResource(R.string.data_ridge_apple_d), RidgeIcons.heart, Ridge.dataHeart, hasApple,
        ) { pick("apple", appleImportLauncher) },
        // Clean hook for Food nutrition CSV (RS-13 #1 will extend food import here).
        WearableImportRow(
            "nut", stringResource(R.string.data_ridge_nut),
            stringResource(R.string.data_ridge_nut_d), RidgeIcons.food, Ridge.dataEnergy, hasNutrition,
        ) { pick("nut", nutritionImportLauncher) },
        WearableImportRow(
            "oura", stringResource(R.string.data_ridge_w_oura_t), stringResource(R.string.data_ridge_w_oura_d),
            RidgeIcons.wearOura, Ridge.dataHrv, brandDone(WearableExportImporter.Brand.OURA),
        ) { pick("oura", wearableImportLauncher) },
        WearableImportRow(
            "fitbit", stringResource(R.string.data_ridge_w_fitbit_t), stringResource(R.string.data_ridge_w_fitbit_d),
            RidgeIcons.wearFitbit, Ridge.dataBreath, brandDone(WearableExportImporter.Brand.FITBIT),
        ) { pick("fitbit", wearableImportLauncher) },
        WearableImportRow(
            "garmin", stringResource(R.string.data_ridge_w_garmin_t), stringResource(R.string.data_ridge_w_garmin_d),
            RidgeIcons.wearGarmin, Ridge.effort, brandDone(WearableExportImporter.Brand.GARMIN),
        ) { pick("garmin", wearableImportLauncher) },
        WearableImportRow(
            "mi", stringResource(R.string.data_ridge_w_mi_t), stringResource(R.string.data_ridge_w_mi_d),
            RidgeIcons.wearMiBand, RidgeShade.cF0A860, (xiaomiDays ?: 0) > 0,
        ) { pick("mi", xiaomiImportLauncher) },
        // Open point 7: drawn Amazfit icon until an official one is supplied; importer not yet available.
        WearableImportRow(
            "amazfit", stringResource(R.string.data_ridge_w_amazfit_t), stringResource(R.string.data_ridge_w_amazfit_d),
            RidgeIcons.wearAmazfit, RidgeShade.cFF8A65, imported = false, available = false,
        ),
        WearableImportRow(
            "hevy", stringResource(R.string.data_ridge_w_hevy_t), stringResource(R.string.data_ridge_w_hevy_d),
            RidgeIcons.wearHevy, Ridge.effort, "hevy" in liftingApps || (liftingWorkouts ?: 0) > 0,
        ) { pick("hevy", liftingImportLauncher) },
        WearableImportRow(
            "liftosaur", stringResource(R.string.data_ridge_w_liftosaur_t), stringResource(R.string.data_ridge_w_liftosaur_d),
            RidgeIcons.wearLiftosaur, Ridge.stateGood, "liftosaur" in liftingApps,
        ) { pick("liftosaur", liftingImportLauncher) },
        WearableImportRow(
            "gps", stringResource(R.string.data_ridge_w_gps_t), stringResource(R.string.data_ridge_w_gps_d),
            RidgeIcons.wearGps, RidgeShade.c5FE6C3, (activityFiles ?: 0) > 0,
        ) {
            wearPending = "gps"
            activityFileImportLauncher.launch(arrayOf("*/*"))
        },
    )

    val conflictCount = fusedRecord.rows.count { it.point.agreement == AgreementState.CONFLICT }

    val pageTitle = if (showWhereFrom) {
        stringResource(R.string.rs12g_from_title)
    } else {
        stringResource(R.string.hub_your_data_title)
    }
    val pageSubtitle = if (showWhereFrom) {
        stringResource(R.string.rs12g_from_subtitle)
    } else {
        stringResource(R.string.data_ridge_line)
    }

    LazyScreenScaffold(
        title = pageTitle,
        subtitle = pageSubtitle,
        rowSpacing = 14.dp,
    ) {
        if (!showWhereFrom) {
            item {
                YourDataMainContent(
                    state = YourDataMainUiState(
                        whoopSubtitle = whoopSub,
                        whoopImported = hasWhoop,
                        whoopWorking = importRunning == "whoop",
                        hcConnected = hasHc,
                        hcSubtitle = hcSub,
                        hcOpen = hcOpen,
                        anotherAppOpen = anotherAppOpen,
                        anotherAppImportedCount = anotherAppRows.count { it.imported },
                        anotherAppRows = anotherAppRows,
                        anotherAppBusyKey = importRunning?.takeIf { it != "whoop" && it != "hc" },
                        phoneStepsOn = phoneStepsOn,
                        conflictCount = conflictCount,
                        busy = busy,
                    ),
                    onImportWhoop = { whoopImportLauncher.launch(arrayOf("*/*")) },
                    onToggleHc = { hcOpen = !hcOpen },
                    hcExpandedContent = {
                        if (healthConnectAvailable) {
                            Text(
                                stringResource(R.string.data_ridge_read).uppercase(),
                                style = RidgeType.eyebrow.copy(fontSize = 10.sp),
                                color = Ridge.inkSubtle,
                            )
                            HealthConnectCategorySelector(
                                selected = hcReadCategories,
                                onSelectionChange = { categories ->
                                    hcReadCategories = categories
                                    HealthConnectImporter.setSelectedCategories(context, categories)
                                },
                            )
                            RidgeToggleRow(
                                title = stringResource(R.string.data_ridge_auto),
                                note = if (hcLastSync == 0L) {
                                    stringResource(R.string.data_ridge_never)
                                } else {
                                    stringResource(R.string.data_ridge_last_sync, DateUtils.getRelativeTimeSpanString(hcLastSync).toString())
                                },
                                on = hcAutoSync,
                            ) { on ->
                                vm.setHcAutoSync(on)
                                if (on) startHealthConnect()
                            }
                            if (hcAutoSync) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        uiString(R.string.l10n_data_sources_screen_every_3560d90b),
                                        style = TextStyle(fontSize = 13.sp),
                                        color = Ridge.inkMuted,
                                    )
                                    SegmentedPillControl(
                                        items = listOf(6, 12, 24),
                                        selection = hcSyncHours,
                                        label = { "${it}h" },
                                        onSelect = { vm.setHcSyncHours(it) },
                                    )
                                }
                            }
                            RidgeToggleRow(
                                title = stringResource(R.string.data_ridge_share),
                                note = when {
                                    !hcWriteback -> stringResource(R.string.data_ridge_share_off)
                                    hcWbStatus.code == NoopPrefs.HC_WB_PERMISSION_DENIED -> stringResource(R.string.data_ridge_share_paused)
                                    hcWbStatus.code == NoopPrefs.HC_WB_REMOTE_ERROR -> stringResource(R.string.data_ridge_share_failed)
                                    hcWbStatus.code.isNotEmpty() -> stringResource(
                                        R.string.data_ridge_share_last,
                                        DateUtils.getRelativeTimeSpanString(hcWbStatus.atMs).toString(),
                                    )
                                    else -> stringResource(R.string.data_ridge_share_never)
                                },
                                on = hcWriteback,
                            ) { on ->
                                vm.setHcWriteback(on)
                                if (on) startWriteback()
                            }
                            RidgeSourceButton(
                                text = stringResource(if (hasHc) R.string.rs12g_hc_sync_now else R.string.rs12g_hc_connect),
                                enabled = !busy,
                                onClick = { startHealthConnect() },
                            )
                            if (hcState == com.noop.ingest.HcState.PERMISSION_NEEDED) {
                                RidgeSourceButton(stringResource(R.string.data_ridge_hc_open_settings), enabled = !busy) {
                                    runCatching {
                                        context.startActivity(
                                            Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                        )
                                    }
                                }
                            }
                            if (hasHc || hcAutoSync || hcWriteback) {
                                Text(
                                    stringResource(R.string.data_ridge_hc_disconnect),
                                    style = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
                                    color = Ridge.inkMuted,
                                    modifier = Modifier
                                        .clickable(enabled = !busy) { confirmDisconnectHc = true }
                                        .padding(vertical = 6.dp),
                                )
                            }
                        } else {
                            Text(
                                stringResource(R.string.data_ridge_hc_missing),
                                style = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
                                color = Ridge.inkMuted,
                            )
                        }
                    },
                    onToggleAnotherApp = { anotherAppOpen = !anotherAppOpen },
                    onTogglePhoneSteps = { on ->
                        phoneStepsOn = on
                        NoopPrefs.setPhoneSteps(context, on)
                    },
                    onOpenTakeOut = { kind ->
                        savedExport = null
                        exportError = null
                        creatingExport = false
                        activeTakeOut = kind
                    },
                    onOpenWhereFrom = { showWhereFrom = true },
                    onOpenBackup = onOpenBackup,
                    appleRemoveAction = if (hasApple) {
                        {
                            Text(
                                stringResource(R.string.data_ridge_apple_rm),
                                style = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
                                color = Ridge.inkMuted,
                                modifier = Modifier
                                    .clickable(enabled = !busy) { confirmDeleteApple = true }
                                    .padding(vertical = 8.dp),
                            )
                        }
                    } else {
                        null
                    },
                )
            }
        } else {
            item {
                YourDataFromSubView(
                    record = fusedRecord,
                    dayLabel = "Today",
                    latestImports = latestImports,
                    onCompare = { comparingRow = it },
                    onOpenInsights = onOpenInsights,
                    onOpenLabels = onOpenLabels,
                    onOpenAbout = onOpenAbout,
                )
            }
        }
    }

    // Take data out sheet
    activeTakeOut?.let { kind ->
        TakeDataOutSheet(
            kind = kind,
            aiDays = aiDays,
            onSelectAiDays = { aiDays = it },
            creating = creatingExport,
            savedFileName = savedExport?.fileName,
            savedLocation = savedExport?.displayLocation,
            errorMessage = exportError,
            onCreate = {
                creatingExport = true
                exportError = null
                scope.launch {
                    val result = runCatching {
                        withContext(Dispatchers.IO) {
                            val today = LocalDate.now()
                            when (kind) {
                                TakeDataOutKind.SPREADSHEET -> {
                                    val (bytes, _) = WhoopCsvExporter.exportZipBytes(vm.repo, vm.activeStrapId)
                                    TakeDataOutFiles.saveToDocumentsNoop(
                                        context = context,
                                        fileName = "noop-export-$today.zip",
                                        mimeType = "application/zip",
                                        bytes = bytes,
                                    )
                                }
                                TakeDataOutKind.PDF_REPORT -> {
                                    val days = vm.repo.daysMerged(vm.activeStrapId)
                                    val stressRows = runCatching {
                                        vm.repo.metricSeries("my-whoop", "stress", "0000-01-01", "9999-12-31")
                                    }.getOrDefault(emptyList())
                                    val stressMap = stressRows.associate { it.day to it.value }
                                    val pdfBytes = TrendsReportShare.renderPdfBytes(
                                        context = context,
                                        days = days,
                                        range = ReportRange.Days30,
                                        stressByDay = stressMap,
                                    ) ?: error("PDF render failed")
                                    TakeDataOutFiles.saveToDocumentsNoop(
                                        context = context,
                                        fileName = "noop-trends-$today.pdf",
                                        mimeType = "application/pdf",
                                        bytes = pdfBytes,
                                    )
                                }
                                TakeDataOutKind.AI_ASSISTANT -> {
                                    val jsonBytes = AiAssistantExporter.exportJsonBytes(
                                        repo = vm.repo,
                                        deviceId = vm.activeStrapId,
                                        windowDays = aiDays,
                                        today = today,
                                    )
                                    TakeDataOutFiles.saveToDocumentsNoop(
                                        context = context,
                                        fileName = AiAssistantExporter.fileName(aiDays, today),
                                        mimeType = "application/json",
                                        bytes = jsonBytes,
                                    )
                                }
                            }
                        }
                    }
                    creatingExport = false
                    result.onSuccess { savedExport = it }
                        .onFailure { exportError = it.message ?: context.getString(R.string.rs12g_out_failed) }
                }
            },
            onShare = {
                val saved = savedExport ?: return@TakeDataOutSheet
                TakeDataOutFiles.share(context, saved, saved.fileName)
                activeTakeOut = null
            },
            onDismiss = { activeTakeOut = null },
        )
    }

    // Compare dialog for "Sources differ"
    comparingRow?.let { row ->
        YourDataCompareDialog(row = row, onDismiss = { comparingRow = null })
    }

    // Background import progress dialog
    importProgress?.let { prog ->
        YourDataImportProgressDialog(
            state = prog,
            onCancel = { DataImportRunner.cancel() },
            onHide = { DataImportRunner.hideProgress() },
            onDone = { DataImportRunner.dismissProgress() },
        )
    }

    // Disconnect Health Connect confirmation
    if (confirmDisconnectHc) {
        AlertDialog(
            onDismissRequest = { confirmDisconnectHc = false },
            containerColor = Ridge.bg400,
            title = { Text(stringResource(R.string.data_ridge_hc_disconnect), style = NoopType.title2, color = Palette.textPrimary) },
            text = { Text(stringResource(R.string.data_ridge_hc_disconnect_body), style = NoopType.subhead, color = Palette.textSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDisconnectHc = false
                    vm.setHcAutoSync(false)
                    vm.setHcWriteback(false)
                    scope.launch {
                        runCatching {
                            HealthConnectImporter.client(context).permissionController.revokeAllPermissions()
                        }
                        vm.ble.externalLog("Health Connect: disconnected (permissions revoked, auto-sync and sharing off)")
                        hcRefreshGrants()
                        refreshAll()
                        Toast.makeText(context, context.getString(R.string.data_ridge_hc_disconnected), Toast.LENGTH_LONG).show()
                    }
                }) {
                    Text(stringResource(R.string.data_ridge_hc_disconnect_go), style = NoopType.body, color = Palette.statusCritical)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDisconnectHc = false }) {
                    Text(uiString(R.string.l10n_data_sources_screen_cancel_77dfd213), style = NoopType.body, color = Palette.textSecondary)
                }
            },
        )
    }

    // Remove Apple Health imported data confirmation
    if (confirmDeleteApple) {
        AlertDialog(
            onDismissRequest = { confirmDeleteApple = false },
            containerColor = Palette.surfaceOverlay,
            title = {
                Text(uiString(R.string.l10n_data_sources_screen_remove_apple_health_imported_data_5f878502), style = NoopType.title2, color = Palette.textPrimary)
            },
            text = {
                Text(
                    uiString(R.string.l10n_data_sources_screen_this_permanently_deletes_everything_imported_from_f42e760e),
                    style = NoopType.subhead,
                    color = Palette.textSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteApple = false
                    localBusy = true
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) { vm.deletePairedDeviceData("apple-health") }
                        }
                        vm.ble.externalLog("Import apple-health: imported data removed")
                        refreshAll()
                        vm.loadWorkouts()
                        localBusy = false
                        Toast.makeText(context, "Removed Apple Health imported data.", Toast.LENGTH_LONG).show()
                    }
                }) {
                    Text(uiString(R.string.l10n_data_sources_screen_remove_e963907d), style = NoopType.body, color = Palette.statusCritical)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteApple = false }) {
                    Text(uiString(R.string.l10n_data_sources_screen_cancel_77dfd213), style = NoopType.body, color = Palette.textSecondary)
                }
            },
        )
    }
}

private suspend fun loadLatestImports(
    vm: AppViewModel,
    unitSystem: UnitSystem,
    sourceApple: String,
    sourceHc: String,
    labels: Map<String, String>,
): List<LatestImportTile> {
    val out = mutableListOf<LatestImportTile>()
    val devices = listOf("apple-health" to sourceApple, "health-connect" to sourceHc)
    val keys = listOf(
        Triple("steps", "steps", true),
        Triple("active_kcal", "active_kcal", true),
        Triple("resting_hr", "resting_hr", false),
        Triple("hrv", "hrv", false),
        Triple("weight", "weight", true),
        Triple("vo2max", "vo2max", true),
        Triple("body_fat", "body_fat", false),
        Triple("spo2", "spo2", false),
    )
    for ((_, key, daily) in keys) {
        var best: Triple<String, Double, String>? = null
        for ((dev, name) in devices) {
            val pts: List<Pair<String, Double>> = runCatching {
                if (daily) {
                    val rows = vm.repo.appleDaily(dev, "0000-00-00", "9999-99-99")
                    when (key) {
                        "steps" -> rows.mapNotNull { r -> r.steps?.let { r.day to it.toDouble() } }
                        "active_kcal" -> rows.mapNotNull { r -> r.activeKcal?.let { r.day to it } }
                        "vo2max" -> rows.mapNotNull { r -> r.vo2max?.let { r.day to it } }
                        else -> rows.mapNotNull { r -> r.weightKg?.let { r.day to it } }
                    }
                } else {
                    vm.repo.metricSeries(dev, key, "0000-00-00", "9999-99-99").map { it.day to it.value }
                }
            }.getOrDefault(emptyList())
            val last = pts.maxByOrNull { it.first } ?: continue
            if (best == null || last.first > best.first) best = Triple(last.first, last.second, name)
        }
        val b = best ?: continue
        val v = b.second
        val text = when (key) {
            "steps" -> String.format(Locale.US, "%,d", v.roundToInt())
            "active_kcal" -> "${v.roundToInt()} kcal"
            "resting_hr" -> "${v.roundToInt()} bpm"
            "hrv" -> "${v.roundToInt()} ms"
            "weight" -> UnitFormatter.massFromKilograms(v, unitSystem)
            "vo2max" -> String.format(Locale.US, "%.1f", v)
            "body_fat" -> String.format(Locale.US, "%.1f%%", v)
            else -> "${v.roundToInt()}%"
        }
        out += LatestImportTile(labels.getValue(key), text, b.third)
    }
    return out
}
