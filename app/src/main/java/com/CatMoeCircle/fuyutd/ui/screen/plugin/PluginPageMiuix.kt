package com.CatMoeCircle.fuyutd.ui.screen.plugin

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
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
import com.CatMoeCircle.fuyutd.ui.theme.LocalEnableBlur
import com.CatMoeCircle.fuyutd.ui.util.BlurredBar
import com.CatMoeCircle.fuyutd.ui.util.rememberBlurBackdrop
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.Download
import top.yukonga.miuix.kmp.icon.extended.Undo
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
fun PluginPageMiuix(
    uiState: PluginUiState,
    actions: PluginScreenActions,
    bottomInnerPadding: Dp,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val enableBlur = LocalEnableBlur.current
    val backdrop = rememberBlurBackdrop(enableBlur)
    val barColor = if (backdrop != null) Color.Transparent else colorScheme.surface

    Scaffold(
        topBar = {
            BlurredBar(backdrop) {
                TopAppBar(
                    color = barColor,
                    title = stringResource(R.string.plugin_title),
                    scrollBehavior = scrollBehavior,
                    navigationIcon = {
                        IconButton(onClick = actions.onOpenRepo) {
                            Icon(
                                imageVector = MiuixIcons.Download,
                                contentDescription = stringResource(R.string.plugin_tab_repo),
                                tint = colorScheme.onBackground,
                            )
                        }
                    },
                    actions = {
                        if (uiState.rebootNeeded) {
                            IconButton(onClick = actions.onReboot) {
                                Icon(
                                    imageVector = Icons.Rounded.RestartAlt,
                                    contentDescription = stringResource(R.string.plugin_reboot),
                                    tint = colorScheme.primary,
                                )
                            }
                        }
                    },
                )
            }
        },
        popupHost = { },
        contentWindowInsets = WindowInsets.systemBars.add(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
            ) {
                PullToRefresh(
                    isRefreshing = uiState.loading,
                    onRefresh = actions.onRefresh,
                    modifier = Modifier.fillMaxSize(),
                    topAppBarScrollBehavior = scrollBehavior,
                    refreshTexts = listOf(
                        stringResource(R.string.plugin_pull_to_refresh),
                        stringResource(R.string.plugin_release_to_refresh),
                        stringResource(R.string.plugin_refreshing),
                        stringResource(R.string.plugin_refreshed),
                    ),
                ) {
                    InstalledListMiuix(
                        uiState = uiState,
                        actions = actions,
                        bottomInnerPadding = bottomInnerPadding,
                        nestedScrollConnection = scrollBehavior.nestedScrollConnection,
                    )
                }
            }
            PluginImportFabMiuix(
                importing = uiState.importing,
                onClick = actions.onImportZip,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = bottomInnerPadding + 16.dp),
            )
        }
    }
}

/**
 * 右下角「＋」：导入本地 zip 插件包（与 KernelSU 模块页同位置）。
 *
 * 导入中置灰并忽略点击，避免连续选包；导入完成后列表随注册表刷新。
 */
@Composable
private fun PluginImportFabMiuix(
    importing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(56.dp)
            .alpha(if (importing) 0.5f else 1f)
            .clip(CircleShape)
            .background(colorScheme.primary)
            .clickable(enabled = !importing, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription = stringResource(R.string.plugin_import_zip),
            tint = colorScheme.onPrimary,
            modifier = Modifier.size(28.dp),
        )
    }
}

@Composable
private fun InstalledListMiuix(
    uiState: PluginUiState,
    actions: PluginScreenActions,
    bottomInnerPadding: Dp,
    nestedScrollConnection: androidx.compose.ui.input.nestedscroll.NestedScrollConnection,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        if (uiState.installed.isEmpty() &&
            uiState.kernelSkipped.isEmpty() &&
            uiState.kernelOrphans.isEmpty()
        ) {
            PluginCenterHint(stringResource(R.string.plugin_empty))
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .scrollEndHaptic()
                    .overScrollVertical()
                    .nestedScroll(nestedScrollConnection),
                contentPadding = PaddingValues(top = 8.dp, bottom = bottomInnerPadding + 12.dp),
                overscrollEffect = null,
            ) {
                items(uiState.installed, key = { it.installed.id }) { item ->
                    InstalledCardMiuix(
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
                        KernelSkippedCardMiuix(items = uiState.kernelSkipped)
                    }
                }
                if (uiState.kernelOrphans.isNotEmpty()) {
                    item(key = "kernel_orphans") {
                        KernelOrphanCardMiuix(items = uiState.kernelOrphans)
                    }
                }
            }
        }
    }
}

