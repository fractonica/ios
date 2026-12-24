package org.fractonica.instruments

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch

/**
 * The moment an app has when it leaves the screen. Android gives it without being asked: the process goes on for some
 * seconds before the system halts it. Work done in it must be short, and must not end with whatever began it.
 */
object BackgroundTime {
    /** Does [work] now, on [scope]'s thread, and to its end also when the scope is cancelled meanwhile. */
    fun use(scope: CoroutineScope, work: suspend () -> Unit) {
        scope.launch(NonCancellable, CoroutineStart.UNDISPATCHED) { work() }
    }
}
