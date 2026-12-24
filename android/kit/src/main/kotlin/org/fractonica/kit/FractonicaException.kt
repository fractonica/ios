package org.fractonica.kit

import java.util.concurrent.CancellationException

/**
 * Why a core call did not answer. Mirrors `frc_status_t` one to one.
 *
 * The one the app meets in normal use is [OutOfRange]: the clock is defined on the catalogue only and never extrapolates
 * (SPEC §2.2). Catch it and show the out-of-catalogue state (design/README.md, ruling 7).
 */
sealed class FractonicaException(
    /** The `frc_status_t` value this error stands for. */
    val statusCode: Int,
    message: String,
) : Exception(message) {
    /** `FRC_ERR_RANGE`: the instant, cycle, sync or date is outside the catalogue. */
    class OutOfRange : FractonicaException(-1, "outside the catalogue (FRC_ERR_RANGE)")

    /**
     * `FRC_ERR_ARG`: an argument the core refuses (a level above the clock's deepest, a stroke count outside 1...5, a date
     * field outside its range).
     */
    class InvalidArgument : FractonicaException(-2, "invalid argument (FRC_ERR_ARG)")

    /** `FRC_ERR_OVERFLOW`: the exact result does not fit the return type. */
    class Overflow : FractonicaException(-3, "the exact result does not fit (FRC_ERR_OVERFLOW)")

    /** `FRC_ERR_BUFFER`: a text buffer was too small. The glue sizes its own, so this reaching a caller is a bug in the kit. */
    class BufferTooSmall : FractonicaException(-4, "text buffer too small (FRC_ERR_BUFFER)")

    /** `FRC_ERR_PARSE`: the text is not a date or stamp. */
    class Unparsable : FractonicaException(-5, "not a date or stamp (FRC_ERR_PARSE)")

    /** `FRC_ERR_REFUSED`: a device cannot make this rung (SPEC §16.4). */
    class Refused : FractonicaException(-6, "a device cannot make this rung (FRC_ERR_REFUSED)")

    /** A status this version of the kit does not know (a newer core). */
    class Unknown(code: Int) : FractonicaException(code, "unknown status $code")

    companion object {
        /** The error of a negative `frc_status_t` or of a negative text length. */
        fun of(code: Int): FractonicaException = when (code) {
            -1 -> OutOfRange()
            -2 -> InvalidArgument()
            -3 -> Overflow()
            -4 -> BufferTooSmall()
            -5 -> Unparsable()
            -6 -> Refused()
            else -> Unknown(code)
        }
    }
}

/**
 * What [block] gives, or `null` when it throws: Swift's `try?`. A cancellation is no failure and goes on up, so this is safe
 * around suspending calls too.
 */
inline fun <T> attempt(block: () -> T): T? = try {
    block()
} catch (cancellation: CancellationException) {
    throw cancellation
} catch (_: Exception) {
    null
}
