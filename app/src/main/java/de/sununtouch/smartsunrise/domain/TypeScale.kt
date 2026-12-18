package de.sununtouch.smartsunrise.domain

/**
 * How much the text roles of the app grow with the font size of the system (design base B3). Large times would push
 * everything else off the screen at 200 %, so they grow only a part of what the system asks for, titles a bit more,
 * and running text fully.
 */
enum class TypeGrowth(val share: Float) {
    /** Large times such as 06:30 grow by 30 % of the extra size: at 200 % they are 1.3 times as large. */
    TIME(0.3f),

    /** Titles grow by 70 % of the extra size: at 200 % they are 1.7 times as large. */
    TITLE(0.7f),

    /** Running text follows the system fully. */
    FULL(1f),
    ;

    /**
     * The factor for the base size at the system [fontScale]. Font scales below 1 shrink every role fully, as small
     * text needs no protection.
     */
    fun factor(fontScale: Float): Float =
        if (fontScale <= 1f) fontScale else 1f + (fontScale - 1f) * share

    companion object {
        /** The largest factor for labels of the navigation and other places with a fixed width (130 %). */
        const val LABEL_CAP = 1.3f

        /** The factor for a label at the system [fontScale], which grows fully up to [LABEL_CAP] and stops there. */
        fun cappedFactor(fontScale: Float, cap: Float = LABEL_CAP): Float = fontScale.coerceAtMost(cap)
    }
}
