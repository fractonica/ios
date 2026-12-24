package org.fractonica.clock.calls

import android.app.KeyguardManager
import android.content.Context
import kotlinx.coroutines.delay
import org.fractonica.clock.alarms.AlarmModel
import org.fractonica.clock.alarms.HelionNode
import org.fractonica.clock.alarms.NodePress
import org.fractonica.clock.alarms.Notices
import org.fractonica.clock.alarms.RingingService
import org.fractonica.clock.alarms.WaitingAlarm
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.Preferences
import org.fractonica.clock.model.Screen
import org.fractonica.clock.stories.StoryFrame
import org.fractonica.clock.stories.StoryStage
import org.fractonica.clock.stories.StoryStrip
import org.fractonica.kit.Instant
import kotlin.time.Duration.Companion.seconds

/**
 * What the calls are given of the app (`CallModel.World`).
 *
 * @param ringsItself not on a pinned launch, which never rings, keeps nothing and opens no camera of the phone's.
 */
fun AppModel.makeCalls(keeps: Boolean, ringsItself: Boolean): CallModel {
    val app = context.takeIf { ringsItself }
    // In the journal's folder, where it has one.
    val shelf = CallShelf(journal.home?.resolve("calls"))
    val hands = CallHands(
        now = { callNow },
        ring = { tone ->
            app?.let(CallRinger::shared)?.run { if (tone != null) ring(tone, CallRinger.Who.Call) else stop(CallRinger.Who.Call) }
        },
        write = { film, node, progress ->
            journal.addStory(film.url, callMoment(film.start), clock, node, name = "reel", keepsPlain = true, progress = progress)
        },
        keepFilm = { film -> journal.addFilm(film.url, name = "reel") },
        keepPhotos = { photos -> journal.keep(photos) },
        keep = { entry -> journal.keep(entry, at = callNow, zone = timeZone) },
        shelve = shelf::put,
        unshelve = shelf::clear,
    )
    val world = CallModel.World(
        now = { callNow },
        zone = { timeZone },
        hands = hands,
        makeCameras = {
            val stage = StoryStage(StoryStrip(clock, theme, onClock = ::callMoment))
            PhoneCallCameras(stage, live, storyFilm, usesDevice = ringsItself, cameras = storyCameras)
        },
        isBusy = { live.isFilming },
        captured = { start ->
            // Another device may have taken the call: its entry comes with the hub's.
            delay(2.seconds)
            journal.settled(within = 20.0)
            journal.captured(since = start)
        },
        unwritten = { if (ringsItself) shelf.waiting(clock) else emptyList() },
        stays = { call -> app?.let { RingingService.hold(it, call?.let(::left)) } },
        writesMissed = isPhone,
        showJournal = { screen = Screen.Journal },
        preview = { tone -> app?.let { CallRinger.shared(it).preview(tone) } },
        // The one its notification bears.
        emoji = { node -> if (app != null) RingingService.caller(node.id) else EmojiCatalog.random() },
        tellMissed = { node -> app?.takeIf { !node.isTest && !isWatched(it) }?.let { tellMissed(it, node) } },
    )
    val log = CallLog(context?.takeIf { keeps }?.getSharedPreferences(Preferences.NAME, Context.MODE_PRIVATE))
    return CallModel(clock, alarms, log, ringsItself, world, scope)
}

/** What goes on without the screen: it rings on, or what was filmed is written. */
private fun left(call: CallSession): RingingService.Left = if (call.phase == CallSession.Phase.Ringing) {
    val rings = call.node.rings
    RingingService.Left.Rings(WaitingAlarm(AlarmModel.alarm(call.node, now = rings, tone = call.node.tone), rings.microseconds / 1000))
} else {
    RingingService.Left.Goes(call.node.title)
}

/** Whether the person has the app before them, and saw the call ring out. */
private fun AppModel.isWatched(context: Context) = alarms.isInFront && !context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

private fun tellMissed(context: Context, node: HelionNode) =
    Notices.missed(context, node.title, node.what, node.stamp, NodePress(node.instant.microseconds, node.kind, NodePress.Act.Open))

/** One of a person's devices writes the missed calls: the phone. */
private val AppModel.isPhone: Boolean get() = context != null && context.resources.configuration.smallestScreenWidthDp < 600

/** The calls' own time: the device's, or, on a launch pinned with `--call ring`, that of the next node's ring at the launch. */
val AppModel.callNow: Instant get() = if (isTimeFrozen && pinnedCall == null) now else callMoment(Instant.now)

fun AppModel.callMoment(moment: Instant): Instant {
    val call = pinnedCall ?: return moment
    return StoryFrame.moment(call.rings, after = moment.microseconds(since = launched) / 1_000_000.0)
}

/** Rings the call a launch is pinned to (`--call ring`), once. */
fun AppModel.openPinnedCall() {
    val call = pinnedCall?.takeUnless { hasOpenedPinnedCall } ?: return
    hasOpenedPinnedCall = true
    calls.open(call, CallSession.Start.Ringing)
}
