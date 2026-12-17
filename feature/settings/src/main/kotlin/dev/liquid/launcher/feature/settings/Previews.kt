package dev.liquid.launcher.feature.settings

import androidx.compose.runtime.Composable

/**
 * Live previews shown at the top of a settings section. The home module draws them; the app
 * wires it up at start-up, so this module does not depend on the home module.
 */
object SettingsPreviews {
    /** Section ids that have a preview. */
    var sections: Set<String> = emptySet()
    var provider: (@Composable (sectionId: String) -> Unit)? = null

    /** W3 (0.10.0): the Theme lab, drawn by the home module (its controls are the home screen's). */
    var themeLab: (@Composable (onBack: () -> Unit) -> Unit)? = null

    /** 0.18.0 (D223): the Design Lab of the liquid redesign, drawn by the home module. */
    var designLab: (@Composable (tab: String?, onBack: () -> Unit) -> Unit)? = null

    /** 0.18.0: one moving tile of the Animations page (kind, option, speed, replay count, accent, ink, modifier). */
    var animationTile: (@Composable (kind: String, option: String, speed: Float, replay: Int, accent: androidx.compose.ui.graphics.Color, ink: androidx.compose.ui.graphics.Color, modifier: androidx.compose.ui.Modifier) -> Unit)? = null
}
