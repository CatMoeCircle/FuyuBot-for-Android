package com.CatMoeCircle.fuyutd.ui.screen.plugin

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.CatMoeCircle.fuyutd.R
import com.CatMoeCircle.fuyutd.data.kernel.KernelPluginInfo
import com.CatMoeCircle.fuyutd.data.kernel.KernelPluginState
import com.CatMoeCircle.fuyutd.data.kernel.KernelSkippedPlugin
import com.CatMoeCircle.fuyutd.data.plugin.InstalledPlugin
import com.CatMoeCircle.fuyutd.ui.component.material.ExpressiveScaffold
import com.CatMoeCircle.fuyutd.ui.component.material.ExpressiveSwitch
import com.CatMoeCircle.fuyutd.ui.component.material.TonalCard
import com.CatMoeCircle.fuyutd.ui.component.material.expressiveTopAppBarColors

@Composable
fun PluginPageMaterial(
    uiState: PluginUiState,
    actions: PluginScreenActions,
    bottomInnerPadding: Dp,
) {
    val scrollBehavior =
        TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    ExpressiveScaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.plugin_title)) },
                navigationIcon = {
                    IconButton(onClick = actions.onOpenRepo) {
                        Icon(
                            imageVector = Icons.Outlined.CloudDownload,
                            contentDescription = stringResource(R.string.plugin_tab_repo),
                        )
                    }
                },
                actions = {
                    if (uiState.rebootNeeded) {
                        IconButton(onClick = actions.onReboot) {
                            Icon(
                                imageVector = Icons.Rounded.RestartAlt,
                                contentDescription = stringResource(R.string.plugin_reboot),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                },
                colors = expressiveTopAppBarColors(),
                windowInsets = WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                ),
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { if (!uiState.importing) actions.onImportZip() },
                modifier = Modifier
                    .alpha(if (uiState.importing) 0.5f else 1f)
                    .padding(bottom = bottomInnerPadding),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.plugin_import_zip),
                )
            }
        },
        contentWindowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal
        ),
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .padding(paddingValues)
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .padding(horizontal = 16.dp),
        ) {
            PullToRefreshBox(
                isRefreshing = uiState.loading,
                onRefresh = actions.onRefresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                InstalledListMaterial(
                    uiState = uiState,
                    actions = actions,
                    bottomInnerPadding = bottomInnerPadding,
                    nestedScrollConnection = scrollBehavior.nestedScrollConnection,
                )
            }
        }
    }
}

@Composable
private fun InstalledListMaterial(
    uiState: PluginUiState,
    actions: PluginScreenActions,
    bottomInnerPadding: Dp,
    nestedScrollConnection: NestedScrollConnection,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        if (uiState.installed.isEmpty() &&
            uiState.kernelSkipped.isEmpty() &&
            uiState.kernelOrphans.isEmpty()
        ) {
            PluginCenterHintMaterial(stringResource(R.string.plugin_empty))
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(nestedScrollConnection),
                contentPadding = PaddingValues(top = 8.dp, bottom = bottomInnerPadding + 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(uiState.installed, key = { it.installed.id }) { item ->
                    InstalledCardMaterial(
                        item = item,
                        onToggleEnabled = actions.onToggleEnabled,
                        onUninstall = actions.onUninstall,
                        onRequestConfirmUninstall = actions.onRequestConfirmUninstall,
                        onRestoreUninstall = actions.onRestoreUninstall,
                        onUndoUninstall = actions.onUndoUninstall,
                        onUpdate = actions.onUpdate,
                    )
                }
                // 内核报告只在真的有内容时才出区块：内核没跑 / 没拿到报告时列表保持原样。
                if (uiState.kernelSkipped.isNotEmpty()) {
                    item(key = "kernel_skipped") {
                        KernelSkippedCardMaterial(items = uiState.kernelSkipped)
                    }
                }
                if (uiState.kernelOrphans.isNotEmpty()) {
                    item(key = "kernel_orphans") {
                        KernelOrphanCardMaterial(items = uiState.kernelOrphans)
                    }
                }
            }
        }
    }
}

