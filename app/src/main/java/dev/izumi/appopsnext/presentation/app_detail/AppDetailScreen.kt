package dev.izumi.appopsnext.presentation.app_detail

import android.app.AppOpsManager
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import dev.izumi.appopsnext.appops.AppOpRuntimePermissionCatalog
import dev.izumi.appopsnext.presentation.components.FavoriteIntroSheet
import dev.izumi.appopsnext.presentation.components.FavoriteOperationRow
import dev.izumi.appopsnext.presentation.components.FavoriteOperations
import dev.izumi.appopsnext.presentation.components.MainPageSectionTitle
import dev.izumi.appopsnext.presentation.components.rememberFavoriteOperations
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.izumi.appopsnext.AppOpsNextApplication
import dev.izumi.appopsnext.R
import dev.izumi.appopsnext.appops.changes.AppOpChangeRecords
import dev.izumi.appopsnext.appops.changes.AppOpChangeStatus
import dev.izumi.appopsnext.appops.RuntimePermissionAppOpsMapping
import dev.izumi.appopsnext.appops.SystemDefaultMode
import dev.izumi.appopsnext.appops.model.AppOpEntry
import dev.izumi.appopsnext.appops.model.AppOpNames
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import dev.izumi.appopsnext.presentation.batch.BatchSelectionControls
import dev.izumi.appopsnext.presentation.batch.BatchOperationUiState
import androidx.compose.runtime.saveable.rememberSaveable
import dev.izumi.appopsnext.presentation.batch.StringSelectionSaver
import dev.izumi.appopsnext.presentation.batch.toggleVisibleSelection
import dev.izumi.appopsnext.appops.command.AppOpMode
import dev.izumi.appopsnext.appops.model.AppOpsReadFailureReason
import dev.izumi.appopsnext.appops.model.AppOpScope
import dev.izumi.appopsnext.appops.model.PackageOpsSnapshot
import dev.izumi.appopsnext.apps.RequestedPermissions
import dev.izumi.appopsnext.apps.model.InstalledApp
import dev.izumi.appopsnext.presentation.batch.PermissionBatchSelection
import dev.izumi.appopsnext.presentation.batch.TemplatePickerDialog
import dev.izumi.appopsnext.presentation.components.AppDropdownMenu
import dev.izumi.appopsnext.presentation.components.AppDropdownMenuItem
import dev.izumi.appopsnext.presentation.components.AppIcon
import dev.izumi.appopsnext.presentation.components.CompactSearchField
import dev.izumi.appopsnext.presentation.components.EmptyStateContent
import dev.izumi.appopsnext.presentation.components.EmptyStateIcons
import dev.izumi.appopsnext.settings.UserSettingsDefaults
import dev.izumi.appopsnext.ui.theme.mainPageHeadingWeight
import dev.izumi.appopsnext.templates.model.PermissionTemplate
import java.util.Locale
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDetailScreen(
    uiState: AppDetailUiState,
    batchState: BatchOperationUiState,
    modeChangeState: AppOpModeChangeUiState,
    searchQuery: String,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onModeChangeRequested: (
        String,
        AppOpScope,
        AppOpMode,
        AppOpMode,
    ) -> Unit,
    onModeChangeConfirmed: (guard: Boolean, temporary: Boolean) -> Unit,
    onModeChangeDismissed: () -> Unit,
    onDenyFallbackNoticeDismissed: (Boolean) -> Unit,
    onPermissionFlagNoticeDismissed: (Boolean) -> Unit,
    onForegroundAlternativeRequested: () -> Unit,
    templates: List<PermissionTemplate>,
    onTemplateApplyRequested:
        (PermissionTemplate, InstalledApp) -> Unit,
    onPermissionBatchRequested: (
        InstalledApp,
        List<PermissionBatchSelection>,
        AppOpMode,
    ) -> Unit,
    onOpenConnectionSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val app = uiState.appOrNull()
    val application = LocalContext.current.applicationContext as AppOpsNextApplication
    val showRelated by application.appDetailPermissionMode.collectAsStateWithLifecycle()
    val cachedDetails by application.appDetailDisplayCache.details.collectAsStateWithLifecycle()
    val cachedDetail = if (app != null && showRelated != null) {
        val cache = application.appDetailDisplayCache
        val requested = cache.keyOf(app, showRelated == true)?.let(cachedDetails::get)
        requested ?: if (showRelated == false) {
            cache.keyOf(app, true)?.let(cachedDetails::get)?.copy(relatedOperations = null)
        } else {
            null
        }
    } else {
        null
    }
    val waitingForBackend = uiState is AppDetailUiState.WaitingForBackend
    var batchSelectionMode by rememberSaveable(app?.packageName) {
        mutableStateOf(false)
    }
    var selectedBatchKeys by rememberSaveable(app?.packageName, stateSaver = StringSelectionSaver) {
        mutableStateOf(emptySet<String>())
    }
    var selectedBatchMode by rememberSaveable(app?.packageName) {
        mutableStateOf(AppOpMode.IGNORE)
    }
    var showTemplatePicker by rememberSaveable(app?.packageName) {
        mutableStateOf(false)
    }
    var awaitingBatchResult by rememberSaveable(app?.packageName) { mutableStateOf(false) }
    LaunchedEffect(batchState) {
        if (awaitingBatchResult && batchState is BatchOperationUiState.Finished) {
            batchSelectionMode = false
            selectedBatchKeys = emptySet()
            awaitingBatchResult = false
        } else if (batchState is BatchOperationUiState.Idle) {
            awaitingBatchResult = false
        }
    }
    val exitBatchSelection = {
        batchSelectionMode = false
        selectedBatchKeys = emptySet()
    }
    BackHandler(enabled = batchSelectionMode && !showTemplatePicker) {
        exitBatchSelection()
    }
    val handleBack = {
        if (batchSelectionMode) exitBatchSelection() else onBack()
    }
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = app?.label
                            ?: stringResource(R.string.app_detail_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = mainPageHeadingWeight(),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = handleBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_ph_arrow_left),
                            contentDescription = stringResource(
                                R.string.action_back,
                            ),
                        )
                    }
                },
                actions = {
                    if (waitingForBackend && cachedDetail != null) {
                        IconButton(onClick = onOpenConnectionSettings) {
                            Icon(
                                painter = painterResource(R.drawable.ic_ph_plugs),
                                contentDescription = stringResource(R.string.app_detail_open_connection),
                            )
                        }
                    } else if (uiState is AppDetailUiState.Loading || uiState is AppDetailUiState.Ready) {
                        val actionsEnabled = uiState is AppDetailUiState.Ready
                        IconButton(onClick = { showTemplatePicker = true }, enabled = actionsEnabled) {
                            Icon(
                                painter = painterResource(
                                    R.drawable.ic_ph_file_text,
                                ),
                                contentDescription = stringResource(
                                    R.string.batch_apply_template,
                                ),
                            )
                        }
                        IconButton(
                            enabled = actionsEnabled,
                            onClick = {
                                batchSelectionMode = !batchSelectionMode
                                selectedBatchKeys = emptySet()
                            },
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (batchSelectionMode) {
                                        R.drawable.ic_ph_x
                                    } else {
                                        R.drawable.ic_ph_list_checks
                                    },
                                ),
                                contentDescription = stringResource(
                                    if (batchSelectionMode) {
                                        R.string.batch_cancel_selection
                                    } else {
                                        R.string.batch_action
                                    },
                                ),
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
    ) { contentPadding ->
        when {
            uiState is AppDetailUiState.Idle -> Unit

            // The top bar already names the app, so the page is left to the wait.
            waitingForBackend && cachedDetail == null -> EmptyStateContent(
                icon = R.drawable.ic_ph_plugs,
                title = stringResource(R.string.app_detail_waiting_backend_title),
                detail = stringResource(R.string.app_detail_waiting_backend),
                actionLabel = stringResource(R.string.app_detail_open_connection),
                onAction = onOpenConnectionSettings,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding),
            )

            uiState is AppDetailUiState.Failure -> FailureContent(
                reason = uiState.reason,
                onRefresh = onRefresh,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding),
            )

            else -> {
                val targetApp = requireNotNull(app)
                key(targetApp.uid, targetApp.packageName) {
                    DetailContent(
                        app = targetApp,
                        snapshot = (uiState as? AppDetailUiState.Ready)?.snapshot,
                        cachedDetail = cachedDetail,
                        showRelated = showRelated,
                        waitingForBackend = waitingForBackend,
                        modeChangeState = modeChangeState,
                        searchQuery = searchQuery,
                        batchSelectionMode = batchSelectionMode,
                        selectedBatchKeys = selectedBatchKeys,
                        selectedBatchMode = selectedBatchMode,
                        onSearchQueryChange = onSearchQueryChange,
                        onBatchSelectionChange = { key, selected ->
                            selectedBatchKeys = if (selected) {
                                selectedBatchKeys + key
                            } else {
                                selectedBatchKeys - key
                            }
                        },
                        onBatchModeChange = { selectedBatchMode = it },
                        onApplyPermissionBatch = { selections ->
                            awaitingBatchResult = true
                            onPermissionBatchRequested(targetApp, selections, selectedBatchMode)
                        },
                        onModeChangeRequested = onModeChangeRequested,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(contentPadding),
                    )
                }
            }

        }
    }

    ModeChangeDialog(
        state = modeChangeState,
        onConfirm = onModeChangeConfirmed,
        onDismiss = onModeChangeDismissed,
        onDenyFallbackNoticeDismiss =
            onDenyFallbackNoticeDismissed,
        onPermissionFlagNoticeDismiss =
            onPermissionFlagNoticeDismissed,
        onForegroundAlternativeRequested =
            onForegroundAlternativeRequested,
    )

    if (showTemplatePicker && app != null) {
        TemplatePickerDialog(
            templates = templates,
            onSelect = { template ->
                showTemplatePicker = false
                onTemplateApplyRequested(template, app)
            },
            onDismiss = { showTemplatePicker = false },
        )
    }
}

