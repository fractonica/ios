package org.fractonica.instruments

import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.MutableContextWrapper
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.ProfileStore
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebStorageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.fractonica.link.Tick
import org.fractonica.link.attempt
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.get
import org.fractonica.link.records.jsonOf
import org.fractonica.node.NodeShow
import org.fractonica.node.NodeShowed

/**
 * The hub's page in a web view (docs/design/screen-s1.md, S8): that page, and nothing but it.
 *
 * It draws what this screen shows, and a page of somebody's own may lie in a frame inside it. A message counts only from the
 * main frame, and only while the hub's page is in it.
 *
 * [keeps]: whether the page has again what it showed when the app is started anew.
 */
internal class HubPage(private val keeps: Boolean, private val scope: CoroutineScope) : ScreenPage {
    override var onEvent: ((ScreenEvent) -> Unit)? = null
    override val lack: String? get() = HubPage.lack

    /** Where the page is put; it stays while the pages in it, and the places it is shown in, come and go. */
    private var stand: Stand? = null
    var view: WebView? = null
        private set
    private var address: Uri? = null

    /** Whether the page said that it can be told what to show. */
    private var isReady = false
    private var awaited: CompletableDeferred<Boolean>? = null
    private var patience: Job? = null
    private var isHushed = false
    private var glow: Double? = null

    /** What the page was asked and has not answered. */
    private val asked = HashMap<Int, CompletableDeferred<JSONValue?>>()
    private var questions = 0

    /** The names the page gave as numbers. */
    private val numbers = HashSet<String>()

    /** When a finger was last on it. */
    private var touched: Tick? = null
    private val files = AnswerFiles(scope)

    /** Opens one of the system's own screens for the page's file fields; `null` while the page is shown nowhere. */
    var opens: ((Intent) -> Unit)? by files::opens

    /** What was opened for one ended. */
    fun ended(code: Int, answer: Intent?) = files.ended(code, answer)

    // Its life

    override suspend fun load(address: String): Boolean {
        drop()
        val context = ThisDevice.context
        // A test has no Android, and so no page.
        if (context == null || lack != null) return false
        val awaited = CompletableDeferred<Boolean>()
        this.awaited = awaited
        this.address = Uri.parse(address)
        if (!keeps) erase()
        val view = make(stand(context), origin = originOf(Uri.parse(address)))
        this.view = view
        patience = scope.launch {
            delay(HubPage.patience.seconds)
            settle(false)
        }
        view.loadUrl(address)
        return awaited.await()
    }

    override fun drop() {
        settle(false)
        isReady = false
        asked.values.toList().forEach { it.complete(null) }
        files.drop()
        val view = view ?: return
        this.view = null
        (view.parent as? ViewGroup)?.removeView(view)
        // The page may be in the middle of telling something, or of loading: that ends with it. `stopLoading` before it made the
        // web view (133) abort now and then, and the app with it.
        Handler(Looper.getMainLooper()).post(view::destroy)
        if (!keeps) erase()
    }