@Composable
private fun InstalledCardMaterial(
    item: InstalledPluginItem,
    onToggleEnabled: (InstalledPlugin, Boolean) -> Unit,
    onUninstall: (InstalledPlugin) -> Unit,
    onRequestConfirmUninstall: (String) -> Unit,
    onRestoreUninstall: (String) -> Unit,
    onUndoUninstall: (InstalledPlugin) -> Unit,
    onUpdate: (InstalledPluginItem) -> Unit,
) {
    val installed = item.installed
    val kernel = item.kernel
    // 名称 / 简介优先用商城索引；断网或本地导入的插件回退到 plugin.json 里的信息，
    // 最后回退到内核报告里的展示元数据（`display_name` / `description`）。
    val name = item.info?.name.orEmpty()
        .ifBlank { installed.name }
        .ifBlank { kernel?.displayName.orEmpty() }
        .ifBlank { installed.id }
    val version = installed.version.ifBlank { item.info?.latest.orEmpty() }
    val summary = item.info?.summary.orEmpty()
        .ifBlank { installed.summary }
        .ifBlank { kernel?.description.orEmpty() }
    val pendingConfirm = item.confirmUninstall
    val struck = installed.pendingUninstall || pendingConfirm
    val textDecoration = if (struck) TextDecoration.LineThrough else null
    // 运行中已标记待卸载 → 撤销；停止时已划掉 → 确认卸载；否则先划掉。
    val deleteAction: () -> Unit = when {
        installed.pendingUninstall -> ({ onUndoUninstall(installed) })
        pendingConfirm -> ({ onRequestConfirmUninstall(installed.id) })
        else -> ({ onUninstall(installed) })
    }
    var expanded by remember(installed.id) { mutableStateOf(false) }

    TonalCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = { if (summary.isNotBlank()) expanded = !expanded },
    ) {
        Column(modifier = Modifier.padding(16.dp, 14.dp, 16.dp, 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = textDecoration,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${stringResource(R.string.plugin_version)}: $version",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textDecoration = textDecoration,
                        )
                        // 内核真实加载结果；内核没跑 / 没匹配上时不显示。
                        if (kernel != null) {
                            Spacer(Modifier.width(6.dp))
                            KernelStateBadgeMaterial(state = kernel.state)
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                ExpressiveSwitch(
                    enabled = !struck,
                    checked = installed.enabled && !installed.pendingUninstall,
                    onCheckedChange = { checked ->
                        if (checked != installed.enabled) onToggleEnabled(installed, checked)
                    },
                )
            }

            if (summary.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textDecoration = textDecoration,
                    maxLines = if (expanded) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(),
                )
            }

            // 依赖缺失提示：依赖的插件被卸载 / 停用后，卡片上直接说清楚缺的是谁。
            if (item.missingDepends.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(
                        R.string.plugin_dependency_missing_hard,
                        item.missingDepends.joinToString("、"),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textDecoration = textDecoration,
                )
            }
            if (item.missingOptionalDepends.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(
                        R.string.plugin_dependency_missing_soft,
                        item.missingOptionalDepends.joinToString("、"),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textDecoration = textDecoration,
                )
            }

            // 更新失败：核心记下的错误原样提示一行，成功 / 再次更新时核心会清掉。
            val updateError = item.updateError
            if (updateError != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.plugin_update_failed, updateError),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            if (installed.pendingRestart || installed.pendingUninstall) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(
                            if (installed.pendingUninstall) R.string.plugin_pending_uninstall
                            else R.string.plugin_restart_needed
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (installed.pendingUninstall) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    )
                }
            }

            if (kernel != null && kernel.reason.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.plugin_kernel_reason, kernel.reason),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            if (kernel != null && kernel.state == KernelPluginState.PENDING && kernel.missing.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(
                        R.string.plugin_kernel_missing,
                        kernel.missing.joinToString("、"),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            HorizontalDivider(thickness = Dp.Hairline, modifier = Modifier.padding(vertical = 8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 有新版才出「更新」；更新进行中同一位置改成进度文字，不可点击。
                val updateProgress = item.updateProgress
                if (updateProgress != null) {
                    Text(
                        text = stringResource(R.string.plugin_updating, updateProgress),
                        style = MaterialTheme.typography.bodyMedium,
                        // 更新中同样用主题蓝，和「更新」按钮的强调色保持一致。
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(8.dp))
                } else if (item.updateVersion != null && !struck) {
                    // 主题蓝的实心按钮：灰色禁用 / 卸载按钮旁边一眼能看见。
                    Button(
                        onClick = { onUpdate(item) },
                        modifier = Modifier.defaultMinSize(minWidth = 52.dp, minHeight = 32.dp),
                        contentPadding = ButtonDefaults.TextButtonContentPadding,
                        shape = ButtonDefaults.textShape,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CloudDownload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.plugin_update),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                }
                if (pendingConfirm) {
                    FilledTonalButton(onClick = { onRestoreUninstall(installed.id) }) {
                        Icon(
                            imageVector = Icons.Rounded.Sync,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.plugin_restore))
                    }
                    Spacer(Modifier.width(8.dp))
                }
                FilledTonalButton(
                    onClick = deleteAction,
                ) {
                    Icon(
                        imageVector = if (installed.pendingUninstall) {
                            Icons.Rounded.Sync
                        } else {
                            Icons.Rounded.DeleteOutline
                        },
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(
                            when {
                                installed.pendingUninstall -> R.string.plugin_undo
                                pendingConfirm -> R.string.plugin_confirm_uninstall
                                else -> R.string.plugin_uninstall
                            }
                        )
                    )
                }
            }
        }
    }
}