@Composable
private fun DetailContent(
    app: InstalledApp,
    snapshot: PackageOpsSnapshot?,
    cachedDetail: CachedAppDetail?,
    showRelated: Boolean?,
    waitingForBackend: Boolean,
    modeChangeState: AppOpModeChangeUiState,
    searchQuery: String,
    batchSelectionMode: Boolean,
    selectedBatchKeys: Set<String>,
    selectedBatchMode: AppOpMode,
    onSearchQueryChange: (String) -> Unit,
    onBatchSelectionChange: (String, Boolean) -> Unit,
    onBatchModeChange: (AppOpMode) -> Unit,
    onApplyPermissionBatch: (List<PermissionBatchSelection>) -> Unit,
    onModeChangeRequested: (
        String,
        AppOpScope,
        AppOpMode,
        AppOpMode,
    ) -> Unit,
    modifier: Modifier = Modifier,
) {
    val applyingRequest =
        (modeChangeState as? AppOpModeChangeUiState.Applying)?.request
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val alternateLocale = remember(configuration) {
        if (configuration.locales[0]?.language == Locale.ENGLISH.language) {
            Locale.SIMPLIFIED_CHINESE
        } else {
            Locale.ENGLISH
        }
    }
    val alternateContext = remember(context, configuration, alternateLocale) {
        context.createConfigurationContext(
            Configuration(configuration).apply {
                setLocale(alternateLocale)
            },
        )
    }
    val entries = snapshot?.entries.orEmpty()
    val application = context.applicationContext as AppOpsNextApplication
    val settings = application.userSettingsRepository
    val requestedPermissions = key(app, waitingForBackend) {
        if (!waitingForBackend) {
            val permissionFlow = remember(app) {
                application.installedAppsRepository.observeRequestedPermissions(
                    app = app,
                    currentUserId = application.userAppsRepository.currentUserId,
                    loadOtherUser = { app ->
                        application.appOpsRepository.loadRequestedPermissionsForUser(
                            app.packageName, app.uid, requireNotNull(app.userId),
                        )
                    },
                )
            }
            permissionFlow.collectAsStateWithLifecycle(RequestedPermissions.Loading).value
        } else {
            null
        }
    }
    val platformEvidence = key(app, (requestedPermissions as? RequestedPermissions.Available)?.hasExclusiveUid) {
        if (requestedPermissions is RequestedPermissions.Available) {
            produceState<AppDetailPermissionFilter.PlatformEvidence?>(null) {
                value = withContext(Dispatchers.IO) {
                    AppDetailPermissionFilter.PlatformEvidence(
                        defaultModes = application.structuredAppOpsReads.detailDefaultModes,
                        derivesModesForExclusiveUid =
                            requestedPermissions.hasExclusiveUid && RuntimePermissionAppOpsMapping.isEnabled(),
                        operationsByPermission = application.structuredAppOpsReads.operationsByPermission,
                    )
                }
            }.value
        } else {
            null
        }
    }
    val declaredOperations = remember(requestedPermissions, platformEvidence) {
        val declarations = (requestedPermissions as? RequestedPermissions.Available)?.names
            ?: return@remember emptyList()
        AppOpRuntimePermissionCatalog.operationsForDeclarations(
            permissions = declarations,
            permissionToOp = AppOpsManager::permissionToOp,
            platformOperationsByPermission = platformEvidence?.operationsByPermission.orEmpty(),
        ).toList()
    }
    val temporaryAllowController = application.temporaryAllowController
    val temporaryAllows by temporaryAllowController.active.collectAsStateWithLifecycle(initialValue = null)
    val appTemporaryAllows = remember(temporaryAllows, app) {
        temporaryAllows.orEmpty().filter {
            app.userId == null && it.target.packageName == app.packageName &&
                it.target.uid == app.uid
        }.associateBy { it.target.stableOperationName }
    }
    val changeLog = application.appOpChangeLog
    val changes by changeLog.records.collectAsStateWithLifecycle(initialValue = null)
    val changeScope = rememberCoroutineScope()
    val appUserId = app.userId ?: application.userAppsRepository.currentUserId
    val packageChanges = remember(changes, app, appUserId) {
        AppOpChangeRecords.forPackage(
            changes.orEmpty(), appUserId, app.packageName, app.firstInstallTimeMillis,
        )
    }
    val guardRules = if (showRelated == true && app.userId == null) {
        application.guardRepository.rules.collectAsStateWithLifecycle(initialValue = null).value
    } else {
        emptyList()
    }
    // Declarations now load in both modes for the declared-op rows, so the
    // related set must follow the filter, or All would show the related rows.
    val relatedOperations = remember(
        app, showRelated, requestedPermissions, platformEvidence, entries, changes, packageChanges, guardRules,
        temporaryAllows,
    ) {
        val declarations = (requestedPermissions as? RequestedPermissions.Available)?.names
        val rules = guardRules
        val allowances = temporaryAllows
        if (showRelated != true || declarations == null || platformEvidence == null || changes == null || rules == null || allowances == null) {
            null
        } else {
            val managed = buildList {
                packageChanges.mapTo(this) { it.stableOperationName }
                rules.filter {
                    AppDetailPermissionFilter.matchesManagedTarget(app, it.packageName, it.uid, it.scope)
                }.mapTo(this) { it.stableOperationName }
                allowances.filter {
                    AppDetailPermissionFilter.matchesManagedTarget(
                        app, it.target.packageName, it.target.uid, it.scope,
                    )
                }.mapTo(this) { it.target.stableOperationName }
            }
            AppDetailPermissionFilter.relatedOperations(
                declarations, entries, managed, AppOpsManager::permissionToOp, platformEvidence,
            )
        }
    }
    // The platform's table is read once per process, by then usually for the first connection.
    val platformDefaults = remember(snapshot != null) {
        if (snapshot == null) emptyMap() else application.structuredAppOpsReads.detailDefaultModes
    }
    // The modes on screen trail a write of this app for a moment, so a setting
    // that looks changed elsewhere here is not flagged from here. The monitor
    // reads it again between writes and flags it in the log if it still is.
    val seenChangedElsewhere = remember(packageChanges, entries, platformDefaults) {
        val shown = entries.mapTo(HashSet()) { AppOpNames.stableName(it.name) }
        packageChanges.filter {
            !it.changedElsewhere && it.stableOperationName in shown &&
                !SystemDefaultMode.stillHolds(
                    it.recordedMode,
                    entries.modeAt(it.stableOperationName, it.scope, platformDefaults),
                    platformDefaults[AppOpNames.shellName(it.stableOperationName)],
                )
        }
    }
    LaunchedEffect(seenChangedElsewhere) {
        if (seenChangedElsewhere.isNotEmpty()) application.appOpChangeDriftMonitor.refresh()
    }
    val allDisplayItems = remember(snapshot != null, entries, declaredOperations, context, alternateContext) {
        if (snapshot == null) emptyList() else AppOpDisplayCatalog.build(
            entries = entries,
            query = "",
            labelResolver = context::getString,
            alternateLabelResolver = alternateContext::getString,
            extraOperations = declaredOperations,
        )
    }
    val awaitingRows = snapshot == null || AppDetailPermissionFilter.rowsAreLoading(
        showRelated, requestedPermissions, relatedOperations != null, searchQuery,
    )
    LaunchedEffect(app, showRelated, snapshot?.entries, relatedOperations) {
        if (snapshot != null && (showRelated == false || showRelated == true && relatedOperations != null)) {
            application.appDetailDisplayCache.save(app, showRelated == true, snapshot.entries, relatedOperations)
        }
    }
    val cachedRows = cachedDetail.takeIf { awaitingRows }
    val showingCachedRows = cachedRows != null
    val visibleEntries = cachedRows?.entries ?: entries
    val visibleRelatedOperations = AppDetailPermissionFilter.visibleRelatedOperations(
        showRelated = showRelated,
        cachedRelatedOperations = cachedRows?.relatedOperations,
        showingCachedRows = showingCachedRows,
        liveRelatedOperations = relatedOperations,
    )
    val completeDisplayItems = remember(cachedRows, declaredOperations, context, alternateContext, allDisplayItems) {
        if (cachedRows != null) AppOpDisplayCatalog.build(
            entries = cachedRows.entries,
            query = "",
            labelResolver = context::getString,
            alternateLabelResolver = alternateContext::getString,
            extraOperations = (declaredOperations + cachedRows.relatedOperations.orEmpty()).distinct(),
        ) else allDisplayItems
    }
    val showPermissionSkeleton = SHOW_PERMISSION_SKELETON &&
        permissionSkeletonVisible(awaitingRows && !showingCachedRows) &&
        !showingCachedRows
    val permissionRowsLoading = (awaitingRows && !showingCachedRows) || showPermissionSkeleton
    val displayItems = remember(
        visibleEntries, searchQuery, declaredOperations, context, alternateContext, completeDisplayItems,
        visibleRelatedOperations, permissionRowsLoading,
    ) {
        when {
            permissionRowsLoading -> emptyList()
            searchQuery.isNotBlank() -> AppOpDisplayCatalog.build(
                entries = visibleEntries,
                query = searchQuery,
                labelResolver = context::getString,
                alternateLabelResolver = alternateContext::getString,
                extraOperations = declaredOperations,
            )
            visibleRelatedOperations != null -> completeDisplayItems.filter {
                AppOpNames.shellName(it.operationName) in visibleRelatedOperations
            }
            else -> completeDisplayItems
        }
    }
    val selectedItems = remember(allDisplayItems, selectedBatchKeys) {
        allDisplayItems.filter { it.batchSelectionKey() in selectedBatchKeys }
    }
    val visibleKeys = displayItems.map { it.batchSelectionKey() }.toSet()
    LaunchedEffect(snapshot != null, allDisplayItems, selectedBatchKeys) {
        if (snapshot != null) {
            val eligibleKeys = allDisplayItems.map { it.batchSelectionKey() }.toSet()
            (selectedBatchKeys - eligibleKeys).forEach { onBatchSelectionChange(it, false) }
        }
    }
    val favorites = rememberFavoriteOperations()
    val statusOf = { item: AppOpDisplayItem ->
        // A change of a controlled operation is on record, and shown, at its controller.
        if (showingCachedRows || item.controllingOperation != null) null else AppOpChangeRecords.status(
            packageRecords = packageChanges,
            operationName = item.operationName,
            platformDefault = platformDefaults[AppOpNames.shellName(item.operationName)],
        ) { scope -> entries.modeAt(item.operationName, scope, platformDefaults) }
    }
    // Searching shows plain matches. Otherwise settings changed outside AppOpsNext
    // come first, as they need an answer, then frequently used operations.
    val attentionRows = remember(displayItems, packageChanges, entries, searchQuery, showingCachedRows) {
        if (searchQuery.isNotBlank()) emptyList()
        else displayItems.filter { statusOf(it) is AppOpChangeStatus.ChangedElsewhere }
    }
    val (favoriteRows, otherRows) = remember(displayItems, attentionRows, favorites.favorites, searchQuery) {
        if (searchQuery.isNotBlank()) {
            emptyList<AppOpDisplayItem>() to displayItems
        } else {
            FavoriteOperations.split(displayItems - attentionRows.toSet(), favorites.favorites, AppOpDisplayItem::operationName)
        }
    }
    val operationRow: @Composable (AppOpDisplayItem) -> Unit = { item ->
        val temporaryAllow = appTemporaryAllows[AppOpNames.stableName(item.writableOperation)].takeUnless { showingCachedRows }
        FavoriteOperationRow(
            operationName = item.operationName,
            state = favorites,
            enabled = !showingCachedRows && applyingRequest == null && !batchSelectionMode,
            shape = RoundedCornerShape(18.dp),
        ) {
            AppOpListItem(
                item = item,
                isApplying =
                    applyingRequest?.matches(item) == true,
                editEnabled =
                    !showingCachedRows && applyingRequest == null && !batchSelectionMode,
                selectedForBatch = if (batchSelectionMode && !showingCachedRows) {
                    item.batchSelectionKey() in selectedBatchKeys
                } else {
                    null
                },
                onBatchSelectionChange = { selected ->
                    onBatchSelectionChange(
                        item.batchSelectionKey(),
                        selected,
                    )
                },
                onModeSelected = { originalMode, requestedMode ->
                    onModeChangeRequested(
                        item.operationName,
                        item.scope,
                        originalMode,
                        requestedMode,
                    )
                },
                changeStatus = statusOf(item),
                platformDefault = platformDefaults[AppOpNames.shellName(item.operationName)],
                temporaryAllow = temporaryAllow,
                onRevokeTemporaryAllow = {
                    if (temporaryAllow != null) temporaryAllowController.revoke(temporaryAllow)
                },
                onRestoreChange = { status ->
                    status.currentMode?.let { current ->
                        onModeChangeRequested(
                            item.operationName,
                            status.record.scope,
                            current,
                            status.record.recordedMode,
                        )
                    }
                },
                onKeepCurrent = {
                    changeScope.launch {
                        changeLog.forget(appUserId, app.packageName, item.operationName)
                    }
                },
            )
        }
    }
    // Keep row state by operation when a row moves between sections.
    val rowsHaveOwnKeys = remember(displayItems) {
        displayItems.distinctBy { "${it.scope}:${it.operationName}" }.size == displayItems.size
    }
    val rowKey = { index: Int, item: AppOpDisplayItem ->
        if (rowsHaveOwnKeys) "${item.scope}:${item.operationName}" else "$index:${item.scope}:${item.operationName}"
    }
    val totalOperationCount = completeDisplayItems.size
    Column(modifier = modifier.imePadding()) {
        Box(modifier = Modifier.weight(1f)) {
            if (!batchSelectionMode && !permissionRowsLoading && !showingCachedRows) FavoriteIntroSheet(favorites)
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = DetailContentPadding,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    AppSummaryCard(
                        app = app,
                        operationCount = totalOperationCount.takeIf { snapshot != null && !showingCachedRows },
                        waitingForBackend = waitingForBackend,
                        showSensorControl = !batchSelectionMode && snapshot != null &&
                            (requestedPermissions as? RequestedPermissions.Available)?.hasExclusiveUid == true,
                    )
                }
                item {
                    CompactSearchField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        label = stringResource(R.string.app_detail_search_label),
                    )
                }
                item(key = "permission-filter") {
                    val statusText = when {
                        permissionRowsLoading -> stringResource(R.string.app_detail_loading_operations)
                        searchQuery.isNotBlank() || displayItems.size != totalOperationCount ->
                            stringResource(R.string.app_detail_filtered_count, displayItems.size, totalOperationCount)
                        else -> stringResource(R.string.app_detail_total_permissions, totalOperationCount)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = statusText,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        AppDetailPermissionMode(
                            showRelated = showRelated,
                            onChange = { related ->
                                changeScope.launch { settings.setShowRelatedAppPermissions(related) }
                            },
                        )
                    }
                }
                if (!permissionRowsLoading && searchQuery.isBlank() &&
                    requestedPermissions == RequestedPermissions.Unavailable
                ) {
                    item {
                        Text(
                            text = stringResource(R.string.app_detail_related_permissions_unavailable),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (showPermissionSkeleton) {
                    items(5, key = { "permission-skeleton:$it" }) {
                        AppOpSkeletonItem()
                    }
                } else if (!permissionRowsLoading && displayItems.isEmpty()) {
                    item {
                        val noRecords = visibleEntries.isEmpty()
                        EmptyStateContent(
                            icon = if (noRecords) R.drawable.ic_ph_shield else EmptyStateIcons.NO_MATCHES,
                            title = stringResource(
                                if (noRecords) {
                                    R.string.app_detail_no_operations
                                } else {
                                    R.string.app_detail_no_matching_operations
                                },
                            ),
                            modifier = Modifier
                                .fillParentMaxWidth()
                                .padding(vertical = 48.dp),
                        )
                    }
                } else {
                    if (attentionRows.isNotEmpty()) {
                        item(key = "header:attention") {
                            MainPageSectionTitle(
                                text = stringResource(R.string.app_detail_section_attention),
                                horizontalPadding = 4.dp,
                            )
                        }
                    }
                    itemsIndexed(
                        items = attentionRows,
                        key = { index, item -> rowKey(index, item) },
                    ) { _, item ->
                        operationRow(item)
                    }
                    if (favoriteRows.isNotEmpty()) {
                        item(key = "header:favorites") {
                            MainPageSectionTitle(
                                text = stringResource(R.string.favorite_section_title),
                                horizontalPadding = 4.dp,
                            )
                        }
                    }
                    itemsIndexed(
                        items = favoriteRows,
                        key = { index, item -> rowKey(index, item) },
                    ) { _, item ->
                        operationRow(item)
                    }
                    if ((favoriteRows.isNotEmpty() || attentionRows.isNotEmpty()) && otherRows.isNotEmpty()) {
                        item(key = "header:rest") {
                            MainPageSectionTitle(
                                text = stringResource(R.string.favorite_section_rest),
                                horizontalPadding = 4.dp,
                            )
                        }
                    }
                    itemsIndexed(
                        items = otherRows,
                        key = { index, item -> rowKey(index, item) },
                    ) { _, item ->
                        operationRow(item)
                    }
                }
            }
        }
        if (batchSelectionMode && !showingCachedRows && !permissionRowsLoading) {
            BatchPermissionControls(
                selectedCount = selectedItems.size,
                visibleSelectedCount = visibleKeys.count { it in selectedBatchKeys },
                visibleItemCount = visibleKeys.size,
                onToggleAll = {
                    val updated = toggleVisibleSelection(selectedBatchKeys, visibleKeys)
                    visibleKeys.forEach { onBatchSelectionChange(it, it in updated) }
                },
                selectedMode = selectedBatchMode,
                onModeChange = onBatchModeChange,
                onApply = {
                    onApplyPermissionBatch(
                        selectedItems.map {
                            PermissionBatchSelection(
                                operationName = it.operationName,
                                scope = it.scope,
                            )
                        },
                    )
                },
            )
        }
    }
}

