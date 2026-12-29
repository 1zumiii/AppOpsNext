package dev.izumi.appopsnext.presentation.permissions

import dev.izumi.appopsnext.presentation.components.EmptyStateIcons
import dev.izumi.appopsnext.presentation.components.EmptyStateContent
import dev.izumi.appopsnext.presentation.components.topFadingEdge
import dev.izumi.appopsnext.AppOpsNextApplication
import dev.izumi.appopsnext.appops.AppOpRuntimePermissionCatalog
import dev.izumi.appopsnext.appops.changes.AppOpChangeRecord
import dev.izumi.appopsnext.appops.changes.AppOpChangeRecords
import dev.izumi.appopsnext.appops.changes.AppOpChangeStatus
import dev.izumi.appopsnext.appops.parser.OpStates
import dev.izumi.appopsnext.apps.AppSortOrder
import dev.izumi.appopsnext.presentation.components.AppSortMenu
import dev.izumi.appopsnext.presentation.components.ScrollToTopOnSortChange
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.LocalContentColor
import dev.izumi.appopsnext.presentation.components.rememberFavoriteOperations
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.izumi.appopsnext.R
import dev.izumi.appopsnext.appops.command.AppOpMode
import dev.izumi.appopsnext.apps.model.InstalledApp
import dev.izumi.appopsnext.batch.model.BatchOperationTarget
import dev.izumi.appopsnext.presentation.app_detail.AppOpModeChangeUiState
import dev.izumi.appopsnext.presentation.app_detail.EditableModeMenu
import dev.izumi.appopsnext.presentation.app_detail.controlledOperationNote
import dev.izumi.appopsnext.presentation.app_detail.modeLabel
import dev.izumi.appopsnext.presentation.app_list.AppListUiState
import dev.izumi.appopsnext.presentation.batch.BatchOperationUiState
import dev.izumi.appopsnext.presentation.batch.BatchSelectionControls
import dev.izumi.appopsnext.presentation.batch.toggleVisibleSelection
import dev.izumi.appopsnext.presentation.batch.StringSelectionSaver
import dev.izumi.appopsnext.presentation.components.CompactSearchField
import dev.izumi.appopsnext.presentation.components.NoChangesContent

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionDetailScreen(
    uiState: PermissionBrowserState,
    appListState: AppListUiState,
    modeChangeState: AppOpModeChangeUiState,
    batchState: BatchOperationUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onRefreshApps: () -> Unit,
    onShowInfo: () -> Unit,
    onModeChangeRequested: (InstalledApp, AppOpMode) -> Unit,
    onBatchRequested: (String, List<BatchOperationTarget>) -> Unit,
    onSortOrderChange: (AppSortOrder) -> Unit,
    /** Opens an app's details over this page; going back returns here. */
    onAppSelected: (InstalledApp) -> Unit,
) {
    val operation = uiState.operation ?: return
    // Modes, records and changes belong to the operation that controls this one, if any.
    val writtenOperation = AppOpRuntimePermissionCatalog.writableOperation(operation)
    val title = permissionLabel(operation)
    val favorites = rememberFavoriteOperations()
    var search by rememberSaveable(operation) { mutableStateOf("") }
    var filter by rememberSaveable(operation) { mutableStateOf<AppOpMode?>(null) }
    var selecting by rememberSaveable(operation) { mutableStateOf(false) }
    var selected by rememberSaveable(operation, stateSaver = StringSelectionSaver) {
        mutableStateOf(emptySet<String>())
    }
    var batchMode by rememberSaveable(operation) { mutableStateOf(AppOpMode.IGNORE) }
    val busy = modeChangeState is AppOpModeChangeUiState.Applying ||
        batchState is BatchOperationUiState.Running
    // LifecycleEventEffect reads the latest busy and loading state on each
    // resume. LifecycleResumeEffect would keep the values from first composition.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (!busy && !uiState.loading) onRefresh()
    }
    val exitSelection = {
        if (!busy) {
            selecting = false
            selected = emptySet()
        }
    }
    BackHandler(enabled = selecting) {
        exitSelection()
    }
    val handleBack = {
        if (selecting) exitSelection() else onBack()
    }
    val canEdit = !busy && !uiState.loading && !uiState.failed &&
        !appListState.isLoading && !appListState.loadFailed && uiState.states != null
    val structuredReads = (LocalContext.current.applicationContext as AppOpsNextApplication).structuredAppOpsReads
    val platformDefault = remember(operation, uiState.states != null) {
        if (uiState.states == null) null else structuredReads.defaultMode(writtenOperation)
    }
    val changes = appListState.changes
    val changesByPackage = remember(changes) { AppOpChangeRecords.byPackage(changes) }
    val userIdOf = { app: InstalledApp -> app.userId ?: appListState.currentUserId }
    val packageChangesOf = { app: InstalledApp ->
        changesByPackage[userIdOf(app) to app.packageName].orEmpty()
    }
    val modifiedTimeOf = { app: InstalledApp ->
        AppOpChangeRecords.latestTime(
            records = packageChangesOf(app),
            userId = userIdOf(app),
            packageName = app.packageName,
            firstInstallTimeMillis = app.firstInstallTimeMillis,
            operationName = writtenOperation,
        )
    }
    // The shared list keeps the apps changed in any permission. Here only this one counts.
    val changedOnly = appListState.sortOrder == AppSortOrder.CHANGED_ONLY
    val apps = remember(appListState.allApps, changedOnly, changesByPackage, operation) {
        if (changedOnly) {
            AppSortOrder.CHANGED_ONLY.sort(appListState.allApps, modifiedTimeOf)
        } else {
            appListState.allApps
        }
    }
    val visibleApps = remember(apps, search, filter, uiState.states) {
        val query = search.trim()
        apps.filter { app ->
            (app.label.contains(query, ignoreCase = true) ||
                app.packageName.contains(query, ignoreCase = true)) &&
                (filter == null || uiState.states?.effective(app.uid, app.packageName)?.mode == filter)
        }
    }
    // Names alone tell most apps apart. Where two share one, their packages are shown.
    val duplicateLabels = remember(apps) {
        apps.groupingBy(InstalledApp::label).eachCount().filterValues { it > 1 }.keys
    }
    val eligibleKeys = apps.map { it.packageName }.toSet()
    val visibleKeys = visibleApps.filter {
        uiState.states?.effective(it.uid, it.packageName)?.mode != null
    }.map { it.packageName }.toSet()
    LaunchedEffect(eligibleKeys, appListState.isLoading) {
        if (!appListState.isLoading) selected = selected intersect eligibleKeys
    }
    LaunchedEffect(batchState) {
        if (batchState is BatchOperationUiState.Finished) {
            selected = emptySet()
            selecting = false
        }
    }
    val targets = uiState.states?.let { states ->
        permissionBatchTargets(
            apps = apps,
            states = states,
            selectedPackages = selected,
            operation = operation,
            requestedMode = batchMode,
        )
    }.orEmpty()

    val listState = rememberLazyListState()
    ScrollToTopOnSortChange(appListState.sortOrder, listState)
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(lineHeight = 20.sp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = handleBack, enabled = !busy) {
                        Icon(
                            painter = painterResource(R.drawable.ic_ph_arrow_left),
                            contentDescription = stringResource(R.string.permission_back),
                        )
                    }
                },
                actions = {
                    val favorite = favorites.isFavorite(operation)
                    IconButton(onClick = { favorites.set(operation, !favorite) }) {
                        Icon(
                            painter = painterResource(
                                if (favorite) R.drawable.ic_ph_star_fill else R.drawable.ic_ph_star,
                            ),
                            contentDescription = stringResource(
                                if (favorite) R.string.favorite_remove else R.string.favorite_add,
                            ),
                            tint = if (favorite) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                        )
                    }
                    AppSortMenu(selected = appListState.sortOrder, onSelected = onSortOrderChange)
                    IconButton(
                        onClick = {
                            selecting = !selecting
                            selected = emptySet()
                        },
                        enabled = !busy,
                    ) {
                        Icon(
                            painter = painterResource(
                                if (selecting) R.drawable.ic_ph_x else R.drawable.ic_ph_list_checks,
                            ),
                            contentDescription = stringResource(
                                if (selecting) R.string.batch_cancel_selection else R.string.batch_action,
                            ),
                        )
                    }
                    IconButton(onClick = onShowInfo) {
                        Icon(
                            painter = painterResource(R.drawable.ic_ph_info),
                            contentDescription = stringResource(R.string.permission_info_title),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
    ) { contentPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(contentPadding).imePadding()) {
            CompactSearchField(
                value = search,
                onValueChange = { search = it },
                label = stringResource(R.string.app_list_search_label),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            )
            if (writtenOperation != operation) {
                Text(
                    text = controlledOperationNote(operation),
                    modifier = Modifier.padding(horizontal = 20.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ModeFilters(
                modes = AppOpMode.choicesFor(writtenOperation),
                selectedMode = filter,
                onModeSelected = { filter = it },
            )
            PullToRefreshBox(
                isRefreshing = uiState.loading || appListState.isLoading,
                onRefresh = {
                    if (!busy) {
                        onRefresh()
                        onRefreshApps()
                    }
                },
                modifier = Modifier.weight(1f),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().topFadingEdge(listState),
                    state = listState,
                    contentPadding = PaddingValues(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    when {
                        uiState.failed || appListState.loadFailed -> item {
                            EmptyStateContent(
                                icon = EmptyStateIcons.LOAD_FAILED,
                                title = stringResource(R.string.permission_load_failed_title),
                                detail = stringResource(R.string.permission_load_failed),
                                actionLabel = stringResource(R.string.action_retry),
                                onAction = {
                                    onRefresh()
                                    if (appListState.loadFailed) onRefreshApps()
                                },
                                modifier = Modifier.fillParentMaxSize(),
                            )
                        }
                        uiState.states == null || appListState.isLoading -> item {
                            Box(
                                modifier = Modifier.fillParentMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                        changedOnly && apps.isEmpty() -> item {
                            NoChangesContent(
                                detail = stringResource(R.string.permission_empty_changed),
                                onShowAll = { onSortOrderChange(AppSortOrder.NAME) },
                                modifier = Modifier.fillParentMaxSize(),
                            )
                        }
                        visibleApps.isEmpty() -> item {
                            val filtering = search.isNotBlank() || filter != null
                            EmptyStateContent(
                                icon = if (filtering) EmptyStateIcons.NO_MATCHES else R.drawable.ic_ph_squares_four,
                                title = stringResource(
                                    if (filtering) R.string.app_list_empty_search else R.string.app_list_empty,
                                ),
                                modifier = Modifier.fillParentMaxSize(),
                            )
                        }
                        else -> items(items = visibleApps, key = InstalledApp::packageName) { app ->
                            val effective = uiState.states.effective(app.uid, app.packageName)
                            PermissionAppListItem(
                                app = app,
                                operation = writtenOperation,
                                state = effective,
                                status = PermissionRowStatus.pick(
                                    app = app,
                                    order = appListState.sortOrder,
                                    changedMillis = modifiedTimeOf(app),
                                    changeStatus = uiState.states.changeStatus(
                                        records = packageChangesOf(app),
                                        app = app,
                                        userId = userIdOf(app),
                                        operation = writtenOperation,
                                        platformDefault = platformDefault,
                                    ),
                                    mode = effective.mode,
                                    runtimeGranted = uiState.runtimeGrants[app.packageName],
                                ),
                                showPackageName = app.label in duplicateLabels,
                                editEnabled = canEdit,
                                isApplying = (modeChangeState as? AppOpModeChangeUiState.Applying)
                                    ?.request?.packageName == app.packageName,
                                selectedForBatch = if (selecting) app.packageName in selected else null,
                                onSelectionChange = { checked ->
                                    selected = if (checked) selected + app.packageName
                                    else selected - app.packageName
                                },
                                onModeSelected = { mode -> onModeChangeRequested(app, mode) },
                                onOpen = { onAppSelected(app) },
                            )
                        }
                    }
                }
            }
            if (selecting) {
                BatchSelectionControls(
                    selectedCount = targets.size,
                    visibleSelectedCount = visibleKeys.count { it in selected },
                    visibleItemCount = visibleKeys.size,
                    onToggleAll = { selected = toggleVisibleSelection(selected, visibleKeys) },
                    enabled = canEdit,
                ) {
                    EditableModeMenu(
                        currentMode = batchMode,
                        enabled = canEdit,
                        onModeSelected = { _, mode -> batchMode = mode },
                        contentDescription = stringResource(
                            R.string.batch_apply_mode_value,
                            modeLabel(batchMode),
                        ),
                    )
                    Button(
                        onClick = { onBatchRequested(title, targets) },
                        enabled = targets.isNotEmpty() && canEdit,
                    ) {
                        Text(text = stringResource(R.string.batch_apply_short))
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeFilters(
    modes: List<AppOpMode>,
    selectedMode: AppOpMode?,
    onModeSelected: (AppOpMode?) -> Unit,
) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = selectedMode == null,
            onClick = { onModeSelected(null) },
            label = { Text(text = stringResource(R.string.permission_all_modes)) },
        )
        modes.forEach { mode ->
            FilterChip(
                selected = selectedMode == mode,
                onClick = { onModeSelected(mode) },
                label = { Text(text = modeLabel(mode)) },
            )
        }
    }
}

/** How [app]'s mode of [operation] compares with the change AppOpsNext last made. */
private fun OpStates.changeStatus(
    records: List<AppOpChangeRecord>,
    app: InstalledApp,
    userId: Int,
    operation: String,
    platformDefault: AppOpMode?,
): AppOpChangeStatus? = AppOpChangeRecords.status(
    packageRecords = AppOpChangeRecords.forPackage(
        records, userId, app.packageName, app.firstInstallTimeMillis,
    ),
    operationName = operation,
    platformDefault = platformDefault,
) { scope -> modeAt(app.uid, app.packageName, scope, platformDefault) }