/**
 * 内核状态徽标：把内核报的 `state` 直接标在插件上。
 */
@Composable
private fun KernelStateBadgeMaterial(state: KernelPluginState) {
    val background = when (state) {
        KernelPluginState.ACTIVE -> MaterialTheme.colorScheme.secondaryContainer
        KernelPluginState.FAILED -> MaterialTheme.colorScheme.errorContainer
        KernelPluginState.PENDING, KernelPluginState.ACTIVATING, KernelPluginState.UNKNOWN ->
            MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val tint = when (state) {
        KernelPluginState.ACTIVE -> MaterialTheme.colorScheme.onSecondaryContainer
        KernelPluginState.FAILED -> MaterialTheme.colorScheme.onErrorContainer
        KernelPluginState.PENDING, KernelPluginState.ACTIVATING, KernelPluginState.UNKNOWN ->
            MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        text = stringResource(
            when (state) {
                KernelPluginState.ACTIVE -> R.string.plugin_kernel_state_active
                KernelPluginState.PENDING -> R.string.plugin_kernel_state_pending
                KernelPluginState.ACTIVATING -> R.string.plugin_kernel_state_activating
                KernelPluginState.FAILED -> R.string.plugin_kernel_state_failed
                KernelPluginState.UNKNOWN -> R.string.plugin_kernel_state_unknown
            }
        ),
        fontSize = 11.sp,
        color = tint,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(background)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        fontWeight = FontWeight.Medium,
        maxLines = 1,
    )
}

/** 「内核跳过的插件」：内核在插件目录里扫到、但连内核都没进去的候选。 */
@Composable
private fun KernelSkippedCardMaterial(items: List<KernelSkippedPlugin>) {
    TonalCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp, 14.dp, 16.dp, 14.dp)) {
            Text(
                text = stringResource(R.string.plugin_kernel_skipped_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.plugin_kernel_skipped_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
            items.forEach { skipped ->
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    Text(
                        text = skipped.path.substringAfterLast('/'),
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (skipped.reason.isNotBlank()) {
                        Text(
                            text = stringResource(R.string.plugin_kernel_reason, skipped.reason),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

/** 「内核已加载但不在本机注册表」：匹配不上注册表的条目单独列出，不丢。 */
@Composable
private fun KernelOrphanCardMaterial(items: List<KernelPluginInfo>) {
    TonalCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp, 14.dp, 16.dp, 14.dp)) {
            Text(
                text = stringResource(R.string.plugin_kernel_orphans_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.plugin_kernel_orphans_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
            items.forEach { plugin ->
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = plugin.displayName.ifBlank { plugin.name }
                                .ifBlank { plugin.file },
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Spacer(Modifier.width(6.dp))
                        KernelStateBadgeMaterial(state = plugin.state)
                    }
                    if (plugin.description.isNotBlank()) {
                        Text(
                            text = plugin.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = stringResource(R.string.plugin_kernel_file, plugin.file),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (plugin.reason.isNotBlank()) {
                        Text(
                            text = stringResource(R.string.plugin_kernel_reason, plugin.reason),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    if (plugin.state == KernelPluginState.PENDING && plugin.missing.isNotEmpty()) {
                        Text(
                            text = stringResource(
                                R.string.plugin_kernel_missing,
                                plugin.missing.joinToString("、"),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun PluginCenterHintMaterial(text: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 80.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(40.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = text,
            fontSize = 15.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
