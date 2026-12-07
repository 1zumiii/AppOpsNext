package dev.izumi.appopsnext.presentation.templates

import dev.izumi.appopsnext.presentation.app_detail.modeButtonLabel
import dev.izumi.appopsnext.presentation.components.AppDropdownMenuItem
import dev.izumi.appopsnext.presentation.components.AppDropdownMenu
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.clip
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import dev.izumi.appopsnext.presentation.components.EmptyStateContent
import dev.izumi.appopsnext.presentation.components.CompactSwitch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import dev.izumi.appopsnext.presentation.batch.StringSelectionSaver
import dev.izumi.appopsnext.presentation.batch.selectedFirstOrdering
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.izumi.appopsnext.R
import dev.izumi.appopsnext.presentation.components.AppBottomSheet
import dev.izumi.appopsnext.presentation.components.CompactSearchField
import dev.izumi.appopsnext.presentation.components.CompactTextField
import dev.izumi.appopsnext.ui.theme.mainPageHeadingWeight
import dev.izumi.appopsnext.appops.command.AppOpMode
import dev.izumi.appopsnext.presentation.app_detail.AppOpDisplayCatalog
import dev.izumi.appopsnext.presentation.components.rememberMiuiOpCodes
import dev.izumi.appopsnext.appops.model.MiuiOps
import dev.izumi.appopsnext.presentation.app_detail.KnownAppOp
import dev.izumi.appopsnext.presentation.components.MainPageSectionTitle
import dev.izumi.appopsnext.presentation.components.PermissionEntryIcon
import dev.izumi.appopsnext.presentation.components.MainPageEntryIcon
import dev.izumi.appopsnext.presentation.components.MainPageGroupDivider
import dev.izumi.appopsnext.presentation.components.mainPageGroupShape
import dev.izumi.appopsnext.templates.model.PermissionTemplate
import dev.izumi.appopsnext.templates.model.PermissionTemplateRule
import dev.izumi.appopsnext.templates.NewAppPolicyTemplate
import kotlin.math.abs
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemplatesScreen(
    uiState: TemplatesUiState,
    onCreateTemplate: (String) -> Unit,
    onSelectTemplate: (String) -> Unit,
    onCloseEditor: () -> Unit,
    onDeleteTemplate: (String) -> Unit,
    onRuleModeChange: (String, AppOpMode) -> Unit,
    onRuleSelectionChange: (List<String>) -> Unit,
    onRuleOrderChange: (List<String>) -> Unit,
    onAutoApplyNewAppTemplateChange: (Boolean) -> Unit,
    onInstantNewAppRulesChange: (Boolean) -> Unit,
    onRestoreOnReinstallChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    bottomBar: @Composable () -> Unit = {},
) {
    val selectedTemplate = uiState.selectedTemplate
    val pageStates = rememberSaveableStateHolder()
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var deleteCandidate by remember {
        mutableStateOf<PermissionTemplate?>(null)
    }
    var showNewAppPolicyInfo by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {}
    // Either way of handling an install reports its result in a notification.
    val watchesNewApps = uiState.autoApplyNewAppTemplate || uiState.restoreOnReinstall
    LaunchedEffect(watchesNewApps) {
        if (
            watchesNewApps &&
            context.checkSelfPermission(
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(
                Manifest.permission.POST_NOTIFICATIONS,
            )
        }
    }

    BackHandler(enabled = selectedTemplate != null, onBack = onCloseEditor)

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = selectedTemplate?.let {
                            templateDisplayName(it)
                        }
                            ?: stringResource(R.string.templates_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = mainPageHeadingWeight(),
                    )
                },
                navigationIcon = {
                    if (selectedTemplate != null) {
                        IconButton(onClick = onCloseEditor) {
                            Icon(
                                painter = painterResource(
                                    R.drawable.ic_ph_arrow_left,
                                ),
                                contentDescription = stringResource(
                                    R.string.action_back,
                                ),
                            )
                        }
                    }
                },
                actions = {
                    if (selectedTemplate == null) {
                        IconButton(onClick = { showCreateDialog = true }) {
                            Icon(
                                painter = painterResource(
                                    R.drawable.ic_ph_plus,
                                ),
                                contentDescription = stringResource(
                                    R.string.template_create_title,
                                ),
                            )
                        }
                    } else if (
                        NewAppPolicyTemplate.isBuiltIn(selectedTemplate.id)
                    ) {
                        IconButton(
                            onClick = { showNewAppPolicyInfo = true },
                        ) {
                            Icon(
                                painter = painterResource(
                                    R.drawable.ic_ph_info,
                                ),
                                contentDescription = stringResource(
                                    R.string
                                        .template_new_app_policy_information,
                                ),
                            )
                        }
                    } else {
                        // Delete is the only action, and it asks before acting.
                        IconButton(onClick = { deleteCandidate = selectedTemplate }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_ph_trash),
                                contentDescription = stringResource(R.string.action_delete),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
        bottomBar = bottomBar,
    ) { contentPadding ->
        // The list keeps its scroll while a template is open in the editor.
        pageStates.SaveableStateProvider(selectedTemplate?.id.orEmpty()) {
            if (selectedTemplate == null) {
                TemplateList(
                    templates = uiState.templates,
                    autoApplyNewAppTemplate =
                        uiState.autoApplyNewAppTemplate,
                    onAutoApplyNewAppTemplateChange =
                        onAutoApplyNewAppTemplateChange,
                    instantNewAppRules = uiState.instantNewAppRules,
                    instantNewAppRulesSettling = uiState.instantNewAppRulesSettling,
                    onInstantNewAppRulesChange = onInstantNewAppRulesChange,
                    restoreOnReinstall = uiState.restoreOnReinstall,
                    onRestoreOnReinstallChange = onRestoreOnReinstallChange,
                    onSelectTemplate = onSelectTemplate,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding),
                )
            } else {
                TemplateEditor(
                    template = selectedTemplate,
                    onRuleModeChange = onRuleModeChange,
                    onRuleSelectionChange = onRuleSelectionChange,
                    onRuleOrderChange = onRuleOrderChange,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding),
                )
            }
        }
    }

    if (showCreateDialog) {
        CreateTemplateDialog(
            onCreate = { name ->
                showCreateDialog = false
                onCreateTemplate(name)
            },
            onDismiss = { showCreateDialog = false },
        )
    }

    deleteCandidate?.let { template ->
        AppBottomSheet(
            onDismissRequest = { deleteCandidate = null },
            title = {
                Text(text = stringResource(R.string.template_delete_title))
            },
            text = {
                Text(
                    text = stringResource(
                        R.string.template_delete_message,
                        template.name,
                    ),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        deleteCandidate = null
                        onDeleteTemplate(template.id)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(text = stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { deleteCandidate = null }) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showNewAppPolicyInfo) {
        AppBottomSheet(
            onDismissRequest = { showNewAppPolicyInfo = false },
            title = {
                Text(
                    text = stringResource(
                        R.string.template_new_app_policy_title,
                    ),
                )
            },
            text = {
                Text(
                    text = stringResource(
                        R.string.template_new_app_policy_description,
                    ),
                )
            },
            confirmButton = {
                Button(
                    onClick = { showNewAppPolicyInfo = false },
                ) {
                    Text(text = stringResource(R.string.action_got_it))
                }
            },
        )
    }
}

@Composable
private fun TemplateList(
    templates: List<PermissionTemplate>,
    autoApplyNewAppTemplate: Boolean,
    onAutoApplyNewAppTemplateChange: (Boolean) -> Unit,
    instantNewAppRules: Boolean,
    instantNewAppRulesSettling: Boolean,
    onInstantNewAppRulesChange: (Boolean) -> Unit,
    restoreOnReinstall: Boolean,
    onRestoreOnReinstallChange: (Boolean) -> Unit,
    onSelectTemplate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (templates.isEmpty()) {
        EmptyStateContent(
            icon = R.drawable.ic_ph_file_text,
            title = stringResource(R.string.templates_empty),
            detail = stringResource(R.string.templates_empty_detail),
            modifier = modifier,
        )
        return
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        val newAppTemplate = templates.firstOrNull {
            NewAppPolicyTemplate.isBuiltIn(it.id)
        }
        val customTemplates = templates.filterNot {
            NewAppPolicyTemplate.isBuiltIn(it.id)
        }
        newAppTemplate?.let { template ->
            item(key = template.id) {
                NewAppPolicyCard(
                    template = template,
                    enabled = autoApplyNewAppTemplate,
                    onEnabledChange = onAutoApplyNewAppTemplateChange,
                    instant = instantNewAppRules,
                    instantSettling = instantNewAppRulesSettling,
                    onInstantChange = onInstantNewAppRulesChange,
                    restore = restoreOnReinstall,
                    onRestoreChange = onRestoreOnReinstallChange,
                    onEdit = { onSelectTemplate(template.id) },
                    modifier = Modifier.padding(horizontal = 18.dp).padding(bottom = 12.dp),
                )
            }
        }
        item(key = CUSTOM_TEMPLATE_DIVIDER_KEY) {
            MainPageSectionTitle(
                text = stringResource(R.string.templates_custom_section),
            )
        }
        if (customTemplates.isEmpty()) {
            item(key = "templates-custom-empty") {
                Text(
                    text = stringResource(R.string.templates_custom_empty),
                    modifier = Modifier.padding(horizontal = 20.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        itemsIndexed(customTemplates, key = { _, template -> template.id }) { index, template ->
            CustomTemplateCard(
                template = template,
                onEdit = { onSelectTemplate(template.id) },
                index = index,
                count = customTemplates.size,
                modifier = Modifier.padding(horizontal = 18.dp),
            )
        }
    }
}

@Composable
private fun NewAppPolicyCard(
    template: PermissionTemplate,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    instant: Boolean,
    instantSettling: Boolean,
    onInstantChange: (Boolean) -> Unit,
    restore: Boolean,
    onRestoreChange: (Boolean) -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Wraps instead of cutting off: the built-in name runs long in some languages.
                Text(
                    text = templateDisplayName(template),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = mainPageHeadingWeight(),
                )
                IconButton(onClick = onEdit) {
                    Icon(
                        painter = painterResource(R.drawable.ic_ph_pencil_simple),
                        contentDescription = stringResource(R.string.action_edit),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            // The count and the names in one line, rather than a line each saying the same thing.
            TemplateRulePreview(
                template = template,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                prefix = stringResource(R.string.template_rule_count_compact, template.rules.size),
                modifier = Modifier,
            )
            // What the template holds above the line, how it is applied below.
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
            )
            // Three switches in a row would outweigh the template itself, so they
            // fold away and the header says which of them are on.
            var optionsExpanded by rememberSaveable { mutableStateOf(false) }
            val watches = enabled || restore
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { optionsExpanded = !optionsExpanded },
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.template_new_app_options),
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = newAppOptionsSummary(enabled, instant && watches, restore),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Icon(
                    painter = painterResource(R.drawable.ic_ph_caret_right),
                    // The row is the control and its text says what it opens.
                    contentDescription = null,
                    modifier = Modifier.rotate(if (optionsExpanded) 90f else 0f),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AnimatedVisibility(visible = optionsExpanded) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NewAppOptionRow(
                        title = stringResource(R.string.template_new_app_auto_apply),
                        checked = enabled,
                        onCheckedChange = onEnabledChange,
                    )
                    NewAppOptionRow(
                        title = stringResource(R.string.template_new_app_restore),
                        summary = stringResource(R.string.template_new_app_restore_summary),
                        checked = restore,
                        onCheckedChange = onRestoreChange,
                    )
                    // Needs something to do after an install, so it dims while
                    // both switches above are off.
                    NewAppOptionRow(
                        title = stringResource(R.string.template_new_app_instant),
                        summary = stringResource(R.string.template_new_app_instant_summary),
                        checked = instant,
                        onCheckedChange = onInstantChange,
                        enabled = watches,
                        // Held while the watcher it starts or stops has not
                        // finished, which a quick second tap would trip over.
                        switchEnabled = !instantSettling,
                    )
                }
            }
        }
    }
}

@Composable
private fun newAppOptionsSummary(auto: Boolean, instant: Boolean, restore: Boolean): String {
    val on = buildList {
        if (auto) add(stringResource(R.string.template_new_app_option_auto))
        if (restore) add(stringResource(R.string.template_new_app_option_restore))
        if (instant) add(stringResource(R.string.template_new_app_option_instant))
    }
    return if (on.isEmpty()) {
        stringResource(R.string.template_new_app_options_off)
    } else {
        on.joinToString(stringResource(R.string.list_separator))
    }
}

@Composable
private fun NewAppOptionRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    summary: String? = null,
    enabled: Boolean = true,
    /** Only the switch waits, so the row does not flicker for a moment's wait. */
    switchEnabled: Boolean = true,
) {
    val alpha = if (enabled) 1f else DISABLED_CONTENT_ALPHA
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
                style = MaterialTheme.typography.bodyMedium,
            )
            summary?.let {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        CompactSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled && switchEnabled,
        )
    }
}

