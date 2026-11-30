package dev.hyprdroid.launcher

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import dev.hyprdroid.launcher.data.ShellRepository
import dev.hyprdroid.launcher.data.ShellV3Migration
import dev.hyprdroid.launcher.data.ThemeCodec
import dev.hyprdroid.launcher.ui.theme.HyprPresets
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ThemePersistenceTest {
    @get:Rule val directory = TemporaryFolder()
    private val themeKey = stringPreferencesKey(ThemeCodec.KEY)

    private fun <T> withStore(legacyWorkspace: Boolean, block: suspend (DataStore<Preferences>) -> T): T = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            block(PreferenceDataStoreFactory.create(scope = scope, migrations = listOf(ShellV3Migration(legacyWorkspace)),
                produceFile = { directory.newFolder().resolve("shell.preferences_pb") }))
        } finally { scope.coroutineContext[Job]!!.cancelAndJoin() }
    }

    @Test fun freshInstallStartsWithMonolith() = withStore(legacyWorkspace = false) { store ->
        val theme = ShellRepository(store).settings.first().theme
        assertEquals(HyprPresets.MONOLITH, theme.tokens)
        assertTrue(theme.readable)
    }

    @Test fun existingInstallationsKeepTheLegacyLook() = runBlocking {
        val migrated = ShellV3Migration(true).migrate(emptyPreferences())
        assertEquals(null, migrated[themeKey])
        val fromV2 = ShellV3Migration(false).migrate(mutablePreferencesOf(intPreferencesKey("schema_version") to 2,
            stringSetPreferencesKey("favorites") to setOf("example.app/.Main")))
        assertEquals(null, fromV2[themeKey])
        withStore(legacyWorkspace = true) { store -> assertEquals(HyprPresets.MOCHA, ShellRepository(store).settings.first().theme.tokens) }
    }

    @Test fun saveKeepsPreviousThemeAndRestoreSwapsThem() = withStore(legacyWorkspace = true) { store ->
        val repository = ShellRepository(store)
        assertFalse(repository.settings.first().theme.hasPrevious)
        repository.setFavorite("example.app/.Main", true)
        repository.setTheme(HyprPresets.FORGE)
        val saved = repository.settings.first()
        assertEquals(HyprPresets.FORGE, saved.theme.tokens)
        assertTrue(saved.theme.hasPrevious)
        assertEquals(setOf("example.app/.Main"), saved.favorites)
        repository.restorePreviousTheme()
        assertEquals(HyprPresets.MOCHA, repository.settings.first().theme.tokens)
        repository.restorePreviousTheme()
        assertEquals(HyprPresets.FORGE, repository.settings.first().theme.tokens)
    }

    @Test fun unreadableThemeIsShownAsLegacyAndNeverOverwritten() = withStore(legacyWorkspace = true) { store ->
        val repository = ShellRepository(store)
        repository.settings.first()
        val future = """{"version":7,"from":"newer HyprDroid"}"""
        store.edit { it[themeKey] = future }
        val theme = repository.settings.first().theme
        assertFalse(theme.readable)
        assertEquals(HyprPresets.MOCHA, theme.tokens)
        try { repository.setTheme(HyprPresets.VELVET); fail("Unreadable theme must not be replaced") } catch (_: IOException) { }
        assertEquals(future, store.data.first()[themeKey])
    }

    @Test fun themeWallpaperIsOptInAndPickingAnImageTurnsItOff() = withStore(legacyWorkspace = false) { store ->
        val repository = ShellRepository(store)
        assertFalse("fresh installs keep their own wallpaper", repository.settings.first().themeWallpaper)
        repository.setTheme(HyprPresets.VELVET, useThemeWallpaper = true)
        assertTrue(repository.settings.first().themeWallpaper)
        repository.setWallpaper("content://example/kept")
        val after = repository.settings.first()
        assertFalse(after.themeWallpaper)
        assertEquals("content://example/kept", after.wallpaperUri)
        repository.setThemeWallpaper(true)
        assertEquals("the image stays stored for switching back", "content://example/kept", repository.settings.first().wallpaperUri)
    }
}