@Composable
private fun AppDetailPermissionMode(showRelated: Boolean?, onChange: (Boolean) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val relatedSelected = showRelated ?: UserSettingsDefaults.SHOW_RELATED_APP_PERMISSIONS
    val relatedLabel = stringResource(R.string.app_detail_related_permissions)
    val allLabel = stringResource(R.string.app_detail_all_permissions)
    Box {
        FilledTonalButton(
            onClick = { open = true },
            enabled = showRelated != null,
            modifier = Modifier.widthIn(max = 208.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_ph_funnel),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = if (relatedSelected) relatedLabel else allLabel,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    painter = painterResource(R.drawable.ic_ph_caret_right),
                    contentDescription = null,
                    modifier = Modifier.size(14.dp).rotate(90f),
                )
            }
        }
        AppDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            AppDropdownMenuItem(
                text = relatedLabel,
                selected = relatedSelected,
                onClick = {
                    open = false
                    if (!relatedSelected) onChange(true)
                },
            )
            AppDropdownMenuItem(
                text = allLabel,
                selected = !relatedSelected,
                onClick = {
                    open = false
                    if (relatedSelected) onChange(false)
                },
            )
        }
    }
}

@Composable
private fun BatchPermissionControls(
    selectedCount: Int,
    visibleSelectedCount: Int,
    visibleItemCount: Int,
    onToggleAll: () -> Unit,
    selectedMode: AppOpMode,
    onModeChange: (AppOpMode) -> Unit,
    onApply: () -> Unit,
) {
    BatchSelectionControls(
        selectedCount = selectedCount,
        visibleSelectedCount = visibleSelectedCount,
        visibleItemCount = visibleItemCount,
        onToggleAll = onToggleAll,
    ) {
        EditableModeMenu(
            currentMode = selectedMode,
            enabled = true,
            onModeSelected = { _, mode -> onModeChange(mode) },
            contentDescription = stringResource(
                R.string.batch_apply_mode_value,
                modeLabel(selectedMode),
            ),
        )
        Button(onClick = onApply, enabled = selectedCount > 0) {
            Text(text = stringResource(R.string.batch_apply_short))
        }
    }
}