@Composable
private fun CustomTemplateCard(
    template: PermissionTemplate,
    onEdit: () -> Unit,
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth().clickable(onClick = onEdit),
        shape = mainPageGroupShape(index, count),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MainPageEntryIcon(
                iconRes = R.drawable.ic_ph_note_pencil,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = templateDisplayName(template),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TemplateRulePreview(
                    template = template,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Text(
                    text = stringResource(R.string.template_rule_count_compact, template.rules.size),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (index < count - 1) MainPageGroupDivider()
    }
}

@Composable
private fun TemplateRulePreview(
    template: PermissionTemplate,
    color: Color,
    modifier: Modifier = Modifier,
    /** Leads the names, such as the rule count. Shown alone when no name fits beside it. */
    prefix: String? = null,
) {
    if (template.rules.isEmpty()) return
    val namesByOperation = remember {
        AppOpDisplayCatalog.knownOperations(MiuiOps.CATALOGUED_CODES).associateBy(KnownAppOp::stableName)
    }
    val names = template.rules.take(3).map { rule ->
        namesByOperation[rule.stableOperationName]?.let {
            stringResource(it.labelRes)
        } ?: rule.stableOperationName
    }
    val style = MaterialTheme.typography.bodySmall
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier = modifier.fillMaxWidth().padding(top = 4.dp)) {
        val availableWidth = with(density) { maxWidth.roundToPx() }
        val preview = (names.size downTo 1).firstNotNullOfOrNull { visibleCount ->
            val visibleNames = names.take(visibleCount).joinToString(" · ")
            val hiddenCount = template.rules.size - visibleCount
            val listed = if (hiddenCount > 0) {
                stringResource(R.string.template_preview_more, visibleNames, hiddenCount)
            } else {
                visibleNames
            }
            val candidate = prefix?.let { stringResource(R.string.template_rule_summary, it, listed) } ?: listed
            candidate.takeIf {
                textMeasurer.measure(
                    text = it,
                    style = style,
                    maxLines = 1,
                    softWrap = false,
                ).size.width <= availableWidth
            }
        } ?: prefix ?: if (template.rules.size == 1) {
            names.first()
        } else {
            stringResource(R.string.template_preview_count_only, template.rules.size)
        }
        Text(
            text = preview,
            color = color,
            style = style,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun templateDisplayName(template: PermissionTemplate): String =
    if (NewAppPolicyTemplate.isBuiltIn(template.id)) {
        stringResource(R.string.template_new_app_policy_title)
    } else {
        template.name
    }

@Composable
private fun TemplateEditor(
    template: PermissionTemplate,
    onRuleModeChange: (String, AppOpMode) -> Unit,
    onRuleSelectionChange: (List<String>) -> Unit,
    onRuleOrderChange: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showPermissionManager by rememberSaveable(template.id) {
        mutableStateOf(false)
    }
    var displayedRules by remember(template.id) {
        mutableStateOf(template.rules)
    }
    var draggedOperationName by remember(template.id) {
        mutableStateOf<String?>(null)
    }
    var draggedOffset by remember(template.id) {
        mutableStateOf(0f)
    }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    // Rules name MIUI private operations only where the device offers them,
    // so their labels can come from the whole catalogue.
    val knownByStableName = remember {
        AppOpDisplayCatalog.knownOperations(MiuiOps.CATALOGUED_CODES).associateBy(KnownAppOp::stableName)
    }
    LaunchedEffect(template.rules, draggedOperationName) {
        if (draggedOperationName == null) {
            displayedRules = template.rules
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.pointerInput(template.id) {
            detectDragGesturesAfterLongPress(
                onDragStart = { pointerOffset ->
                    val item = listState.layoutInfo.visibleItemsInfo
                        .firstOrNull { itemInfo ->
                            pointerOffset.y.toInt() in
                                itemInfo.offset until
                                (itemInfo.offset + itemInfo.size) &&
                                itemInfo.key
                                    .toString()
                                    .startsWith(RULE_ITEM_KEY_PREFIX)
                        }
                    draggedOperationName = item
                        ?.key
                        ?.toString()
                        ?.removePrefix(RULE_ITEM_KEY_PREFIX)
                    draggedOffset = 0f
                },
                onDrag = { change, dragAmount ->
                    change.consume()
                    val operationName =
                        draggedOperationName ?: return@detectDragGesturesAfterLongPress
                    draggedOffset += dragAmount.y
                    val currentItem = listState.layoutInfo.visibleItemsInfo
                        .firstOrNull {
                            it.key == ruleItemKey(operationName)
                        } ?: return@detectDragGesturesAfterLongPress
                    val draggedCenter = currentItem.offset +
                        currentItem.size / 2f +
                        draggedOffset
                    val targetItem = listState.layoutInfo.visibleItemsInfo
                        .filter {
                            it.key
                                .toString()
                                .startsWith(RULE_ITEM_KEY_PREFIX)
                        }
                        .minByOrNull {
                            abs(
                                draggedCenter -
                                    (it.offset + it.size / 2f),
                            )
                        }
                    if (
                        targetItem != null &&
                        targetItem.key != currentItem.key
                    ) {
                        val targetOperation = targetItem.key
                            .toString()
                            .removePrefix(RULE_ITEM_KEY_PREFIX)
                        val fromIndex = displayedRules.indexOfFirst {
                            it.stableOperationName == operationName
                        }
                        val toIndex = displayedRules.indexOfFirst {
                            it.stableOperationName == targetOperation
                        }
                        if (fromIndex >= 0 && toIndex >= 0) {
                            displayedRules =
                                displayedRules.toMutableList().apply {
                                    add(toIndex, removeAt(fromIndex))
                                }
                            draggedOffset +=
                                currentItem.offset - targetItem.offset
                        }
                    }
                    val scrollAmount = when {
                        draggedCenter <
                            listState.layoutInfo.viewportStartOffset + 96 ->
                            -24f

                        draggedCenter >
                            listState.layoutInfo.viewportEndOffset - 96 ->
                            24f

                        else -> 0f
                    }
                    if (scrollAmount != 0f) {
                        coroutineScope.launch {
                            listState.scrollBy(scrollAmount)
                        }
                    }
                },
                onDragEnd = {
                    onRuleOrderChange(
                        displayedRules.map(
                            PermissionTemplateRule::stableOperationName,
                        ),
                    )
                    draggedOperationName = null
                    draggedOffset = 0f
                },
                onDragCancel = {
                    displayedRules = template.rules
                    draggedOperationName = null
                    draggedOffset = 0f
                },
            )
        },
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            FilledTonalButton(
                onClick = { showPermissionManager = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = stringResource(R.string.template_manage_permissions))
            }
        }
        item {
            MainPageSectionTitle(
                text = stringResource(R.string.template_rule_count, displayedRules.size),
                horizontalPadding = 0.dp,
            )
            Text(
                text = stringResource(R.string.template_reorder_hint),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        itemsIndexed(
            items = displayedRules,
            key = { _, rule -> ruleItemKey(rule.stableOperationName) },
        ) { _, rule ->
            val isDragging =
                rule.stableOperationName == draggedOperationName
            TemplateRuleItem(
                rule = rule,
                knownOperation = knownByStableName[rule.stableOperationName],
                onModeChange = onRuleModeChange,
                isDragging = isDragging,
                modifier = Modifier
                    .zIndex(if (isDragging) 1f else 0f)
                    .graphicsLayer {
                        translationY = if (isDragging) {
                            draggedOffset
                        } else {
                            0f
                        }
                    },
            )
        }
    }

    if (showPermissionManager) {
        val miuiCodes = rememberMiuiOpCodes()
        val knownOperations = remember(miuiCodes) { AppOpDisplayCatalog.knownOperations(miuiCodes) }
        PermissionManagerDialog(
            operations = knownOperations,
            currentRules = displayedRules,
            onConfirm = { operationNames ->
                onRuleSelectionChange(operationNames)
                showPermissionManager = false
            },
            onDismiss = { showPermissionManager = false },
        )
    }
}

@Composable
private fun TemplateRuleItem(
    rule: PermissionTemplateRule,
    knownOperation: KnownAppOp?,
    onModeChange: (String, AppOpMode) -> Unit,
    isDragging: Boolean,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isDragging) {
                MaterialTheme.colorScheme.surfaceContainerHigh
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = if (isDragging) 8.dp else 0.dp,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PermissionEntryIcon(rule.stableOperationName)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = knownOperation?.let {
                            stringResource(it.labelRes)
                        } ?: rule.stableOperationName,
                        fontWeight = FontWeight.Medium,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (knownOperation != null) {
                        Text(
                            text = rule.stableOperationName,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Icon(
                    painter = painterResource(R.drawable.ic_ph_dots_six_vertical),
                    contentDescription = stringResource(
                        R.string.template_reorder_action,
                    ),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(4.dp))
            TemplateSettingRow(
                title = stringResource(R.string.template_mode_title),
            ) {
                ModeMenu(
                    mode = rule.mode,
                    modes = AppOpMode.choicesFor(rule.stableOperationName, rule.mode),
                    onModeChange = {
                        onModeChange(rule.stableOperationName, it)
                    },
                )
            }
        }
    }
}

private const val RULE_ITEM_KEY_PREFIX = "template-rule:"
private const val CUSTOM_TEMPLATE_DIVIDER_KEY = "custom-template-divider"

private fun ruleItemKey(operationName: String): String =
    "$RULE_ITEM_KEY_PREFIX$operationName"

@Composable
private fun TemplateSettingRow(
    title: String,
    menu: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            fontWeight = FontWeight.Medium,
            style = MaterialTheme.typography.bodyMedium,
        )
        menu()
    }
}

@Composable
private fun ModeMenu(
    mode: AppOpMode,
    modes: List<AppOpMode>,
    onModeChange: (AppOpMode) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(
            onClick = { expanded = true },
        ) {
            Text(
                text = stringResource(
                    R.string.template_dropdown_button,
                    modeButtonLabel(mode),
                ),
                fontWeight = FontWeight.SemiBold,
            )
        }
        AppDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            modes.forEach { candidate ->
                AppDropdownMenuItem(
                    text = modeLabel(candidate),
                    selected = candidate == mode,
                    onClick = {
                        expanded = false
                        if (candidate != mode) onModeChange(candidate)
                    },
                )
            }
        }
    }
}

@Composable
private fun CreateTemplateDialog(
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    AppBottomSheet(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.template_create_title))
        },
        text = {
            CompactTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.fillMaxWidth(),
                label = stringResource(R.string.template_name),
            )
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name) },
                enabled = name.isNotBlank(),
            ) {
                Text(text = stringResource(R.string.action_create))
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun PermissionManagerDialog(
    operations: List<KnownAppOp>,
    currentRules: List<PermissionTemplateRule>,
    onConfirm: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    val options = remember(operations, currentRules) {
        val knownNames = operations.mapTo(mutableSetOf()) {
            it.stableName
        }
        buildList {
            operations.forEach { operation ->
                add(
                    TemplatePermissionOption(
                        stableName = operation.stableName,
                        knownOperation = operation,
                    ),
                )
            }
            currentRules.forEach { rule ->
                if (rule.stableOperationName !in knownNames) {
                    add(
                        TemplatePermissionOption(
                            stableName = rule.stableOperationName,
                            knownOperation = null,
                        ),
                    )
                    knownNames += rule.stableOperationName
                }
            }
        }
    }
    var selectedNames by rememberSaveable(currentRules, stateSaver = StringSelectionSaver) {
        mutableStateOf(
            currentRules
                .map(PermissionTemplateRule::stableOperationName)
                .toSet(),
        )
    }
    val initialSelection by rememberSaveable(stateSaver = StringSelectionSaver) {
        mutableStateOf(currentRules.map(PermissionTemplateRule::stableOperationName).toSet())
    }
    val orderedOptions = remember(options, initialSelection) {
        selectedFirstOrdering(options, initialSelection, TemplatePermissionOption::stableName)
    }
    val filteredOperations = orderedOptions.filter { option ->
        query.isBlank() ||
            option.stableName.contains(query, ignoreCase = true) ||
            option.knownOperation?.let { operation ->
                operation.shellName.contains(query, ignoreCase = true) ||
                    context.getString(operation.labelRes).contains(
                        query,
                        ignoreCase = true,
                    )
            } == true
    }
    val toggleSelection = { operationName: String, selected: Boolean ->
        selectedNames = if (selected) {
            selectedNames + operationName
        } else {
            selectedNames - operationName
        }
    }
    AppBottomSheet(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.template_manage_permissions))
        },
        text = {
            Column {
                Text(text = stringResource(R.string.history_management_selected_count, selectedNames.size))
                CompactSearchField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    label = stringResource(R.string.template_permission_search),
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .padding(top = 8.dp),
                ) {
                    if (filteredOperations.isEmpty()) {
                        item {
                            Text(
                                text = stringResource(R.string.history_no_matching_permissions),
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                    items(
                        filteredOperations,
                        key = TemplatePermissionOption::stableName,
                    ) { option ->
                        val selected = option.stableName in selectedNames
                        ListItem(
                            modifier = Modifier.clickable {
                                toggleSelection(option.stableName, !selected)
                            },
                            leadingContent = {
                                Checkbox(
                                    checked = selected,
                                    onCheckedChange = { checked ->
                                        toggleSelection(
                                            option.stableName,
                                            checked,
                                        )
                                    },
                                )
                            },
                            headlineContent = {
                                Text(
                                    text = option.knownOperation?.let {
                                        stringResource(it.labelRes)
                                    } ?: option.stableName,
                                )
                            },
                            supportingContent = option.knownOperation?.let {
                                {
                                    Text(text = option.stableName)
                                }
                            },
                            colors = ListItemDefaults.colors(
                                containerColor = Color.Transparent,
                            ),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val currentOrder = currentRules
                        .map(PermissionTemplateRule::stableOperationName)
                        .filter(selectedNames::contains)
                    val currentNames = currentOrder.toSet()
                    val additions = options
                        .map(TemplatePermissionOption::stableName)
                        .filter { operationName ->
                            operationName in selectedNames &&
                                operationName !in currentNames
                        }
                    onConfirm(currentOrder + additions)
                },
            ) {
                Text(text = stringResource(R.string.action_apply))
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}

private data class TemplatePermissionOption(
    val stableName: String,
    val knownOperation: KnownAppOp?,
)

@Composable
private fun modeLabel(mode: AppOpMode): String =
    stringResource(
        when (mode) {
            AppOpMode.ALLOW -> R.string.app_op_mode_allow
            AppOpMode.IGNORE -> R.string.app_op_mode_ignore
            AppOpMode.DENY -> R.string.app_op_mode_deny
            AppOpMode.DEFAULT -> R.string.app_op_mode_default
            AppOpMode.FOREGROUND -> R.string.app_op_mode_foreground
            AppOpMode.ASK -> R.string.app_op_mode_ask
        },
    )

/** Material's opacity for disabled content. */
private const val DISABLED_CONTENT_ALPHA = 0.38f
