package org.fractonica.instruments

/**
 * The brightness of the glass while something lies on it for the hub, and the person's own again after it
 * (docs/design/screen-s1.md, S11).
 *
 * [write] takes how bright, up to 1, or `null`: as the person has it. A window's own brightness lies over the system's for
 * as long as the window is there, so the person's need not be read, and is back also when the app ends in the middle.
 */
internal class ScreenLight(private val write: (Double?) -> Unit) {
    private var given: Double? = null

    /** So bright, up to 1, or (`null`) as the person has it. */
    fun set(brightness: Double?) {
        if (brightness == given) return
        given = brightness
        write(brightness)
    }

    companion object {
        /** Changes nothing. */
        val none get() = ScreenLight {}
    }
}