    override fun erase() {
        val context = ThisDevice.context ?: return
        if (lack != null) return
        val profile = profile
        val storage = profile?.webStorage ?: WebStorage.getInstance()
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA)) return WebStorageCompat.deleteBrowsingData(storage) {}
        storage.deleteAllData()
        (profile?.cookieManager ?: CookieManager.getInstance()).removeAllCookies(null)
        if (profile == null) WebView(context).run {
            clearCache(true)
            destroy()
        }
    }

    /** Where what a page keeps is of no worth, it is kept apart from what the real one has here. */
    private val profile get() = if (keeps || !WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) null else {
        ProfileStore.getInstance().getOrCreateProfile("fleeting")
    }

    /** The load is over, one way or the other. */
    private fun settle(isThere: Boolean) {
        patience?.cancel()
        patience = null
        val awaited = awaited ?: return
        this.awaited = null
        isReady = isThere
        awaited.complete(isThere)
    }

    /** The page that was there is there no more. */
    private fun went() {
        if (view == null) return
        val wasReady = isReady
        drop()
        if (wasReady) onEvent?.invoke(ScreenEvent.Gone)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun make(stand: Stand, origin: String): WebView {
        val view = WebView(stand.context)
        profile?.let { WebViewCompat.setProfile(view, it.name) }
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            // What the hub sends plays: nobody is there to press.
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            setSupportZoom(false)
            // The page's own sizes, as the rest of the app has its own.
            textZoom = 100
            javaScriptCanOpenWindowsAutomatically = false
            // With it each new window is asked for, and none is given: without it, it would open in the place of the page.
            setSupportMultipleWindows(true)
            allowFileAccess = false
            allowContentAccess = false
            setGeolocationEnabled(false)
        }
        // The app's own ground shows until the page has drawn itself.
        view.setBackgroundColor(Color.TRANSPARENT)
        view.overScrollMode = View.OVER_SCROLL_NEVER
        view.isVerticalScrollBarEnabled = false
        view.isHorizontalScrollBarEnabled = false
        if (Build.VERSION.SDK_INT >= 26) view.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        // Nothing to copy, save, drag or open under a long press; a text, and a field for one, are the page's.
        view.setOnLongClickListener { view.hitTestResult.type !in listOf(WebView.HitTestResult.UNKNOWN_TYPE, WebView.HitTestResult.EDIT_TEXT_TYPE) }
        view.webViewClient = Client()
        view.webChromeClient = Chrome()
        val hub = setOf(origin)
        WebViewCompat.addWebMessageListener(view, PORT, hub) { from, message, _, isMainFrame, _ -> if (isMainFrame) took(from, message) }
        WebViewCompat.addDocumentStartJavaScript(view, DOOR, hub)
        stand.addView(view, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        return view
    }

    // Where it is shown

    /** The page outlives the places it is shown in: it is moved, not made anew. */
    fun show(place: ViewGroup) {
        val stand = stand(place.context)
        if (stand.parent === place) return
        (stand.parent as? ViewGroup)?.removeView(stand)
        // A list to choose from, or a date, opens a window over the activity's.
        stand.wrapper.baseContext = place.context
        place.addView(stand, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        shine(glow)
    }

    fun leave(place: ViewGroup) {
        val stand = stand ?: return
        if (stand.parent !== place) return
        stand.window?.let { shine(null, it) }
        place.removeView(stand)
        stand.wrapper.baseContext = place.context.applicationContext
    }

    private fun stand(context: Context) = stand ?: Stand(MutableContextWrapper(context)).also { stand = it }

    @SuppressLint("ViewConstructor")
    private inner class Stand(val wrapper: MutableContextWrapper) : FrameLayout(wrapper) {
        val window get() = wrapper.activity?.window

        /** Sees that a finger comes down, and takes nothing from the page. */
        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            // A press is often let go before the page asks: that counts as well.
            if (event.actionMasked == MotionEvent.ACTION_DOWN) touched = Tick.now
            return super.dispatchTouchEvent(event)
        }

        /** The app keeps the page out of the edges and off the keyboard. The page would do it a second time. */
        override fun dispatchApplyWindowInsets(insets: WindowInsets): WindowInsets {
            super.dispatchApplyWindowInsets(WindowInsetsCompat.CONSUMED.toWindowInsets() ?: insets)
            return insets
        }

        /** The app left the screen: what sounds would go on. */
        override fun onWindowVisibilityChanged(visibility: Int) {
            super.onWindowVisibilityChanged(visibility)
            view?.let { if (visibility == View.VISIBLE) it.onResume() else it.onPause() }
            quieten()
        }
    }

    /** So bright, up to 1, or (`null`) as the person has it. */
    fun shine(brightness: Double?) {
        glow = brightness
        stand?.window?.let { shine(brightness, it) }
    }

    private fun shine(brightness: Double?, window: android.view.Window) {
        window.attributes = window.attributes.apply {
            screenBrightness = brightness?.toFloat() ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
    }

    // What it is told

    override suspend fun show(show: NodeShow): NodeShowed? {
        val view = view ?: return null
        val thing = jsonOf(
            "what" to show.what.word, "text" to show.text, "color" to show.color, "emoji" to show.emoji,
            "for_ms" to show.milliseconds.toUInt().toLong(), "show_id" to show.id.toUInt().toLong(),
        )
        val answer = call("show(${script(thing)})")
        // The page went in the middle of it.
        if (!isReady || this.view !== view) return null
        return answer["how"]?.string?.let(NodeShowed::of) ?: NodeShowed.Failed
    }

    override fun set(earth: Boolean) = tell("earth($earth)")

    override suspend fun close() {
        call("close()")
    }

    // A page from before this word has none, and needs none.
    override fun tell(state: VoiceState, of: String) = tell("recording?.(${asItCame(of)}, '${state.word}')")

    override fun give(voice: VoiceRecording?, id: String) {
        val recording = voice?.let {
            script(jsonOf("type" to VoiceRecording.TYPE, "base64" to Base64.encodeToString(it.data, Base64.NO_WRAP), "ms" to it.milliseconds))
        }
        tell("voice(${asItCame(id)}, $recording)")
    }

    /** The page looks for the very same id: a number stays one. */
    private fun asItCame(id: String) = if (id in numbers) id else script(JSONValue.String(id))

    /** JSON is a script but for these two, which were ends of a line in one until 2019. */
    private fun script(value: JSONValue) = value.text.replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")

    override fun hush(on: Boolean) {
        if (on == isHushed) return
        isHushed = on
        quieten()
    }

    /** Films and sounds of the page itself wait. What plays in a frame inside it goes on, and is not heard. */
    private fun quieten() {
        val view = view ?: return
        val isQuiet = isHushed || stand?.windowVisibility != View.VISIBLE
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MUTE_AUDIO)) WebViewCompat.setAudioMuted(view, isQuiet)
        view.evaluateJavascript("window.fractonicaHush?.($isQuiet)", null)
    }

    private fun tell(line: String) {
        val view = pageThatHears() ?: return
        view.evaluateJavascript("(async () => { await fractonicaScreen.$line })().catch(() => {})", null)
    }

    /** Runs a line in the page's own world. `null`: the hub's page is not there, or it did not answer. */
    private suspend fun call(line: String): JSONValue? {
        val view = pageThatHears() ?: return null
        val number = ++questions
        val answer = CompletableDeferred<JSONValue?>()
        asked[number] = answer
        view.evaluateJavascript(
            "(async () => { let said; try { said = await fractonicaScreen.$line } catch {} " +
                "$PORT.postMessage(JSON.stringify({ t: 'said', to: $number, said })) })()",
            null)
        try {
            return answer.await()
        } finally {
            asked.remove(number)
        }
    }

    private fun pageThatHears() = view?.takeIf { isReady && isHub(it.url) }

    override val wasTouched: Boolean
        get() {
            val access = ThisDevice.context?.getSystemService(AccessibilityManager::class.java)
            // Presses by such a service are no touches.
            if (access != null && access.isEnabled) {
                if (access.isTouchExplorationEnabled) return true
                val services = access.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                if (services.any { one -> PRESSING.any { one.id.contains(it, ignoreCase = true) } }) return true
            }
            return touched?.let { it.age < TOUCH_LASTS } ?: false
        }

    // What it says

    private fun took(from: WebView, message: WebMessageCompat) {
        if (from !== view || !isHub(from.url)) return
        val said = attempt { JSONValue.parse(message.data ?: "") } ?: return
        when (said["t"]?.string) {
            "said" -> said["to"]?.integer?.let { asked[it.toInt()]?.complete(said["said"]) }
            "ready" -> {
                settle(true)
                // Both apps have something of their own at the edges.
                tell("bare(true)")
                quieten()
            }
            else -> {
                val event = ScreenEvent.of(said) ?: return
                if (event is ScreenEvent.Voice && said["id"]?.number != null) numbers += event.id
                if (event == ScreenEvent.Gone) went() else onEvent?.invoke(event)
            }
        }
    }

    private fun isHub(url: String?): Boolean {
        val one = Uri.parse(url ?: return false)
        val address = address ?: return false
        return originOf(one) == originOf(address) && one.path == address.path
    }

    /** As a browser writes it: small letters, and no port that is the scheme's own. */
    private fun originOf(url: Uri): String {
        val scheme = url.scheme?.lowercase()
        return "$scheme://" + url.authority?.lowercase()?.removeSuffix(if (scheme == "https") ":443" else ":80")
    }

    // Where it may go

    private inner class Client : WebViewClient() {
        private val wasLoaded = AtomicBoolean()

        /**
         * What the page's own scripts and links want. The main frame has the page the app loaded, and goes nowhere. A frame
         * inside may load what the hub shows in it, and opens nothing outside. (A place in the page itself is not asked for.)
         */
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!request.isForMainFrame) return request.url.scheme?.lowercase() !in FRAMED
            if (view !== this@HubPage.view) return true
            // The hub sent it on to somewhere else while it was loaded, or the page wants to be loaded anew.
            if (awaited != null) settle(false) else if (isHub(request.url.toString())) went()
            return true
        }

        /** Not on the main thread. */
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            if (!request.isForMainFrame || wasLoaded.compareAndSet(false, true)) return null
            // It is loaded anew: that needs its key, which it has thrown away.
            Handler(Looper.getMainLooper()).post { if (view === this@HubPage.view) went() }
            return WebResourceResponse("text/plain", "utf-8", "".byteInputStream())
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) = failed(view, request)
        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) = failed(view, request)

        private fun failed(view: WebView, request: WebResourceRequest) {
            if (view === this@HubPage.view && request.isForMainFrame) settle(false)
        }

        /** The system ended the page's process: it needed the memory. Without an answer it would end the app as well. */
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            if (view === this@HubPage.view) {
                settle(false)
                went()
            }
            return true
        }
    }

    private inner class Chrome : WebChromeClient() {
        /** No window opens another. */
        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, message: android.os.Message) = false

        /** The page asks the app for a voice, and the camera is the system's: what asks here is a page inside it. */
        override fun onPermissionRequest(request: PermissionRequest) = request.deny()

        override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) =
            callback.invoke(origin, false, false)

        override fun onShowFileChooser(view: WebView, given: ValueCallback<Array<Uri>?>, asked: FileChooserParams): Boolean {
            files.choose(asked, given)
            return true
        }

        // A page's words in a window of the system's would look like the app's.
        override fun onJsAlert(view: WebView, url: String?, message: String?, result: JsResult) = no(result)
        override fun onJsConfirm(view: WebView, url: String?, message: String?, result: JsResult) = no(result)
        override fun onJsPrompt(view: WebView, url: String?, message: String?, usual: String?, result: JsPromptResult) = no(result)

        private fun no(result: JsResult): Boolean {
            result.cancel()
            return true
        }

        /** What a page says there may name the hub, or hold an answer: not for the system's log. */
        override fun onConsoleMessage(message: ConsoleMessage) = true
    }

    companion object {
        /** How long a page may take until it is ready, in seconds. */
        var patience = 10.0

        /** How old a touch may be to count as a press of now, in seconds. */
        private const val TOUCH_LASTS = 2.0

        private val FRAMED = setOf("http", "https", "about", "blob", "data")

        /** TalkBack is known by its touches; these press for the person. */
        private val PRESSING = listOf("talkback", "switchaccess", "voiceaccess")

        /** What the web view puts into the page for the app to be spoken to. */
        private const val PORT = "fractonicaPort"

        /**
         * Runs before the page's own scripts. The page finds the app where a web view of the iPhone's has it (spec 13 §13.13),
         * and only the page itself does: a frame inside it is told of no door.
         *
         * Android's web view cannot suspend a page's films and sounds, so here is what does.
         */
        private const val DOOR = """(() => {
  if (window !== window.top) return;
  const postMessage = (m) => $PORT.postMessage(JSON.stringify(m));
  window.webkit = { messageHandlers: { fractonica: { postMessage } } };
  const waiting = new Set();
  let quiet = false;
  const wait = (e) => { waiting.add(e); e.pause(); };
  document.addEventListener('play', (e) => { if (quiet) wait(e.target); }, true);
  window.fractonicaHush = (on) => {
    quiet = on;
    if (on) return document.querySelectorAll('audio, video').forEach((e) => { if (!e.paused) wait(e); });
    waiting.forEach((e) => { if (e.isConnected) e.play().catch(() => {}); });
    waiting.clear();
  };
})()"""

        /** What this phone would need to show a page at all; `null`: nothing. It loads the web view the first time. */
        val lack: String? by lazy {
            val context = ThisDevice.context ?: return@lazy null
            val fits = WebViewCompat.getCurrentWebViewPackage(context) != null &&
                // Without them a page inside the hub's could speak as the hub's.
                WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) &&
                WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
            if (fits) null else "Needs a newer Android System WebView"
        }
    }
}

/** The activity a view is in, however its context is wrapped. */
private val Context.activity: Activity?
    get() = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext?.activity
        else -> null
    }
