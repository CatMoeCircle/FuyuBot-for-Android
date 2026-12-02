package com.CatMoeCircle.fuyutd.ui.screen.plugin

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.CatMoeCircle.fuyutd.R
import com.CatMoeCircle.fuyutd.data.plugin.assetForDevice
import com.CatMoeCircle.fuyutd.data.plugin.isAbiCompatible
import com.CatMoeCircle.fuyutd.data.plugin.isUsable
import com.CatMoeCircle.fuyutd.ui.component.markdown.MarkdownView
import com.CatMoeCircle.fuyutd.ui.component.material.ExpressiveScaffold
import com.CatMoeCircle.fuyutd.ui.component.material.ExpressiveTabRow
import com.CatMoeCircle.fuyutd.ui.component.material.TonalCard
import com.CatMoeCircle.fuyutd.ui.component.material.TopBarBackButton
import com.CatMoeCircle.fuyutd.ui.component.material.expressiveTopAppBarColors
import kotlinx.coroutines.launch

/**
 * 插件详情页（Material 风格）：顶栏是插件名，下面三个标签——自述文件 / 版本信息 / 运行信息。
 *
 * [detail] 为 null 表示数据还没就绪（或插件已经从列表里消失），界面只留一个占位提示。
 */
@Composable
fun PluginDetailMaterial(
    detail: PluginDetailState?,
    repoMode: Boolean,
    onBack: () -> Unit,
    onInstall: () -> Unit,
    onUninstall: () -> Unit,
    onSelectVersion: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    // 商城页共用这个页面，但不展示「运行信息」：那边只有自述文件与版本信息。
    val tabs = buildList {
        add(stringResource(R.string.plugin_detail_tab_readme))
        add(stringResource(R.string.plugin_detail_tab_version))
        if (!repoMode) add(stringResource(R.string.plugin_detail_tab_runtime))
    }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { tabs.size })
    // 数据回来后按插件状态落位：失败 / 跳过的先看运行信息，正常的先看自述文件。
    LaunchedEffect(detail?.key) {
        if (detail != null) pagerState.scrollToPage(initialDetailTab(detail.kind))
    }

    ExpressiveScaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Text(
                            text = detail?.name ?: stringResource(R.string.plugin_title),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = { TopBarBackButton(onClick = onBack) },
                    colors = expressiveTopAppBarColors(),
                    windowInsets = WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                    ),
                )
                ExpressiveTabRow(
                    selectedTabIndex = pagerState.currentPage,
                    tabs = tabs,
                    onTabClick = { index ->
                        scope.launch { pagerState.animateScrollToPage(index) }
                    },
                )
            }
        },
        contentWindowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal
        ),
    ) { paddingValues ->
        if (detail == null) {
            MissingHintMaterial()
        } else {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                overscrollEffect = null,
            ) { page ->
                when (page) {
                    PLUGIN_DETAIL_TAB_README -> DetailReadmePageMaterial(detail)
                    PLUGIN_DETAIL_TAB_VERSION -> DetailInfoPageMaterial(
                        rows = pluginVersionRows(detail),
                        selector = if (repoMode) {
                            { VersionSelectorMaterial(detail, onSelect = onSelectVersion) }
                        } else {
                            null
                        },
                        selectorIndex = 2,
                        footer = if (repoMode) {
                            { RepoActionMaterial(detail, onInstall = onInstall, onUninstall = onUninstall) }
                        } else {
                            null
                        },
                    )

                    else -> DetailInfoPageMaterial(pluginRuntimeRows(detail))
                }
            }
        }
    }
}

@Composable
private fun DetailReadmePageMaterial(detail: PluginDetailState) {
    // README 用 WebView 渲染：给足高度，长文由 MarkdownView 内部滚动，避免和外层抢手势。
    val maxHeight = LocalWindowInfo.current.containerDpSize.height * 0.9f
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        if (detail.readmeFailed) {
            Text(
                text = stringResource(R.string.plugin_detail_readme_failed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
        }
        val readme = detail.readme
        if (readme.isNullOrBlank()) {
            Text(
                text = stringResource(
                    if (detail.readmeLoading) {
                        R.string.plugin_detail_readme_loading
                    } else {
                        R.string.plugin_detail_no_readme
                    }
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            MarkdownView(
                markdown = readme,
                baseUrl = detail.readmeBaseUrl,
                maxHeight = maxHeight,
            )
        }
    }
}

@Composable
private fun DetailInfoPageMaterial(
    rows: List<PluginDetailRow>,
    selector: (@Composable () -> Unit)? = null,
    selectorIndex: Int = 0,
    footer: (@Composable () -> Unit)? = null,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            TonalCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp, 6.dp, 16.dp, 6.dp)) {
                    // 版本行插在指定位置（商城版是「ID」之后、「版本 ABI」之前），点行尾三点弹出列表。
                    val divider: @Composable () -> Unit = { HorizontalDivider() }
                    var firstBlock = true
                    rows.forEachIndexed { index, row ->
                        if (selector != null && index == selectorIndex) {
                            if (!firstBlock) divider()
                            selector()
                            firstBlock = false
                        }
                        if (!firstBlock) divider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                        ) {
                            Text(
                                text = row.label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(104.dp),
                            )
                            Text(
                                text = row.value,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (row.emphasized) FontWeight.Medium else FontWeight.Normal,
                                color = if (row.emphasized) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        firstBlock = false
                    }
                }
            }
        }
        if (footer != null) {
            item { footer() }
        }
    }
}

