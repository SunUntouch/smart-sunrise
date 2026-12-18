package de.sununtouch.smartsunrise.ui.screenshot

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.domain.ScreenLight
import de.sununtouch.smartsunrise.domain.SunriseEffect
import de.sununtouch.smartsunrise.ui.common.AppNavigationBar
import de.sununtouch.smartsunrise.ui.common.AppNavigationRail
import de.sununtouch.smartsunrise.ui.common.NavigationEntry
import de.sununtouch.smartsunrise.ui.common.Sky
import de.sununtouch.smartsunrise.ui.common.isNavigationRail
import de.sununtouch.smartsunrise.ui.theme.AppDimens
import de.sununtouch.smartsunrise.ui.theme.AppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The building blocks of the design base (#52) in the screenshot matrix: navigation with the type roles, and the sky. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DesignBaseScreenshotTest(variant: ScreenshotVariant) {

    @get:Rule
    val rule = ScreenshotRule(variant, locale = "de")

    @Test
    fun navigation() {
        rule.capture("navigation") {
            Frame { TypeSamples() }
        }
    }

    @Test
    fun sky() {
        rule.capture("sky", settleMillis = 1500) {
            val skies = listOf(
                "Sonne" to ScreenLight(),
                "Plasma" to ScreenLight(startColor = 0xFFFF9A3C.toInt(), endColor = 0xFFFFE7A8.toInt(), effect = SunriseEffect.PLASMA),
                "Fraktal" to ScreenLight(startColor = 0xFFB8368F.toInt(), endColor = 0xFF5FA0FF.toInt(), effect = SunriseEffect.MANDELBROT),
                "App-Farbe" to null,
            )
            val cell: @Composable (String, ScreenLight?, Modifier) -> Unit = { name, light, modifier ->
                Sky(light, modifier, seed = 7, sunTop = 24.dp, animated = false) {
                    Column(Modifier.padding(16.dp)) {
                        Text(name, style = AppTheme.type.titleLarge)
                        Text("06:30", style = AppTheme.type.timeLarge)
                    }
                }
            }
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                if (isNavigationRail()) {
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        skies.forEach { (name, light) -> cell(name, light, Modifier.weight(1f).fillMaxHeight()) }
                    }
                } else {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        skies.forEach { (name, light) -> cell(name, light, Modifier.weight(1f).fillMaxWidth()) }
                    }
                }
            }
        }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants() = ScreenshotVariant.matrix()
    }
}

/** The frame of the app: a bar below on a phone, a rail with the new alarm button from 600 dp on. */
@Composable
private fun Frame(content: @Composable ColumnScope.() -> Unit) {
    val entries = listOf(
        NavigationEntry(stringResource(R.string.nav_alarms), R.drawable.ic_alarm, R.drawable.ic_alarm_filled, R.drawable.ic_alarm_filled_detail, true) {},
        NavigationEntry(stringResource(R.string.nav_world_clock), R.drawable.ic_world, R.drawable.ic_world_filled, R.drawable.ic_world_filled_detail, false) {},
        NavigationEntry(stringResource(R.string.nav_stopwatch), R.drawable.ic_stopwatch, R.drawable.ic_stopwatch_filled, R.drawable.ic_stopwatch_filled_detail, false) {},
        NavigationEntry(stringResource(R.string.nav_timer), R.drawable.ic_timer, R.drawable.ic_timer_filled, null, false) {},
    )
    val rail = isNavigationRail()
    Row(Modifier.fillMaxSize()) {
        if (rail) {
            AppNavigationRail(entries, header = {
                FloatingActionButton(onClick = {}, shape = AppTheme.shapes.fab) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = null)
                }
            })
        }
        Scaffold(Modifier.weight(1f), bottomBar = { if (!rail) AppNavigationBar(entries) }) { padding ->
            Sky(ScreenLight(), Modifier.fillMaxSize().padding(padding), sunTop = 24.dp, animated = false) {
                Column(
                    Modifier.widthIn(max = AppDimens.maxContentWidth).padding(AppDimens.screenMargin),
                    content = content,
                )
            }
        }
    }
}

@Composable
private fun TypeSamples() {
    val type = AppTheme.type
    Text("Smart Sunrise", style = type.titleLarge)
    Text("06:30", style = type.timeLarge)
    Text("Arbeit", style = type.titleMedium)
    Text("Sonnenaufgang 30 Min. vorher", style = type.body)
    Text("Empfohlen sind 5 bis 10 Minuten.", style = type.bodySmall)
    Text("06:30 (Karte)", style = type.timeCard)
    Text("Beheben", style = type.label)
}
