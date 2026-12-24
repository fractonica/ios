package org.fractonica.clock.stories

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLUtils
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

/** What a camera showed last: a picture on the graphics chip, and how it is to be read. */
internal class Seen(
    val texture: Int,
    /** [GLES11Ext.GL_TEXTURE_EXTERNAL_OES] for a camera's or a movie's, [GLES20.GL_TEXTURE_2D] for a bitmap. */
    val target: Int,
    /** From the upright picture's own coordinates (0..1, from its foot) to the texture's. */
    val matrix: FloatArray,
    /** Its size, upright. */
    val width: Int,
    val height: Int,
    /** Seen as in a mirror and in its negative: how a movie stands in for the front camera. */
    val isNegative: Boolean = false,
)

/**
 * Puts what the cameras see into one upright picture, a new one for every frame, wherever it is to go: the finder, the film, a
 * picture to be kept. Used on one thread only, which is the one it was made on.
 *
 * @throws StoryWriter.Failure where the phone's graphics refuse.
 */
internal class StoryMixer {
    /** Somewhere to draw: a window's surface or an encoder's. */
    class Target(internal val surface: EGLSurface, val width: Int, val height: Int)

    private val display: EGLDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private val config: EGLConfig
    private val context: EGLContext

    /** One pixel, so that there is always something to be current on. */
    private val nowhere: EGLSurface
    private val external: Program
    private val plain: Program
    private var band = 0
    val hasBand: Boolean get() = band != 0

