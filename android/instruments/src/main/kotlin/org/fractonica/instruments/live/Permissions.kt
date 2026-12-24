package org.fractonica.instruments

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultCaller
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.edit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What the system asks the person about before an app may use it. */
enum class Permission(internal val names: List<String>) {
    Camera(listOf(Manifest.permission.CAMERA)),
    Microphone(listOf(Manifest.permission.RECORD_AUDIO)),

    /** Where the phone is. The person may give a rough place only, and that is a yes as well. */
    Place(listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)),

    /** Before Android 13 nobody is asked. */
    @SuppressLint("InlinedApi")
    Notifications(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList()),
}

/** What the person allowed the app, and the way to ask them. On the main thread. */
interface Permissions {
    fun isAllowed(permission: Permission): Boolean

    /** Whether the person was asked for it, whatever they said. */
    fun wasAsked(permission: Permission): Boolean

    /** The system asks no more: only its settings change that ([settings]). */
    fun isRefusedForGood(permission: Permission): Boolean

    /** Asks the person, if they have not allowed it, and answers whether it is allowed now. */
    suspend fun ask(permission: Permission): Boolean

    companion object {
        /**
         * The app's own, from the first activity on that made one ([ActivityPermissions]); `null` where nobody can be asked: then
         * nothing is allowed.
         */
        var shared: Permissions? = null

        /** Opens the app's page in the system's settings, where a refusal is taken back: "Permissions" is on it. */
        fun settings(context: Context): Intent =
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

/**
 * Asks through an activity. Each activity that may ask makes one in its `onCreate`, before it starts, and it is
 * [Permissions.shared] from then on:
 *
 *     override fun onCreate(savedInstanceState: Bundle?) {
 *         super.onCreate(savedInstanceState)
 *         ActivityPermissions(this)
 *
 * A question outlives the activity: turned on its side while the system's window is up, the next one gets the answer.
 */
class ActivityPermissions private constructor(private val activity: Activity, caller: ActivityResultCaller) : Permissions {
    constructor(activity: ComponentActivity) : this(activity, activity)

    private val launcher = caller.registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answered() }
    private val kept: SharedPreferences = activity.applicationContext.getSharedPreferences("permissions", Context.MODE_PRIVATE)

    init { Permissions.shared = this }

    override fun isAllowed(permission: Permission): Boolean =
        permission.names.isEmpty() || permission.names.any { activity.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    override fun wasAsked(permission: Permission): Boolean = kept.getBoolean("asked ${permission.name}", false)

    /**
     * The system does not say it outright. It says whether a reason should be given ([wantsReason]): not before the first
     * question, yes after a refusal, not again once it is final. A window that was only put away leaves it at "not yet".
     */
    override fun isRefusedForGood(permission: Permission): Boolean =
        !isAllowed(permission) && kept.getBoolean("refused ${permission.name}", false) && !wantsReason(permission)

    private fun wantsReason(permission: Permission) = permission.names.any(activity::shouldShowRequestPermissionRationale)

    override suspend fun ask(permission: Permission): Boolean = oneAtATime.withLock {
        // The one that is there now: whoever asks may have waited for the person's answer to another question.
        val asker = Permissions.shared as? ActivityPermissions ?: this
        if (asker.isAllowed(permission)) return@withLock true
        note(permission)
        val answer = CompletableDeferred<Unit>()
        waiting = answer
        try {
            asker.launcher.launch(permission.names.toTypedArray())
            answer.await()
        } finally {
            waiting = null
        }
        note(permission)
        isAllowed(permission)
    }

    private fun note(permission: Permission) = kept.edit {
        putBoolean("asked ${permission.name}", true)
        val now = Permissions.shared as? ActivityPermissions ?: this@ActivityPermissions
        if (now.wantsReason(permission)) putBoolean("refused ${permission.name}", true)
        if (now.isAllowed(permission)) putBoolean("refused ${permission.name}", false)
    }

    private companion object {
        /** The system takes one question at a time. */
        val oneAtATime = Mutex()

        /** Who waits for the person's answer. */
        var waiting: CompletableDeferred<Unit>? = null

        fun answered() {
            waiting?.complete(Unit)
        }
    }
}