/** The mode stored at [scope], the platform's mode where none is, null where it has no known name. */
private fun List<AppOpEntry>.modeAt(
    operationName: String,
    scope: AppOpScope,
    platformDefaults: Map<String, AppOpMode>,
): AppOpMode? {
    val shellName = AppOpNames.shellName(operationName)
    val entry = firstOrNull { it.scope == scope && AppOpNames.shellName(it.name) == shellName }
        ?: return platformDefaults[shellName] ?: AppOpMode.DEFAULT
    return AppOpMode.fromShellValue(entry.mode)
}

private fun AppOpDisplayItem.batchSelectionKey(): String =
    "${scope.name}:$operationName"

@Composable
private fun AppSummaryCard(
    app: InstalledApp,
    operationCount: Int?,
    waitingForBackend: Boolean,
    showSensorControl: Boolean,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIcon(
                packageName = app.packageName,
                appLabel = app.label,
                size = 44.dp,
                userId = app.userId,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = app.packageName,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(
                        if (app.isSystemApp) {
                            R.string.app_type_system
                        } else {
                            R.string.app_type_user
                        },
                        app.uid,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = operationCount?.let {
                        stringResource(R.string.app_detail_operation_count, it)
                    } ?: stringResource(
                        if (waitingForBackend) R.string.app_detail_waiting_backend_title
                        else R.string.app_detail_loading_operations,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (showSensorControl) SensorBlockControl(app)
    }
}

@Composable
private fun permissionSkeletonVisible(awaitingRows: Boolean): Boolean {
    var minimumVisible by remember { mutableStateOf(true) }
    var displayCycle by remember { mutableIntStateOf(0) }
    LaunchedEffect(awaitingRows) {
        if (awaitingRows && !minimumVisible) {
            minimumVisible = true
            displayCycle++
        }
    }
    LaunchedEffect(displayCycle) {
        delay(200)
        minimumVisible = false
    }
    return awaitingRows || minimumVisible
}

@Composable
private fun AppOpSkeletonItem() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SkeletonBlock(Modifier.size(40.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SkeletonBlock(Modifier.width(128.dp).height(20.dp))
                SkeletonBlock(Modifier.width(96.dp).height(14.dp))
            }
            SkeletonBlock(Modifier.width(56.dp).height(16.dp))
        }
    }
}

