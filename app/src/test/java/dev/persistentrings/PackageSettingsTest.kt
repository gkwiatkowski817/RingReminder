package dev.persistentrings

import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.Path.Companion.toPath
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PackageSettingsTest {
    @get:Rule val folder = TemporaryFolder()
    private val packagesKey = stringSetPreferencesKey("packages")

    private suspend fun withStore(block: suspend (androidx.datastore.core.DataStore<Preferences>) -> Unit) {
        val file = java.io.File(folder.root, "settings.preferences_pb")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val storage = OkioStorage(FileSystem.SYSTEM, PreferencesSerializer, producePath = { file.absolutePath.toPath() })
        try {
            block(PreferenceDataStoreFactory.create(storage = storage, scope = scope))
        } finally {
            scope.coroutineContext[Job]!!.cancelAndJoin()
        }
    }

    @Test fun freshInstallIsEmptyAndArbitraryPackagesSurviveReopen() = runTest {
        val selection = setOf("dev.example.calendar", "dev.example.headless")
        withStore { data ->
            val settings = SettingsStore(data)
            assertTrue(settings.settings.first().packages.isEmpty())
            assertFalse(settings.settings.first().faceDownOnly)
            settings.update { it.copy(packages = selection, faceDownOnly = true) }
        }
        withStore { data ->
            val settings = SettingsStore(data).settings.first()
            assertEquals(selection, settings.packages)
            assertTrue(settings.faceDownOnly)
        }
    }

    @Test fun upgradeFrom04xMigratesTimingsDefaultAndPerAppChoices() = runTest {
        withStore { it.edit { p ->
            p[packagesKey] = setOf("com.whatsapp", "org.signal")
            p[intPreferencesKey("blink_count")] = 2
            p[intPreferencesKey("blink_on_ms")] = 400
            p[intPreferencesKey("blink_gap_ms")] = 900
            p[intPreferencesKey("strobe_on_ms")] = 60
            p[booleanPreferencesKey("strobe_explicit_off")] = true
            p[stringPreferencesKey("steps_v1")] = "200:200,300:300"
            p[booleanPreferencesKey("steps_mirror")] = false
            p[stringPreferencesKey("pattern")] = "strobe"
            p[stringSetPreferencesKey("app_patterns_v1")] = setOf("com.whatsapp=steps", "org.signal=pulse")
            p[intPreferencesKey("interval")] = 45
        } }
        withStore { data ->
            val s = SettingsStore(data).settings.first()
            val blink = s.pattern("blink3")!!
            assertEquals(listOf(2, 400, 900), listOf(blink.blinkCount, blink.blinkOnMs, blink.blinkGapMs))
            assertEquals("Blink", blink.name)
            assertEquals(60, s.pattern("strobe")!!.strobeOnMs)
            assertTrue(s.pattern("strobe")!!.strobeExplicitOff)
            assertEquals(listOf(Step(200, 200), Step(300, 300)), s.pattern("ramp")!!.steps)
            assertEquals("strobe", s.eventDefaults[EventKind.MESSAGE])
            assertEquals("ramp", s.assignedId("com.whatsapp", EventKind.MESSAGE))
            assertEquals("blink3", s.assignedId("org.signal", EventKind.MESSAGE))
            assertEquals("strobe", s.eventDefaults[EventKind.INCOMING_CALL])
            assertEquals(45, s.intervalSeconds)
            assertEquals(setOf("com.whatsapp", "org.signal"), s.packages)
        }
    }

    @Test fun libraryAssignmentsThemeSurviveReopen() = runTest {
        withStore { data ->
            SettingsStore(data).update { s ->
                s.copy(patterns = s.patterns + PatternDef("p1", "Heartbeat", PatternType.STEPS, steps = listOf(Step(150, 150), Step(400, 1000))),
                    assignments = mapOf(("com.whatsapp" to EventKind.MESSAGE) to "p1", (PHONE_PKG to EventKind.INCOMING_CALL) to OFF_ID),
                    eventDefaults = s.eventDefaults + (EventKind.MISSED_CALL to "p1"), theme = ThemeMode.DARK, packages = setOf(PHONE_PKG))
            }
        }
        withStore { data ->
            val s = SettingsStore(data).settings.first()
            assertEquals("Heartbeat", s.pattern("p1")!!.name)
            assertEquals("p1", s.assignedId("com.whatsapp", EventKind.MESSAGE))
            assertNull(s.patternFor(PHONE_PKG, EventKind.INCOMING_CALL))
            assertEquals("p1", s.eventDefaults[EventKind.MISSED_CALL])
            assertEquals(ThemeMode.DARK, s.theme)
            assertEquals(setOf(PHONE_PKG), s.packages)
            // deleting a pattern drops dangling references on the next read
            SettingsStore(data).update { it.copy(patterns = it.patterns.filter { p -> p.id != "p1" }) }
            val after = SettingsStore(data).settings.first()
            assertEquals("blink3", after.assignedId("com.whatsapp", EventKind.MESSAGE))
            assertEquals("blinkfast", after.eventDefaults[EventKind.MISSED_CALL])
        }
    }
}
