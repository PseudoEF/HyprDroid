package dev.hyprdroid.launcher.modules

import dev.hyprdroid.launcher.ui.tr

import dev.hyprdroid.launcher.R

import dev.hyprdroid.launcher.packages.HyprPackageManager
import dev.hyprdroid.launcher.packages.PackageException
import dev.hyprdroid.launcher.packages.PackageManifest
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class PackageCommands(
    private val migrateState: suspend (String) -> Unit = {},
    private val manager: () -> HyprPackageManager,
) {
    fun execute(args: List<String>): CommandResult = when (args.firstOrNull()) {
        null, "help" -> if (args.size <= 1) CommandResult.Output(USAGE) else invalid()
        "repo" -> when (args) {
            listOf("repo", "list") -> operation { repositoryStatus() }
            listOf("repo", "update") -> operation(tr(R.string.msg_checking_the_github_catalog)) {
                listOf(tr(R.string.msg_verified_catalog_revision, refreshRepository()))
            }
            else -> invalid()
        }
        "search" -> if (args.size >= 2) {
            operation { listOf(catalogDescription) + available(args.drop(1).joinToString(" ")).summary() }
        } else invalid()
        "list" -> when (args) {
            listOf("list") -> operation { listOf(catalogDescription) + available().summary() }
            listOf("list", "--installed") -> operation { installed().summary(tr(R.string.msg_no_installed_packages)) }
            else -> invalid()
        }
        "info" -> withPackageId(args) { id ->
            val details = info(id)
            val manifest = details.available ?: checkNotNull(details.installed)
            listOf(
                manifest.label(),
                tr(R.string.msg_catalog, details.available?.version ?: tr(R.string.msg_no_entry)),
                tr(R.string.msg_installed, details.installed?.version ?: tr(R.string.msg_none)),
                tr(R.string.msg_plugin_api_runtime_entry, manifest.apiVersion, manifest.runtime, manifest.entry),
                tr(R.string.msg_requested_permissions, manifest.permissions.sorted().joinToString().ifEmpty { tr(R.string.msg_none) }),
                tr(R.string.msg_dependencies, manifest.dependencies.toSortedMap().entries.joinToString { (id, version) ->
                    "$id >= $version"
                }.ifEmpty { tr(R.string.msg_none) }),
            )
        }
        "install" -> if (args.size == 3 && args[2] == "--from-test") {
            operation(tr(R.string.msg_checking_the_migration_from_the_test_pub)) {
                installFromTest(args[1])
                migrateState(args[1])
                finishFixtureMigration(args[1])
                listOf(tr(R.string.msg_installed_the_official_package_tile_stat, args[1]))
            }
        } else withPackageId(args, tr(R.string.msg_verifying_and_installing_the_package)) { id ->
            val changes = install(id)
            if (changes.isEmpty()) listOf(tr(R.string.msg_the_current_or_a_newer_version_of_is_alr, id))
            else changes.map { tr(R.string.msg_installed, it.label()) }
        }
        "remove" -> withPackageId(args, tr(R.string.msg_removing_the_package)) { id ->
            listOf(tr(R.string.msg_removed, remove(id).label()))
        }
        "update" -> if (args.size == 1) {
            operation(tr(R.string.msg_checking_for_updates)) {
                val changes = update()
                if (changes.isEmpty()) listOf(tr(R.string.msg_this_catalog_has_no_updates_for_the_inst))
                else changes.map { tr(R.string.msg_applied, it.label()) }
            }
        } else invalid()
        else -> invalid()
    }

    private fun withPackageId(
        args: List<String>,
        status: String? = null,
        action: HyprPackageManager.(String) -> List<String>,
    ): CommandResult = if (args.size == 2) operation(status) { action(args[1]) } else invalid()

    private fun operation(status: String? = null, action: suspend HyprPackageManager.() -> List<String>): CommandResult {
        val events = buildList {
            if (status != null) add(CommandEvent.Line(status))
            add(CommandEvent.Operation {
                withContext(Dispatchers.IO) {
                    try {
                        CommandOperationResult(manager().action())
                    } catch (error: PackageException) {
                        CommandOperationResult(listOf(tr(R.string.msg_hypr_error, error.message)), failed = true)
                    } catch (_: IOException) {
                        CommandOperationResult(listOf(tr(R.string.msg_hypr_error_could_not_download_read_or_sa)), failed = true)
                    } catch (_: SecurityException) {
                        CommandOperationResult(listOf(tr(R.string.msg_hypr_error_android_denied_storage_access)), failed = true)
                    } catch (error: RuntimeException) {
                        // Any other failure stays in the terminal instead of taking the launcher down.
                        CommandOperationResult(listOf(tr(R.string.msg_hypr_internal_error, error.javaClass.simpleName + ": " + error.message.orEmpty())), failed = true)
                    }
                }
            })
        }
        return CommandResult.Stream(events)
    }

    private fun invalid() = CommandResult.Output(tr(R.string.msg_invalid_arguments_usage_hypr_help), failed = true)

    private fun List<PackageManifest>.summary(empty: String = tr(R.string.msg_no_packages_found)): List<String> =
        if (isEmpty()) listOf(empty) else map { it.label() }

    private fun PackageManifest.label() = "$id $version"

    private companion object {
        val USAGE = listOf(
            "Hypr Package Manager",
            "hypr help",
            "hypr repo list",
            "hypr repo update",
            "hypr search <query>",
            "hypr list",
            "hypr list --installed",
            "hypr info <module>",
            "hypr install <module>",
            "hypr install <module> --from-test",
            "hypr remove <module>",
            "hypr update",
            "hypr tile add <module>",
            "hypr tile list",
            "hypr tile remove <tile-id>",
        ).joinToString("\n")
    }
}
