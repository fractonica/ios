package org.fractonica.instruments

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.webkit.ValueCallback
import android.webkit.WebChromeClient.FileChooserParams
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The files a person gives a page for an answer: a photo or a film taken now, with the system's own camera, or whatever is
 * picked in the system's own list. The app sees nothing of the rest of the phone.
 */
internal class AnswerFiles(private val scope: CoroutineScope) {
    /** Opens one of the system's screens; [ended] hears how it ended, also when another activity is there by then. */
    var opens: ((Intent) -> Unit)? = null

    /** Whom the page waits for: told once, whatever becomes of it, or its field stays shut. */
    private var given: ValueCallback<Array<Uri>?>? = null

    /** What the screen that is open means by its answer. */
    private var read: ((Int, Intent?) -> Array<Uri>?)? = null

    fun choose(asked: FileChooserParams, given: ValueCallback<Array<Uri>?>) {
        give(null)
        this.given = given
        val types = asked.acceptTypes.flatMap { it.split(",") }.map { it.trim() }.filter { "/" in it }
        val action = if (!asked.isCaptureEnabled) null else when (types.firstOrNull()?.substringBefore("/")) {
            "image" -> MediaStore.ACTION_IMAGE_CAPTURE to "jpg"
            "video" -> MediaStore.ACTION_VIDEO_CAPTURE to "mp4"
            else -> null
        }
        scope.launch {
            // An app that may ask for the camera has to hold it to open even the system's.
            val mayTake = action != null && PhoneCamera.allowed(Permission.Camera)
            // Another field asked meanwhile, or the page is gone.
            if (this@AnswerFiles.given !== given) return@launch
            if (mayTake && take(action.first, action.second)) return@launch
            if (!pick(types, asked.mode == FileChooserParams.MODE_OPEN_MULTIPLE)) give(null)
        }
    }

    /** Answers whether there is a camera to open. */
    private fun take(action: String, ending: String): Boolean {
        val context = ThisDevice.context ?: return false
        val file = File.createTempFile("answer-", ".$ending", folder(context).apply { mkdirs() })
        val place = FileProvider.getUriForFile(context, "${context.packageName}.answers", file)
        val intent = Intent(action).putExtra(MediaStore.EXTRA_OUTPUT, place)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        intent.clipData = ClipData.newRawUri("", place)
        return open(intent) { code, _ -> arrayOf(place).takeIf { code == Activity.RESULT_OK && file.length() > 0 } }
    }

    private fun pick(types: List<String>, many: Boolean): Boolean {
        val intent = Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType(types.singleOrNull() ?: "*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, many)
        if (types.size > 1) intent.putExtra(Intent.EXTRA_MIME_TYPES, types.toTypedArray())
        return open(intent) { code, answer ->
            val data = answer.takeIf { code == Activity.RESULT_OK }
            val several = data?.clipData?.let { clip -> List(clip.itemCount) { clip.getItemAt(it).uri } }
            (several ?: listOfNotNull(data?.data)).filterNotNull().toTypedArray().takeIf { it.isNotEmpty() }
        }
    }

    private fun open(intent: Intent, read: (Int, Intent?) -> Array<Uri>?): Boolean {
        val opens = opens ?: return false
        return try {
            opens(intent)
            this.read = read
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    /** The screen that was opened ended, with this code and this answer. */
    fun ended(code: Int, answer: Intent?) {
        val read = read ?: return
        give(read(code, answer))
    }

    private fun give(files: Array<Uri>?) {
        val given = given ?: return
        this.given = null
        read = null
        given.onReceiveValue(files)
    }

    /** The page is gone: nothing it was given is needed any more. */
    fun drop() {
        give(null)
        ThisDevice.context?.let { folder(it).deleteRecursively() }
    }

    /** As `res/xml/answers.xml` has it. */
    private fun folder(context: Context) = context.cacheDir.resolve("answers")
}
