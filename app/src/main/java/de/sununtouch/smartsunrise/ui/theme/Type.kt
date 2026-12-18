package de.sununtouch.smartsunrise.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sununtouch.smartsunrise.domain.TypeGrowth

/**
 * The eight text roles of the app (design base B3), in the system font. Screens take their text styles from here
 * instead of fixed font sizes, through `AppTheme.type`.
 *
 * Large times and titles grow less than the font size of the system, see [TypeGrowth], and never more than the system
 * itself would let them grow (Android 14 and later scale large text less on their own). Their sizes are computed for
 * the current font scale, so they are already final and must not be scaled again.
 *
 * Only the titles and the running text go into the slots of Material. The time roles do not, as screens with fixed
 * room for digits (stopwatch, timer, time picker) use the display slots; they take `AppTheme.type.time*` explicitly.
 *
 * @property timeLarge 64 sp, light: the hero of the overview and the alarm screen.
 * @property timeEditor 56 sp, light: the time in the editor.
 * @property timeCard 40 sp, light: the time on an alarm card and in short lists.
 * @property titleLarge 22 sp, regular: top bars and empty states.
 * @property titleMedium 16 sp, medium: card titles and sections.
 * @property body 14 sp: additional lines.
 * @property bodySmall 12 sp: hints.
 * @property label 14 sp, medium: buttons.
 * @property labelLimited 14 sp, medium, at most 130 %: buttons that share a row of fixed width, such as in a dialog.
 * @property navigationLabel 12 sp, medium, at most 130 %: labels of the navigation bar and rail, and other labels in
 * a fixed width such as the weekday group. Not one of the eight roles, but derived the same way.
 */
@Immutable
data class TypeRoles(
    val timeLarge: TextStyle,
    val timeEditor: TextStyle,
    val timeCard: TextStyle,
    val titleLarge: TextStyle,
    val titleMedium: TextStyle,
    val body: TextStyle,
    val bodySmall: TextStyle,
    val label: TextStyle,
    val labelLimited: TextStyle,
    val navigationLabel: TextStyle,
) {
    /**
     * The roles placed into the slots of Material, so that its components use them as well. The display slots keep the
     * Material defaults, see the class description.
     */
    fun toTypography(base: Typography = Typography()): Typography = base.copy(
        titleLarge = titleLarge,
        titleMedium = titleMedium,
        bodyMedium = body,
        bodySmall = bodySmall,
        labelLarge = label,
    )

    companion object {
        /** The roles for the font scale of [density]. */
        fun create(density: Density): TypeRoles {
            val fontScale = density.fontScale

            // A size that grows by the share of the growth instead of the system scale, in dp and converted back to
            // sp, so that the system does not scale it again. It never exceeds what the system gives the base size.
            fun limited(baseSp: Float, factor: Float): TextUnit = with(density) {
                minOf((baseSp * factor).dp, baseSp.sp.toDp()).toSp()
            }

            fun grown(baseSp: Float, growth: TypeGrowth): TextUnit = limited(baseSp, growth.factor(fontScale))

            fun capped(baseSp: Float): TextUnit = limited(baseSp, TypeGrowth.cappedFactor(fontScale))

            fun style(
                size: TextUnit,
                lineHeight: Float,
                weight: FontWeight,
                letterSpacing: TextUnit = 0.sp,
            ) = TextStyle(
                fontSize = size,
                // In sp rather than em, as screens convert line heights into dp to reserve room.
                lineHeight = size * lineHeight,
                fontWeight = weight,
                letterSpacing = letterSpacing,
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
            )

            val timeLarge = grown(64f, TypeGrowth.TIME)
            return TypeRoles(
                timeLarge = style(timeLarge, 1.02f, FontWeight.Light, letterSpacing = timeLarge * TIME_LARGE_TRACKING),
                timeEditor = style(grown(56f, TypeGrowth.TIME), 1.05f, FontWeight.Light),
                timeCard = style(grown(40f, TypeGrowth.TIME), 1.05f, FontWeight.Light),
                titleLarge = style(grown(22f, TypeGrowth.TITLE), 1.25f, FontWeight.Normal),
                // Full growth stays in plain sp, so that it follows the system exactly as the text of other apps does.
                titleMedium = style(16.sp, 1.3f, FontWeight.Medium),
                body = style(14.sp, 1.3f, FontWeight.Normal),
                bodySmall = style(12.sp, 1.3f, FontWeight.Normal),
                label = style(14.sp, 1.2f, FontWeight.Medium),
                labelLimited = style(capped(14f), 1.2f, FontWeight.Medium),
                navigationLabel = style(capped(12f), 1.2f, FontWeight.Medium),
            )
        }

        /** -0.5 sp at 64 sp, as in the draft. */
        private const val TIME_LARGE_TRACKING = -0.5f / 64f
    }
}
