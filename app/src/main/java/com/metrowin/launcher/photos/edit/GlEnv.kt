package com.metrowin.launcher.photos.edit

import com.metrowin.launcher.data.Diagnostics
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.opengl.GLUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A picture in the memory of the graphics chip: its number, its frame buffer and its size. */
class GlImage(val tex: Int, val fbo: Int, val width: Int, val height: Int)

/**
 * An OpenGL ES 3 context that draws on no screen (a 1 by 1 pbuffer), and the few things the editor needs of it: programs, pictures that can be drawn into and read back. All of it must be
 * called from the one thread that made it ([close] too). The pictures are kept in half floats where the chip allows it, so many steps one after the other do not wear the colours into bands.
 */
class GlEnv private constructor(private val display: EGLDisplay, private val context: EGLContext, private val surface: EGLSurface, halfFloat: Boolean, val maxTexture: Int) : AutoCloseable {
    /** Whether the pictures in between are kept in half floats; it turns false if the chip says it cannot draw into one. */
    var halfFloat = halfFloat
        private set
    private val programs = HashMap<String, Int>()
    private val bad = HashSet<String>()
    private var tileScale = floatArrayOf(1f, 1f)
    private var tileMove = floatArrayOf(0f, 0f)

    /** What the pictures drawn from now on are of a bigger picture: `guv = uv * scale + move` in the shaders; with no arguments, the whole picture again. */
    fun tile(scaleX: Float = 1f, scaleY: Float = 1f, moveX: Float = 0f, moveY: Float = 0f) { tileScale = floatArrayOf(scaleX, scaleY); tileMove = floatArrayOf(moveX, moveY) }
    private val images = ArrayList<GlImage>()