    init {
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1), "the graphics did not start")
        val found = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        val wanted = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
            EGLExt.EGL_RECORDABLE_ANDROID, 1, EGL14.EGL_NONE,
        )
        check(EGL14.eglChooseConfig(display, wanted, 0, found, 0, 1, count, 0) && count[0] > 0, "the graphics cannot be filmed")
        config = found[0] ?: throw StoryWriter.Failure.CannotWrite("the graphics cannot be filmed")
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        check(context != EGL14.EGL_NO_CONTEXT, "the graphics did not start")
        nowhere = EGL14.eglCreatePbufferSurface(display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        begin()
        external = Program(isExternal = true)
        plain = Program(isExternal = false)
    }

    private fun check(holds: Boolean, why: String) {
        if (!holds) throw StoryWriter.Failure.CannotWrite(why)
    }

    /** Makes this mixer the thread's: before a texture is made or changed. */
    fun begin(target: Target? = null) {
        val surface = target?.surface ?: nowhere
        EGL14.eglMakeCurrent(display, surface, surface, context)
    }

    /** `null` where the surface has gone. */
    fun target(surface: Surface, width: Int, height: Int): Target? {
        val made = EGL14.eglCreateWindowSurface(display, config, surface, intArrayOf(EGL14.EGL_NONE), 0)
        return if (made == null || made == EGL14.EGL_NO_SURFACE) null else Target(made, width, height)
    }

    fun drop(target: Target) {
        begin()
        EGL14.eglDestroySurface(display, target.surface)
    }

    /** Whether there is something to show of these cameras. */
    fun sees(cameras: StoryCameras, back: Seen?, front: Seen?): Boolean = when (cameras) {
        StoryCameras.Back -> back != null
        StoryCameras.Front -> front != null
        StoryCameras.Both -> back != null || front != null
    }

    /**
     * Draws the picture where [begin] is: under the strip at its top, which is left black where there is no `strip`, one camera's
     * filling it, or the front one's square and under it the back one's. `false` when the camera it is to show has shown nothing
     * yet.
     */
    fun picture(cameras: StoryCameras, back: Seen?, front: Seen?, width: Int, height: Int, strip: Boolean = false): Boolean {
        if (!sees(cameras, back, front)) return false
        GLES20.glViewport(0, 0, width, height)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        val top = StoryFrame.strip(height)
        when (cameras) {
            StoryCameras.Back -> back?.let { fill(it, top, height, width, height) }
            StoryCameras.Front -> front?.let { fill(it, top, height, width, height) }
            StoryCameras.Both -> {
                val middle = top + (height - top) / 2
                front?.let { fill(it, top, middle, width, height) }
                back?.let { fill(it, middle, height, width, height) }
            }
        }
        if (strip) plain.draw(band, GLES20.GL_TEXTURE_2D, upsideDown, WHOLE, floatArrayOf(-1f, 1f - 2f * top / height, 2f, 2f * top / height), false)
        return true
    }

    /** A camera's frame filling the rows from `top` to `foot` of a picture of that size: its middle, cut to that shape. */
    private fun fill(seen: Seen, top: Int, foot: Int, width: Int, height: Int) {
        // How much of the frame is seen, across and down.
        val wider = width.toFloat() / (foot - top) * seen.height / seen.width
        val across = min(wider, 1f)
        val down = min(1 / wider, 1f)
        val crop = if (seen.isNegative) {
            floatArrayOf((1 + across) / 2, (1 - down) / 2, -across, down)
        } else {
            floatArrayOf((1 - across) / 2, (1 - down) / 2, across, down)
        }
        val rows = floatArrayOf(-1f, 1f - 2f * foot / height, 2f, 2f * (foot - top) / height)
        program(seen).draw(seen.texture, seen.target, seen.matrix, crop, rows, seen.isNegative)
    }

    private fun program(seen: Seen) = if (seen.target == GLES20.GL_TEXTURE_2D) plain else external

    /** What was drawn goes to where it is seen; with its moment, where it is filmed. `false` where nobody takes it any more. */
    fun give(target: Target, at: Long? = null): Boolean {
        if (at != null) EGLExt.eglPresentationTimeANDROID(display, target.surface, at)
        return EGL14.eglSwapBuffers(display, target.surface)
    }

    /** Whether a window waits for the display before it takes the next picture. It need not: the newest one is what counts. */
    fun hurry() {
        EGL14.eglSwapInterval(display, 0)
    }

    /** The strip as it is drawn from here on. */
    fun setBand(picture: Bitmap) {
        if (band == 0) band = texture(GLES20.GL_TEXTURE_2D)
        load(picture, band)
    }

    fun texture(target: Int): Int {
        val made = IntArray(1)
        GLES20.glGenTextures(1, made, 0)
        GLES20.glBindTexture(target, made[0])
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        return made[0]
    }

    fun load(picture: Bitmap, texture: Int) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, picture, 0)
    }

    fun forget(texture: Int) = GLES20.glDeleteTextures(1, intArrayOf(texture), 0)

    /** A camera's whole frame as a picture. */
    fun still(seen: Seen): Bitmap? = off(seen.width, seen.height) {
        val inks = if (seen.isNegative) floatArrayOf(1f, 0f, -1f, 1f) else WHOLE
        program(seen).draw(seen.texture, seen.target, seen.matrix, inks, EVERYWHERE, seen.isNegative)
        true
    }

    /** What `draw` draws, as a picture; `null` when it draws none. */
    fun off(width: Int, height: Int, draw: () -> Boolean): Bitmap? {
        begin()
        val picture = texture(GLES20.GL_TEXTURE_2D)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, width, height, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
        val frame = IntArray(1)
        GLES20.glGenFramebuffers(1, frame, 0)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, frame[0])
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, picture, 0)
        try {
            GLES20.glViewport(0, 0, width, height)
            if (GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) != GLES20.GL_FRAMEBUFFER_COMPLETE || !draw()) return null
            val pixels = ByteBuffer.allocateDirect(4 * width * height).order(ByteOrder.nativeOrder())
            GLES20.glReadPixels(0, 0, width, height, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixels)
            return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(turned(pixels, 4 * width, height)) }
        } finally {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glDeleteFramebuffers(1, frame, 0)
            forget(picture)
        }
    }

    /** The graphics count rows from the foot, a bitmap from the head. */
    private fun turned(pixels: ByteBuffer, row: Int, rows: Int): ByteBuffer {
        val out = ByteBuffer.allocate(row * rows)
        for (index in rows - 1 downTo 0) {
            pixels.limit((index + 1) * row).position(index * row)
            out.put(pixels)
        }
        out.rewind()
        return out
    }

    fun close() {
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, nowhere)
        EGL14.eglDestroyContext(display, context)
    }

    /** Draws one texture on a rectangle. */
    private class Program(isExternal: Boolean) {
        private val program = GLES20.glCreateProgram()
        private val place: Int
        private val rows: Int
        private val crop: Int
        private val matrix: Int
        private val negative: Int

        init {
            val head = if (isExternal) "#extension GL_OES_EGL_image_external : require\n" else ""
            val sampler = if (isExternal) "samplerExternalOES" else "sampler2D"
            attach(GLES20.GL_VERTEX_SHADER, VERTEX)
            attach(GLES20.GL_FRAGMENT_SHADER, head + FRAGMENT.replace("SAMPLER", sampler))
            GLES20.glLinkProgram(program)
            val linked = IntArray(1)
            GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linked, 0)
            if (linked[0] == 0) throw StoryWriter.Failure.CannotWrite("the graphics cannot draw a story")
            place = GLES20.glGetAttribLocation(program, "place")
            rows = GLES20.glGetUniformLocation(program, "rows")
            crop = GLES20.glGetUniformLocation(program, "crop")
            matrix = GLES20.glGetUniformLocation(program, "matrix")
            negative = GLES20.glGetUniformLocation(program, "negative")
        }

        private fun attach(kind: Int, source: String) {
            val shader = GLES20.glCreateShader(kind)
            GLES20.glShaderSource(shader, source)
            GLES20.glCompileShader(shader)
            GLES20.glAttachShader(program, shader)
            GLES20.glDeleteShader(shader)
        }

        fun draw(texture: Int, target: Int, matrix: FloatArray, crop: FloatArray, rows: FloatArray, isNegative: Boolean) {
            GLES20.glUseProgram(program)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(target, texture)
            GLES20.glUniform4fv(this.rows, 1, rows, 0)
            GLES20.glUniform4fv(this.crop, 1, crop, 0)
            GLES20.glUniformMatrix4fv(this.matrix, 1, false, matrix, 0)
            GLES20.glUniform1f(negative, if (isNegative) 1f else 0f)
            GLES20.glEnableVertexAttribArray(place)
            GLES20.glVertexAttribPointer(place, 2, GLES20.GL_FLOAT, false, 0, corners)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        }
    }

    companion object {
        /** From a picture's own coordinates, which count from its foot, to a bitmap's, which count from its head. */
        val upsideDown: FloatArray = floatArrayOf(1f, 0f, 0f, 0f, 0f, -1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 1f)
        private val WHOLE = floatArrayOf(0f, 0f, 1f, 1f)
        private val EVERYWHERE = floatArrayOf(-1f, -1f, 2f, 2f)

        private val corners = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            .apply { put(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)).position(0) }

        private const val VERTEX = """
            attribute vec2 place;
            uniform vec4 rows;
            uniform vec4 crop;
            uniform mat4 matrix;
            varying vec2 at;
            void main() {
                gl_Position = vec4(rows.xy + place * rows.zw, 0.0, 1.0);
                at = (matrix * vec4(crop.xy + place * crop.zw, 0.0, 1.0)).xy;
            }
        """

        private const val FRAGMENT = """
            #ifdef GL_FRAGMENT_PRECISION_HIGH
            precision highp float;
            #else
            precision mediump float;
            #endif
            uniform SAMPLER picture;
            uniform float negative;
            varying vec2 at;
            void main() {
                vec3 colour = texture2D(picture, at).rgb;
                gl_FragColor = vec4(mix(colour, vec3(1.0) - colour, negative), 1.0);
            }
        """
    }
}
