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

    /** 0.18.0: one moving tile of the Animations page (kind, option, speed, replay count, accent, ink, modifier). */
    var animationTile: (@Composable (kind: String, option: String, speed: Float, replay: Int, accent: androidx.compose.ui.graphics.Color, ink: androidx.compose.ui.graphics.Color, modifier: androidx.compose.ui.Modifier) -> Unit)? = null

    /** 0.21.0 (D244): a transition between two of the library's pictures: played over and over, or held where it looks best. */
    var transitionTile: (@Composable (style: String, playing: Boolean, modifier: androidx.compose.ui.Modifier) -> Unit)? = null

    /** 0.21.0 (D245): what an option of the Magic page does, moving ("sun", "tilt" or "charge"; its option; 0..1). */
    var magicTile: (@Composable (kind: String, option: String, amount: Float, modifier: androidx.compose.ui.Modifier) -> Unit)? = null
}