    /** The program of [fragment] (the shared vertex shader draws one triangle that covers the picture); made once. */
    fun program(name: String, fragment: String): Int = programs[name] ?: run {
        if (name in bad) error("program $name does not work on this chip")
        try {
            val v = shader(GLES30.GL_VERTEX_SHADER, VERTEX)
            val f = shader(GLES30.GL_FRAGMENT_SHADER, fragment)
            val p = GLES30.glCreateProgram()
            GLES30.glAttachShader(p, v); GLES30.glAttachShader(p, f); GLES30.glLinkProgram(p)
            val ok = IntArray(1)
            GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0)
            GLES30.glDeleteShader(v); GLES30.glDeleteShader(f)
            if (ok[0] == 0) error("link $name: " + GLES30.glGetProgramInfoLog(p))
            programs[name] = p
            p
        } catch (e: Throwable) { bad.add(name); Diagnostics.warn("PhotoStudio program $name", e, withMessage = false); throw e }
    }

    /** [program], or null when the chip cannot make it (for a step that has a plainer way). */
    fun programOrNull(name: String, fragment: String): Int? = runCatching { program(name, fragment) }.getOrNull()

    private fun shader(type: Int, source: String): Int {
        val s = GLES30.glCreateShader(type)
        GLES30.glShaderSource(s, source); GLES30.glCompileShader(s)
        val ok = IntArray(1)
        GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) error("shader: " + GLES30.glGetShaderInfoLog(s))
        return s
    }

    /** A new empty picture of [w] by [h] that can be drawn into; [eightBit] for one that is read back as a bitmap (a picture of half floats cannot be read as bytes). */
    fun image(w: Int, h: Int, eightBit: Boolean = false): GlImage {
        val t = IntArray(1)
        GLES30.glGenTextures(1, t, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t[0])
        val half = halfFloat && !eightBit
        if (half) GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA16F, w, h, 0, GLES30.GL_RGBA, GLES30.GL_HALF_FLOAT, null)
        else GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, w, h, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
        linear(clamp = true)
        val f = IntArray(1)
        GLES30.glGenFramebuffers(1, f, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, f[0])
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, t[0], 0)
        if (GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) != GLES30.GL_FRAMEBUFFER_COMPLETE) {
            GLES30.glDeleteFramebuffers(1, f, 0); GLES30.glDeleteTextures(1, t, 0)
            // A chip that says it can draw into half floats and cannot: go on with bytes, which every chip can.
            if (half) { Diagnostics.note("no half-float frame buffer, using bytes"); halfFloat = false; return image(w, h, eightBit) }
            error("framebuffer")
        }
        return GlImage(t[0], f[0], w, h).also { images.add(it) }
    }

    /** The picture [bitmap] in the memory of the chip, ready to be sampled (and drawn over). */
    fun upload(bitmap: Bitmap): GlImage {
        // The photo has 8 bits a channel, so it is kept as it is; the steps after it work in half floats. (A half-float texture takes no bytes.)
        val img = image(bitmap.width, bitmap.height, eightBit = true)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, img.tex)
        drainErrors()
        GLUtils.texSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, bitmap)
        val err = GLES30.glGetError()
        if (err != GLES30.GL_NO_ERROR) { free(img); error("upload: GL error $err") }
        return img
    }

    /** A small picture used as data (a table of 256 values, say): [width] by [height] bytes of 4 channels. */
    fun data(width: Int, height: Int, rgba: ByteArray): Int {
        val t = IntArray(1)
        GLES30.glGenTextures(1, t, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t[0])
        val b = ByteBuffer.allocateDirect(rgba.size).order(ByteOrder.nativeOrder()).put(rgba).also { it.position(0) }
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, width, height, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, b)
        linear(clamp = true)
        return t[0]
    }

    private fun linear(clamp: Boolean) {
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        val w = if (clamp) GLES30.GL_CLAMP_TO_EDGE else GLES30.GL_REPEAT
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, w)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, w)
    }

    /** Draws [program] into [target] (the whole of it); [setup] gives the program its uniforms and binds the pictures it reads. */
    fun draw(program: Int, target: GlImage, setup: (Int) -> Unit) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, target.fbo)
        GLES30.glViewport(0, 0, target.width, target.height)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glUseProgram(program)
        GLES30.glUniform2f(GLES30.glGetUniformLocation(program, "gA"), tileScale[0], tileScale[1])
        GLES30.glUniform2f(GLES30.glGetUniformLocation(program, "gB"), tileMove[0], tileMove[1])
        setup(program)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
    }

    /** Binds [image] to texture unit [unit] and tells the sampler [name] of [program] to read it. */
    fun bind(program: Int, name: String, unit: Int, image: Int) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, image)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(program, name), unit)
    }

    fun i2(program: Int, name: String, a: Int, b: Int) = GLES30.glUniform2i(GLES30.glGetUniformLocation(program, name), a, b)
    fun f(program: Int, name: String, v: Float) = GLES30.glUniform1f(GLES30.glGetUniformLocation(program, name), v)
    fun f2(program: Int, name: String, a: Float, b: Float) = GLES30.glUniform2f(GLES30.glGetUniformLocation(program, name), a, b)
    fun f3(program: Int, name: String, a: Float, b: Float, c: Float) = GLES30.glUniform3f(GLES30.glGetUniformLocation(program, name), a, b, c)
    fun fa(program: Int, name: String, v: FloatArray) = GLES30.glUniform1fv(GLES30.glGetUniformLocation(program, name), v.size, v, 0)
    fun f4a(program: Int, name: String, v: FloatArray) = GLES30.glUniform4fv(GLES30.glGetUniformLocation(program, name), v.size / 4, v, 0)
    fun m3(program: Int, name: String, m: FloatArray) = GLES30.glUniformMatrix3fv(GLES30.glGetUniformLocation(program, name), 1, false, m, 0)

    /** The picture as a bitmap, the top row first, in the colour space [space] (the one of the photo that was loaded, so a wide-gamut photo keeps its colours; null is the usual sRGB). */
    fun read(image: GlImage, space: ColorSpace? = null): Bitmap {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, image.fbo)
        val buf = ByteBuffer.allocateDirect(image.width * image.height * 4).order(ByteOrder.nativeOrder())
        GLES30.glPixelStorei(GLES30.GL_PACK_ALIGNMENT, 1)
        drainErrors()
        GLES30.glReadPixels(0, 0, image.width, image.height, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
        val err = GLES30.glGetError()
        if (err != GLES30.GL_NO_ERROR) error("read: GL error $err")
        val bmp = runCatching { Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888, true, space ?: ColorSpace.get(ColorSpace.Named.SRGB)) }.getOrElse { Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888) }
        bmp.copyPixelsFromBuffer(buf)
        return bmp
    }

    /** The rectangle [x], [y], [w], [h] of [image] (the top row first) as bytes of red, green, blue and alpha, ready for a bitmap. */
    fun readRect(image: GlImage, x: Int, y: Int, w: Int, h: Int): ByteBuffer {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, image.fbo)
        val buf = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
        GLES30.glPixelStorei(GLES30.GL_PACK_ALIGNMENT, 1)
        drainErrors()
        GLES30.glReadPixels(x, y, w, h, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
        val err = GLES30.glGetError()
        if (err != GLES30.GL_NO_ERROR) error("read: GL error $err")
        return buf
    }

    /** Forgets the errors waiting from earlier calls, so that the next check says something about the call after it. */
    private fun drainErrors() { var n = 0; while (GLES30.glGetError() != GLES30.GL_NO_ERROR && n++ < 16) { } }

    /** Lets go of a picture. */
    fun free(image: GlImage) {
        GLES30.glDeleteFramebuffers(1, intArrayOf(image.fbo), 0)
        GLES30.glDeleteTextures(1, intArrayOf(image.tex), 0)
        images.remove(image)
    }

    fun freeData(tex: Int) = GLES30.glDeleteTextures(1, intArrayOf(tex), 0)

    override fun close() {
        images.toList().forEach(::free)
        programs.values.forEach { GLES30.glDeleteProgram(it) }
        programs.clear()
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, surface)
        EGL14.eglDestroyContext(display, context)
        EGL14.eglTerminate(display)
    }

    companion object {
        /**
         * One triangle that covers the picture; `uv` runs from 0 to 1 over it, and `guv` is the place in the whole picture when this one is only a tile of it (the same as `uv` otherwise). Every picture of the editor keeps its top row in the first row of its memory (what a bitmap and `glReadPixels` also do),
         * and a pass writes the row of the frame buffer that has the same `uv`, so a picture is never turned upside down by passing through.
         */
        const val VERTEX = """#version 300 es
uniform vec2 gA;
uniform vec2 gB;
out vec2 uv;
out vec2 guv;
void main() {
  vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
  uv = p;
  guv = p * gA + gB;
  gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
"""

        /** Opens a context on the calling thread; null when the phone has no OpenGL ES 3 to give. */
        fun open(): GlEnv? = runCatching {
            val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val ver = IntArray(2)
            check(EGL14.eglInitialize(display, ver, 0, ver, 1))
            val attribs = intArrayOf(EGL14.EGL_RENDERABLE_TYPE, 0x40 /* EGL_OPENGL_ES3_BIT */, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE)
            val configs = arrayOfNulls<EGLConfig>(1)
            val n = IntArray(1)
            check(EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, n, 0) && n[0] > 0)
            val context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
            check(context != EGL14.EGL_NO_CONTEXT)
            val surface = EGL14.eglCreatePbufferSurface(display, configs[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
            check(EGL14.eglMakeCurrent(display, surface, surface, context))
            val extensions = GLES30.glGetString(GLES30.GL_EXTENSIONS).orEmpty()
            val half = extensions.contains("GL_EXT_color_buffer_half_float") || extensions.contains("GL_EXT_color_buffer_float")
            val max = IntArray(1)
            GLES30.glGetIntegerv(GLES30.GL_MAX_TEXTURE_SIZE, max, 0)
            GlEnv(display, context, surface, half, max[0])
        }.getOrNull()
    }
}
