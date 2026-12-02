package dev.hyprdroid.launcher.dotfiles

/**
 * A rice matched against this device: app components resolved, missing apps and modules listed.
 * Nothing here installs, launches or executes anything; it only prepares data and a report.
 */
internal data class RicePlan(val rice: Rice, val report: RiceReport)

internal data class RiceReport(
    val warnings: List<String>,
    val missingApps: List<String>,
    val substitutedApps: Int,
    val missingModules: List<String>,
) {
    val clean: Boolean get() = warnings.isEmpty() && missingApps.isEmpty() && missingModules.isEmpty()
}

/**
 * [launchable] are the current profile's launcher components. A component from another device that
 * is not present resolves to a launcher activity of the same package, otherwise it is dropped.
 * [availableModules] are tile modules this build can render; others stay in the layout and show the
 * neutral module picker until the user installs the package (the report names the command).
 */
internal fun planRice(rice: Rice, warnings: List<String>, launchable: Collection<String>, availableModules: Set<String>): RicePlan {
    val installed = launchable.toSet()
    val byPackage = launchable.groupBy { it.substringBefore('/') }.mapValues { (_, components) -> components.sorted().first() }
    val missing = sortedSetOf<String>()
    var substituted = 0
    fun resolve(components: List<String>): List<String> = components.mapNotNull { component ->
        when {
            component in installed -> component
            byPackage[component.substringBefore('/')] != null -> { substituted++; byPackage.getValue(component.substringBefore('/')) }
            else -> { missing += component.substringBefore('/'); null }
        }
    }.distinct()
    val workspaces = rice.workspaces.map { it.copy(apps = resolve(it.apps)) }
    val dock = resolve(rice.dock)
    val usedModules = rice.workspaces.mapNotNull { it.tiling?.layout }.flatMap { it.windows() }.map { it.module }
    val missingModules = (usedModules + rice.requiredModules).filter { it.isNotEmpty() && it !in availableModules }.distinct().sorted()
    return RicePlan(rice.copy(workspaces = workspaces, dock = dock), RiceReport(warnings, missing.toList(), substituted, missingModules))
}