@Composable
private fun InstalledCardMiuix(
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
    // 商城里有更新 / 正在更新 / 上次更新失败；三者都为空时卡片跟以前一样。
    val updateVersion = item.updateVersion
    val updateProgress = item.updateProgress
    val updateError = item.updateError
    val textDecoration = if (struck) TextDecoration.LineThrough else null
    // 运行中已标记待卸载 → 撤销；停止时已划掉 → 确认卸载；否则先划掉。
    val deleteAction: () -> Unit = when {
        installed.pendingUninstall -> ({ onUndoUninstall(installed) })
        pendingConfirm -> ({ onRequestConfirmUninstall(installed.id) })
        else -> ({ onUninstall(installed) })
    }
    var expanded by remember(installed.id) { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        insideMargin = PaddingValues(16.dp),
    ) {
        Column {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 4.dp),
                ) {
                    Text(
                        text = name,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurface,
                        textDecoration = textDecoration,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${stringResource(R.string.plugin_version)}: $version",
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 2.dp),
                            fontWeight = FontWeight.Medium,
                            color = colorScheme.onSurfaceVariantSummary,
                            textDecoration = textDecoration,
                        )
                        // 内核真实加载结果；内核没跑 / 没匹配上时不显示。
                        if (kernel != null) {
                            Spacer(Modifier.width(6.dp))
                            KernelStateBadgeMiuix(state = kernel.state)
                        }
                    }
                }
                Switch(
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
                    fontSize = 14.sp,
                    color = colorScheme.onSurfaceVariantSummary,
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
                    fontSize = 12.sp,
                    color = colorScheme.error,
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
                    fontSize = 12.sp,
                    color = colorScheme.onSurfaceVariantSummary,
                    textDecoration = textDecoration,
                )
            }

            if (installed.pendingRestart || installed.pendingUninstall) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(
                            if (installed.pendingUninstall) R.string.plugin_pending_uninstall
                            else R.string.plugin_restart_needed
                        ),
                        fontSize = 12.sp,
                        color = if (installed.pendingUninstall) colorScheme.error else colorScheme.primary,
                    )
                }
            }

            if (kernel != null && kernel.reason.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.plugin_kernel_reason, kernel.reason),
                    fontSize = 12.sp,
                    color = colorScheme.error,
                )
            }

            if (kernel != null && kernel.state == KernelPluginState.PENDING && kernel.missing.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(
                        R.string.plugin_kernel_missing,
                        kernel.missing.joinToString("、"),
                    ),
                    fontSize = 12.sp,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }

            // 上次更新失败：跟内核错误一样用错误色小字，再点「更新」即可重试。
            if (updateError != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.plugin_update_failed, updateError),
                    fontSize = 12.sp,
                    color = colorScheme.error,
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                thickness = 0.5.dp,
                color = colorScheme.outline.copy(alpha = 0.5f),
            )

            Row {
                Spacer(Modifier.weight(1f))
                if (pendingConfirm) {
                    IconButton(onClick = { onRestoreUninstall(installed.id) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = MiuixIcons.Undo,
                                contentDescription = null,
                                tint = colorScheme.onSurfaceVariantActions,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.plugin_restore),
                                color = colorScheme.onSurfaceVariantActions,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp,
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                }
                // 有新版时给「更新」；正在更新就原地换成进度文字，避免重复点。
                if (updateVersion != null && !struck) {
                    if (updateProgress != null) {
                        Text(
                            text = stringResource(R.string.plugin_updating, updateProgress),
                            // 更新中同样用主题蓝，和「更新」按钮的强调色保持一致。
                            color = colorScheme.primary,
                            fontWeight = FontWeight.Medium,
                            fontSize = 14.sp,
                            modifier = Modifier
                                .align(Alignment.CenterVertically)
                                .padding(horizontal = 12.dp),
                        )
                    } else {
                        // 用主题蓝的实心胶囊，让「更新」在灰色禁用/卸载按钮里一眼可见。
                        IconButton(onClick = { onUpdate(item) }) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(colorScheme.primary)
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = MiuixIcons.Download,
                                    contentDescription = null,
                                    tint = colorScheme.onPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.plugin_update),
                                    color = colorScheme.onPrimary,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                }
                IconButton(
                    onClick = deleteAction,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (installed.pendingUninstall) MiuixIcons.Undo else MiuixIcons.Delete,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariantActions,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(
                                when {
                                    installed.pendingUninstall -> R.string.plugin_undo
                                    pendingConfirm -> R.string.plugin_confirm_uninstall
                                    else -> R.string.plugin_uninstall
                                }
                            ),
                            color = colorScheme.onSurfaceVariantActions,
                            fontWeight = FontWeight.Medium,
                            fontSize = 14.sp,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 内核状态徽标：把内核报的 `state` 直接标在插件上。
 */
@Composable
private fun KernelStateBadgeMiuix(state: KernelPluginState) {
    val background = when (state) {
        KernelPluginState.ACTIVE -> colorScheme.secondaryContainer.copy(alpha = 0.8f)
        KernelPluginState.FAILED -> colorScheme.error.copy(alpha = 0.12f)
        KernelPluginState.PENDING, KernelPluginState.ACTIVATING, KernelPluginState.UNKNOWN ->
            colorScheme.surfaceContainerHigh
    }
    val tint = when (state) {
        KernelPluginState.ACTIVE -> colorScheme.onSecondaryContainer
        KernelPluginState.FAILED -> colorScheme.error
        KernelPluginState.PENDING, KernelPluginState.ACTIVATING, KernelPluginState.UNKNOWN ->
            colorScheme.onSurfaceVariantSummary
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
private fun KernelSkippedCardMiuix(items: List<KernelSkippedPlugin>) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        insideMargin = PaddingValues(16.dp),
    ) {
        Column {
            Text(
                text = stringResource(R.string.plugin_kernel_skipped_title),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.plugin_kernel_skipped_desc),
                fontSize = 12.sp,
                color = colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(top = 2.dp),
            )
            items.forEach { skipped ->
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    Text(
                        text = skipped.path.substringAfterLast('/'),
                        fontSize = 14.sp,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (skipped.reason.isNotBlank()) {
                        Text(
                            text = stringResource(R.string.plugin_kernel_reason, skipped.reason),
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariantSummary,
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
private fun KernelOrphanCardMiuix(items: List<KernelPluginInfo>) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        insideMargin = PaddingValues(16.dp),
    ) {
        Column {
            Text(
                text = stringResource(R.string.plugin_kernel_orphans_title),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.plugin_kernel_orphans_desc),
                fontSize = 12.sp,
                color = colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(top = 2.dp),
            )
            items.forEach { plugin ->
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = plugin.displayName.ifBlank { plugin.name }
                                .ifBlank { plugin.file },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Spacer(Modifier.width(6.dp))
                        KernelStateBadgeMiuix(state = plugin.state)
                    }
                    if (plugin.description.isNotBlank()) {
                        Text(
                            text = plugin.description,
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(top = 2.dp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = stringResource(R.string.plugin_kernel_file, plugin.file),
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(top = 2.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (plugin.reason.isNotBlank()) {
                        Text(
                            text = stringResource(R.string.plugin_kernel_reason, plugin.reason),
                            fontSize = 12.sp,
                            color = colorScheme.error,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    if (plugin.state == KernelPluginState.PENDING && plugin.missing.isNotEmpty()) {
                        Text(
                            text = stringResource(
                                R.string.plugin_kernel_missing,
                                plugin.missing.joinToString("、"),
                            ),
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun PluginCenterHint(text: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 80.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.size(40.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = text,
            fontSize = 15.sp,
            color = colorScheme.onSurfaceVariantSummary,
        )
    }
}
