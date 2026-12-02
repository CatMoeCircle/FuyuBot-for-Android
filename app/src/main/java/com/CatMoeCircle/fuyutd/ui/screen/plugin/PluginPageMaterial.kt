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
import com.CatMoeCircle.fuyutd.data.kernel.KernelPluginState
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
    onOpenDetail: (String) -> Unit,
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
                    onOpenDetail = onOpenDetail,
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
    onOpenDetail: (String) -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        if (uiState.installed.isEmpty() && uiState.kernelExtras.isEmpty()) {
            PluginCenterHintMaterial(stringResource(R.string.plugin_empty))
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(nestedScrollConnection),
                // 底部预留悬浮「＋」的高度（56dp）+ 上下留白，否则最后一张卡片的卸载按钮会被挡住。
                contentPadding = PaddingValues(top = 8.dp, bottom = bottomInnerPadding + 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(uiState.installed, key = { it.detailKey }) { item ->
                    InstalledCardMaterial(
                        item = item,
                        onToggleEnabled = actions.onToggleEnabled,
                        onUninstall = actions.onUninstall,
                        onRequestConfirmUninstall = actions.onRequestConfirmUninstall,
                        onRestoreUninstall = actions.onRestoreUninstall,
                        onUndoUninstall = actions.onUndoUninstall,
                        onUpdate = actions.onUpdate,
                        onOpenDetail = { onOpenDetail(item.detailKey) },
                    )
                }
                // 内核跳过 / 未注册的插件跟已装插件排在同一列，不再单列底部区块。
                items(uiState.kernelExtras, key = { it.key }) { extra ->
                    PluginExtraCardMaterial(
                        entry = extra,
                        onOpenDetail = { onOpenDetail(extra.detailKey) },
                    )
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
    onOpenDetail: () -> Unit,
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
    // 内核明确报了加载失败：整张卡片置灰，开关显示为关闭。
    val failed = item.kind == PluginCardKind.FAILED

    TonalCard(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (failed) 0.55f else 1f),
        onClick = onOpenDetail,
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
                    // 加载失败的插件开关只做状态展示：显示为关闭，且不响应点击。
                    enabled = !struck && !failed,
                    checked = if (failed) false else installed.enabled && !installed.pendingUninstall,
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
                    maxLines = 2,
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

            // 内核在扫描阶段就把这个文件跳过了：把原因写在小字里，点卡片可在详情页看到完整说明。
            val skipReason = item.skipped?.reason.orEmpty()
            if (skipReason.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.plugin_kernel_reason, skipReason),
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

/**
 * 内核里有、注册表里没有的插件卡片（内核跳过 / 内核已加载但未注册）。
 *
 * 跳过与加载失败一样整卡置灰；跳过的插件在内核眼里是「目录里有、但没进内核」，
 * 与用户启停无关，所以开关保持开启且只做展示。整张卡可点，进详情页的「运行信息」看原因。
 */
@Composable
private fun PluginExtraCardMaterial(
    entry: PluginExtraEntry,
    onOpenDetail: () -> Unit,
) {
    TonalCard(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (entry.kind.grayed) 0.55f else 1f),
        onClick = onOpenDetail,
    ) {
        Column(modifier = Modifier.padding(16.dp, 14.dp, 16.dp, 14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (entry.version.isNotBlank()) {
                            Text(
                                text = "${stringResource(R.string.plugin_version)}: ${entry.version}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        if (entry.state != null) {
                            KernelStateBadgeMaterial(state = entry.state)
                        } else {
                            SkippedBadgeMaterial()
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                ExpressiveSwitch(
                    // 只做展示：跳过 / 未注册的插件在插件页里不能启停。
                    enabled = false,
                    checked = entry.kind != PluginCardKind.FAILED,
                    onCheckedChange = { },
                )
            }
            if (entry.summary.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = entry.summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 「已跳过」徽标：内核在扫描阶段就没让这个候选进内核。 */
@Composable
private fun SkippedBadgeMaterial() {
    Text(
        text = stringResource(R.string.plugin_kernel_state_skipped),
        fontSize = 11.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        fontWeight = FontWeight.Medium,
        maxLines = 1,
    )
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
