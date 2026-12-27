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
import org.fractonica.clock.fleet.FleetDemo
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.Preferences
import org.fractonica.clock.model.Screen
import org.fractonica.clock.standby.BlinkClicks
import org.fractonica.clock.stories.StoryFrame
import org.fractonica.clock.stories.StoryStage
import org.fractonica.clock.stories.StoryStrip
import org.fractonica.instruments.ThisDevice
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
    // A pinned launch is silent.
    val clicks = app?.let { BlinkClicks(clock, scope) }
    val hands = CallHands(
        now = { callNow },
        ring = { tone ->
            app?.let(CallRinger::shared)?.run { if (tone != null) ring(tone, CallRinger.Who.Call) else stop(CallRinger.Who.Call) }
        },
        count = { shot -> if (shot != null) clicks?.click(shot, from = callNow) else clicks?.stop() },
        write = { film, node, progress ->
            journal.addStory(film.url, callMoment(film.start), clock, node, name = "reel", keepsPlain = true, progress = progress)
        },
        keepFilm = { film -> journal.addFilm(film.url, name = "reel") },
        keepPhotos = { photos -> journal.keep(photos) },
        // What standby filmed bears the device's name: nobody answered.
        keep = { entry -> journal.keep(entry, at = callNow, zone = timeZone, title = deviceName.takeIf { entry.outcome == CallOutcome.Standby }) },
        shelve = shelf::put,
        unshelve = shelf::clear,
    )
    val world = CallModel.World(
        now = { callNow },
        zone = { timeZone },
        hands = hands,
        makeCameras = { cameras ->
            val stage = StoryStage(StoryStrip(clock, theme, onClock = ::callMoment))
            PhoneCallCameras(stage, live, storyFilm, usesDevice = ringsItself, cameras = cameras ?: storyCameras)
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
        showSaver = saver::start,
        preview = { tone -> app?.let { CallRinger.shared(it).preview(tone) } },
        // The one its notification bears.
        emoji = { node -> if (app != null) RingingService.caller(node.id) else EmojiCatalog.random() },
        tellMissed = { node -> app?.takeIf { !node.isTest && !isWatched(it) }?.let { tellMissed(it, node) } },
    )
    val log = CallLog(context?.takeIf { keeps }?.getSharedPreferences(Preferences.NAME, Context.MODE_PRIVATE))
    return CallModel(clock, alarms, standby, log, ringsItself, world, scope)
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

/** In front, while a node calls, something is filmed or standby is on: no notification comes over it. */
val AppModel.keepsQuiet: Boolean get() = alarms.isInFront && (calls.session != null || live.isFilming || standby.isOn)

/** One of a person's devices writes the missed calls: the phone. */
private val AppModel.isPhone: Boolean get() = context != null && context.resources.configuration.smallestScreenWidthDp < 600

/** The calls' own time: the device's, or, on a launch pinned with `--call`, that of the next node's ring at the launch, or of its countdown. */
val AppModel.callNow: Instant get() = if (isTimeFrozen && pinnedStart == null) now else callMoment(Instant.now)

fun AppModel.callMoment(moment: Instant): Instant {
    val start = pinnedStart ?: return moment
    return StoryFrame.moment(start, after = moment.microseconds(since = launched) / 1_000_000.0)
}

private val AppModel.pinnedStart: Instant? get() = pinnedShot?.counts ?: pinnedCall?.rings

/** Rings the call a launch is pinned to (`--call ring`), or counts down to the capture it is pinned to (`--call count`), once. */
fun AppModel.openPinnedCall() {
    if (hasOpenedPinnedCall) return
    hasOpenedPinnedCall = true
    val shot = pinnedShot
    if (shot != null) calls.open(shot) else pinnedCall?.let { calls.open(it, CallSession.Start.Ringing) }
}

/**
 * What this device is called: by its hub, or by itself. A pinned launch has a made-up name, so that no picture of it carries a
 * person's.
 */
val AppModel.deviceName: String get() = fleet.standing?.alias ?: if (keepsCalls) ThisDevice.name else FleetDemo.thisDevice
