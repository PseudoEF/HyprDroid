package dev.hyprdroid.launcher.dotfiles

import dev.hyprdroid.launcher.ui.tr

import dev.hyprdroid.launcher.R

import android.content.Context
import android.net.Uri
import dev.hyprdroid.launcher.data.ShellRepository
import dev.hyprdroid.launcher.data.WorkspaceEngineStore
import dev.hyprdroid.launcher.data.WorkspaceRepository
import dev.hyprdroid.launcher.model.QuickSettingsConfig
import dev.hyprdroid.launcher.model.ShellPresentation
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Export, import and rollback of `hyprdroid.toml` (ADR 0004). Files are read through the
 * user's SAF choice only, size-limited before decoding, and never executed.
 */
internal class DotfileService(
    private val context: Context,
    private val shell: ShellRepository,
    private val workspaces: WorkspaceRepository,
    private val engines: WorkspaceEngineStore,
) {
    private val backups get() = File(context.filesDir, "dotfiles").apply { mkdirs() }

    suspend fun current(meta: RiceMeta): RiceExport = exportRice(
        meta, shell.settings.first(), workspaces.settings.first(), engines.load(), engines.openWorkspaces(), shell.quickSettings.first(),
    )

    suspend fun write(uri: Uri, text: String) = withContext(Dispatchers.IO) {
        val output = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException(tr(R.string.msg_file_is_not_writable))
        output.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    /** Reads at most the schema limit; a larger file is rejected before any parsing. */
    suspend fun read(uri: Uri): String = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException(tr(R.string.msg_file_unavailable))
        val bytes = input.use { stream ->
            val buffer = ByteArrayOutputStream()
            val chunk = ByteArray(8 * 1024)
            while (true) {
                val read = stream.read(chunk)
                if (read < 0) break
                buffer.write(chunk, 0, read)
                if (buffer.size() > RiceLimits.MAX_CHARS) throw IOException(tr(R.string.msg_file_is_larger_than_256_kib))
            }
            buffer.toByteArray()
        }
        try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) { throw IOException(tr(R.string.msg_file_is_not_utf_8)) }
    }

    /**
     * Saves a snapshot, then applies shell, workspaces and layouts — one transaction each. If a later
     * step fails, the snapshot is applied back so the shell never stays half-imported.
     */
    suspend fun apply(plan: RicePlan) {
        val snapshot = current(RiceMeta(tr(R.string.msg_before_importing, plan.rice.meta.name).take(RiceLimits.MAX_TEXT))).rice
        saveBackup(RiceToml.write(snapshot))
        try { write(plan.rice) } catch (error: Exception) {
            runCatching { write(snapshot) }
            throw error
        }
    }

    fun hasBackup(): Boolean = latestBackup() != null

    /** Applies the newest snapshot and removes it, so repeated rollbacks walk back through history. */
    suspend fun restoreLatest(launchable: Collection<String>, availableModules: Set<String>) {
        val file = latestBackup() ?: throw IOException(tr(R.string.msg_no_saved_configuration))
        val read = RiceToml.read(withContext(Dispatchers.IO) { file.readText() })
        val rice = read.rice ?: throw IOException(tr(R.string.msg_snapshot_is_corrupted))
        write(planRice(rice, read.warnings, launchable, availableModules).rice)
        withContext(Dispatchers.IO) { file.delete() }
    }

    private suspend fun write(rice: Rice) {
        val d = rice.desktop
        shell.applyRice(rice.theme, rice.themeWallpaper,
            ShellPresentation(d.mode, d.dock, drawerTopbar = d.drawerTopbar, drawerDock = d.drawerDock, sidebarTopbar = d.sidebarButton,
                wallpaperScale = d.wallpaperScale, wallpaperMotion = d.wallpaperMotion),
            rice.dock, rice.panels, QuickSettingsConfig(rice.quickTiles))
        // A rice with no [[workspace]] keeps one empty workspace (a launcher always has at least one).
        val spaces = rice.workspaces.ifEmpty { listOf(RiceWorkspace(dev.hyprdroid.launcher.model.WorkspaceAppearance(), emptyList(), null)) }
        workspaces.replaceAll(spaces.map { it.apps to it.appearance }, spaces.map { it.name })
        val layouts = rice.workspaces.withIndex().mapNotNull { (index, workspace) -> workspace.tiling?.let { index.toString() to it } }.toMap()
        engines.replaceLayouts(layouts.mapValues { it.value.toEngine() }, layouts.filterValues { it.open }.keys)
    }

    private fun latestBackup(): File? = backups.listFiles { file -> file.name.startsWith("backup-") && file.name.endsWith(".toml") }
        ?.maxByOrNull { it.name }

    private suspend fun saveBackup(text: String) = withContext(Dispatchers.IO) {
        File(backups, "backup-%013d.toml".format(System.currentTimeMillis())).writeText(text)
        backups.listFiles { file -> file.name.startsWith("backup-") }?.sortedByDescending { it.name }?.drop(MAX_BACKUPS)?.forEach { it.delete() }
    }

    companion object { const val MAX_BACKUPS = 3 }
}
