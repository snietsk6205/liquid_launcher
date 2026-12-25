package dev.liquid.launcher.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import dev.liquid.launcher.core.designsystem.LauncherIcons
import dev.liquid.launcher.core.settings.LauncherSettings
import dev.liquid.launcher.core.settings.SettingsEntry
import dev.liquid.launcher.core.settings.SettingsStore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 0.21.0 (D244): the pieces of the new Settings, compared with the saved pictures; the home screen in them is a stand-in. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h1000dp-xxhdpi", application = android.app.Application::class)
class SettingsPictureTest {
    @get:Rule
    val rule = createComposeRule()

    private fun picture(name: String, dark: Boolean, content: @Composable () -> Unit) {
        rule.setContent {
            MaterialTheme(if (dark) darkColorScheme(primary = Color(0xFFB9C6F5), onPrimary = Color(0xFF1C2B5A)) else lightColorScheme(primary = Color(0xFF3F55A8))) {
                Surface(Modifier.fillMaxWidth()) { content() }
            }
        }
        rule.mainClock.advanceTimeBy(2_000)
        rule.onRoot().captureRoboImage(
            "src/test/pictures/$name.png",
            RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01f), recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)),
        )
    }

    @Composable
    private fun Main(remixed: String?) {
        val store = SettingsStore.inMemory()
        Column(Modifier.padding(vertical = 12.dp)) {
            HomeHero(
                remixed ?: "Nice liquid", "Inkwell drop between wallpapers, liquid motion", remixed,
                listOf(
                    HeroLink("Theme lab", LauncherIcons.Palette, entryAccent(SettingsEntry.LOOK)) {},
                    HeroLink("Wallpaper", LauncherIcons.Image, entryAccent(SettingsEntry.WALLPAPER)) {},
                    HeroLink("Transitions", LauncherIcons.Layers, entryAccent(SettingsEntry.HOME)) {},
                    HeroLink("Magic", LauncherIcons.Sparkle, entryAccent(SettingsEntry.MOTION)) {},
                ),
                {}, {}, {}, {},
            ) { Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1B2A6B), Color(0xFF7C4DFF), Color(0xFFFF8A80))))) }
            StatusLine(true, "Redirect is active", "61 of 61") {}
            SectionHeader("Changed last")
            RecentChips(listOf(LauncherSettings.WallpaperTransition, LauncherSettings.PillWidth, LauncherSettings.GlassSwell).map { Triple(it.title, LauncherIcons.Tune, entryAccent(SettingsEntry.LOOK)) }) {}
            SectionHeader("Everything")
            EntryTiles({ entryNow(it, store, "0.21.0") }) {}
        }
    }

    @Test fun mainDark() = picture("settings-main-dark", true) { Main(null) }
    @Test fun mainLight() = picture("settings-main-light", false) { Main("Ocean") }

    @Test
    fun choices() = picture("settings-choices", true) {
        Column(Modifier.padding(top = 20.dp)) { ChoiceList(LauncherSettings.MagicUnlock, "domino", entryAccent(SettingsEntry.MOTION)) {} }
    }

    @Test
    fun rows() = picture("settings-rows", true) {
        val store = SettingsStore.inMemory().apply { set(LauncherSettings.MagicSun, true) }
        Column(Modifier.padding(vertical = 12.dp)) {
            for ((topic, options) in dev.liquid.launcher.core.settings.SettingsMap.run { grouped(surface("magic")!!, settingsOf(surface("magic")!!)) }) {
                if (topic != null) SectionHeader(topic)
                GroupCards { options.forEach { SettingRow(it, store) } }
            }
        }
        Box(Modifier.height(1.dp))
    }
}