@Composable
private fun SkeletonBlock(modifier: Modifier) {
    Box(
        modifier.background(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            shape = RoundedCornerShape(6.dp),
        ),
    )
}

@Composable
private fun FailureContent(
    reason: AppOpsReadFailureReason,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    EmptyStateContent(
        icon = EmptyStateIcons.LOAD_FAILED,
        title = stringResource(R.string.app_detail_load_failed_title),
        detail = stringResource(
            when (reason) {
                AppOpsReadFailureReason.BACKEND_UNAVAILABLE ->
                    R.string.status_appops_backend_unavailable_detail

                AppOpsReadFailureReason.COMMAND_FAILED ->
                    R.string.status_appops_command_failed_detail

                AppOpsReadFailureReason.COMMAND_TIMED_OUT ->
                    R.string.status_appops_command_timed_out_detail
            },
        ),
        actionLabel = stringResource(R.string.action_retry),
        onAction = onRefresh,
        modifier = modifier,
    )
}

private fun AppDetailUiState.appOrNull(): InstalledApp? =
    when (this) {
        AppDetailUiState.Idle -> null
        is AppDetailUiState.WaitingForBackend -> app
        is AppDetailUiState.Loading -> app
        is AppDetailUiState.Ready -> app
        is AppDetailUiState.Failure -> app
    }

private fun AppOpModeChangeRequest.matches(item: AppOpDisplayItem): Boolean =
    scope == item.scope &&
        operationName.equals(item.writableOperation, ignoreCase = true)

private val DetailContentPadding = PaddingValues(
    start = 20.dp,
    top = 12.dp,
    end = 20.dp,
    bottom = 24.dp,
)

private const val SHOW_PERMISSION_SKELETON = false
