package com.CatMoeCircle.fuyutd.data.plugin

/**
 * 安装前解析出的一个依赖：商城里能装、本机还没装的插件。
 *
 * [version] 是按商店规则给本机挑好的可装版本，安装时直接用它。
 */
data class PluginDependency(
    val info: PluginInfo,
    val version: PluginVersion,
)

/**
 * 某个版本安装前解析出的依赖关系。
 *
 * [plugins] 按安装顺序排列（被依赖的在前，依赖的依赖更靠前）；
 * [unresolved] 是商城里找不到对应插件的依赖名（服务名或缺失的插件 id）。
 */
data class PluginDependencyPlan(
    val plugins: List<PluginDependency> = emptyList(),
    val unresolved: List<String> = emptyList(),
) {
    /** 是否需要弹窗确认：有要装的依赖，或有商城里找不到的依赖。 */
    val needsPrompt: Boolean
        get() = plugins.isNotEmpty() || unresolved.isNotEmpty()
}

/**
 * 本机已装插件里声明依赖 [target] 的一项。
 *
 * [via] 是命中的依赖名（插件 id 或服务名）；[hard] 为 true 表示命中 `depends`（硬依赖），
 * 只命中 `optional_depends` 时为 false。
 */
data class PluginDependent(
    val plugin: InstalledPlugin,
    val via: List<String>,
    val hard: Boolean,
)

/** 依赖名对应商城里的哪个插件：先按 id 精确匹配，再按 `provides` 里的服务名匹配。 */
fun List<PluginInfo>.providerOf(name: String): PluginInfo? =
    firstOrNull { it.id == name } ?: firstOrNull { name in it.provides }

/**
 * 本机已装插件里，声明依赖 [target] 的那些（用于卸载前的提示）。
 *
 * 判断口径：别的插件 `depends` / `optional_depends` 里出现 [InstalledPlugin.id]，
 * 或出现 [target] 的 `provides` 里的服务名。清单读不到（旧形态平铺 .so）就没有依赖信息。
 */
fun findDependents(
    target: InstalledPlugin,
    installed: List<InstalledPlugin>,
): List<PluginDependent> {
    val provided = buildSet {
        add(target.id)
        addAll(target.provides)
    }
    return installed.mapNotNull { other ->
        if (other.id == target.id) return@mapNotNull null
        val hard = other.depends.filter { it in provided }
        val soft = other.optionalDepends.filter { it in provided }
        if (hard.isEmpty() && soft.isEmpty()) {
            null
        } else {
            PluginDependent(other, (hard + soft).distinct(), hard.isNotEmpty())
        }
    }
}