/**
 * 版本选择：卡片里的一行「已选版本  v1.2.0 · 推荐」，行尾是三点点按展开版本抽屉，
 * 选完自动收起。不可选的版本只在版本号后面挂一句「不兼容当前版本」。
 */
@Composable
private fun VersionSelectorMaterial(
    detail: PluginDetailState,
    onSelect: (String) -> Unit,
) {
    val choices = pluginVersionChoices(detail)
    var expanded by remember { mutableStateOf(false) }
    val selected = detail.repoVersion
    val recommendedMark = stringResource(R.string.plugin_detail_recommended_mark)
    val installedMark = stringResource(R.string.plugin_installed)
    val incompatibleMark = stringResource(R.string.plugin_detail_incompatible_version)
    val selectedText = selected?.let { version ->
        buildString {
            append("v").append(version.version)
            if (version.version == detail.recommendedVersion) {
                append(" · ").append(recommendedMark)
            }
            if (version.version == detail.installed?.version) {
                append(" · ").append(installedMark)
            }
        }
    } ?: detail.info?.latest?.takeIf { it.isNotBlank() }?.let { "v$it" }
        ?: stringResource(R.string.plugin_detail_not_installed)

    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.plugin_detail_selected_version),
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(104.dp),
            )
            Text(
                text = selectedText,
                fontSize = 14.sp,
                maxLines = 1,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            // 页面上的版本和内核 ABI 对不上时，这里也直接标出来，不用点开列表才知道。
            if (choices.firstOrNull {
                    it.version.version == (selected?.version ?: detail.info?.latest)
                }?.selectable == false
            ) {
                Text(
                    text = incompatibleMark,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
            if (choices.isNotEmpty()) {
                // 三点锚点 + Popup：版本列表浮在页面上，不把下面的信息行往下顶。
                Box {
                    IconButton(
                        onClick = { expanded = !expanded },
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    if (expanded) {
                        Popup(
                            alignment = Alignment.TopEnd,
                            offset = IntOffset(
                                x = 0,
                                y = with(LocalDensity.current) { 34.dp.roundToPx() },
                            ),
                            onDismissRequest = { expanded = false },
                            properties = PopupProperties(focusable = true),
                        ) {
                            val appear = remember { Animatable(0f) }
                            LaunchedEffect(Unit) {
                                appear.animateTo(1f, tween(durationMillis = 160, easing = FastOutSlowInEasing))
                            }
                            Surface(
                                modifier = Modifier
                                    // 外圈留白给阴影，弹出的面板才有「浮在页面上」的感觉。
                                    .padding(10.dp)
                                    .widthIn(min = 190.dp, max = 260.dp)
                                    .graphicsLayer {
                                        alpha = appear.value
                                        val scale = 0.92f + 0.08f * appear.value
                                        scaleX = scale
                                        scaleY = scale
                                        transformOrigin = TransformOrigin(1f, 0f)
                                    },
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                tonalElevation = 0.dp,
                                shadowElevation = 10.dp,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .heightIn(max = 320.dp)
                                        .verticalScroll(rememberScrollState())
                                        .padding(vertical = 4.dp),
                                ) {
                                    choices.forEach { choice ->
                                        VersionDrawerRowMaterial(
                                            choice = choice,
                                            selected = choice.version.version == selected?.version,
                                            installedMark = installedMark,
                                            incompatibleMark = incompatibleMark,
                                            onClick = {
                                                onSelect(choice.version.version)
                                                expanded = false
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
    }
}

/** 版本弹窗的一行：版本号 +（已安装）+（不兼容当前版本）。不可选的行置灰且不可点。 */
@Composable
private fun VersionDrawerRowMaterial(
    choice: PluginVersionChoice,
    selected: Boolean,
    installedMark: String,
    incompatibleMark: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = choice.selectable, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "v${choice.version.version}",
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = when {
                !choice.selectable -> MaterialTheme.colorScheme.onSurfaceVariant
                selected -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurface
            },
        )
        if (choice.installed) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = installedMark,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!choice.selectable) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = incompatibleMark,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/**
 * 商城模式的版本信息页底部动作：选中版本可装就「安装」，已装同一版本就「卸载」；
 * 设备不支持、或选中的版本装不了时只提示。
 */
@Composable
private fun RepoActionMaterial(
    detail: PluginDetailState,
    onInstall: () -> Unit,
    onUninstall: () -> Unit,
) {
    val version = detail.repoVersion
    val usable = version != null && version.isAbiCompatible() && version.isUsable() &&
        version.assetForDevice() != null
    when {
        version == null -> Unit

        !detail.deviceSupported -> Text(
            text = stringResource(R.string.plugin_detail_device_unsupported),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        !usable -> Text(
            text = stringResource(R.string.plugin_detail_version_unavailable),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        detail.installed != null && detail.installed.version == version.version -> TextButton(
            onClick = onUninstall,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.plugin_detail_uninstall))
        }

        else -> TextButton(
            onClick = onInstall,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.plugin_detail_install))
        }
    }
}

@Composable
private fun MissingHintMaterial() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.plugin_detail_missing),
            fontSize = 15.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
