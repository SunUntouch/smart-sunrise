package de.sununtouch.smartsunrise.ui.clock

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performScrollToNode
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.domain.WorldClockLayout
import de.sununtouch.smartsunrise.ui.theme.SmartSunriseTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The rows below the map have no overflow button, so a screen reader has to find their actions on the row itself
 * (smart-sunrise#64).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h891dp")
class MapRowActionsTest {

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + Job())

    @After
    fun tearDown() {
        // Waits for the work in the scope to end, so that none of it fails on the files the test leaves behind (smart-sunrise#77).
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
    }

    @Test
    fun `a row offers its actions and its menu to a screen reader`() {
        val repository = SettingsRepository(
            PreferenceDataStoreFactory.create(scope = scope) {
                folder.newFile("settings.preferences_pb").also { it.delete() }
            },
        )
        runBlocking {
            repository.setWorldClocks(listOf("Asia/Tokyo"))
            repository.setWorldClockLayout(WorldClockLayout.MAP)
        }
        compose.setContent { SmartSunriseTheme(darkTheme = true) { WorldClockScreen(repository, onOpenSettings = {}) } }

        val row = SemanticsMatcher("has custom actions") { it.config.getOrNull(SemanticsActions.CustomActions).orEmpty().size > 1 }
        compose.waitUntil(WAIT_MILLIS) { compose.onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(row)
        val config = compose.onNode(row).fetchSemanticsNode().config
        assertEquals(listOf("Choose a color", "Remove"), config[SemanticsActions.CustomActions].map { it.label })
        assertNotNull("The menu opens with a long click", config.getOrNull(SemanticsActions.OnLongClick))
    }

    private companion object {
        const val WAIT_MILLIS = 5_000L
    }
}
