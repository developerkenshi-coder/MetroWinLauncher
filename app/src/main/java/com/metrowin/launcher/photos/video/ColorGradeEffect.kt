package com.metrowin.launcher.photos.video

import android.content.Context
import android.opengl.GLES20
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect

/** The eight regulations of the picture as one pass of a shader, the same in the preview and in the finished video. */
@UnstableApi
class ColorGradeEffect(private val adjust: Adjust) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): BaseGlShaderProgram = ColorGradeProgram(adjust, useHdr)

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean = adjust.neutral

    companion object {
        /** The numbers the shader gets, in the order of its uniforms: brightness, contrast, saturation, brilliance, shadows, whites, blacks, temperature. Pure, so it is tested. */
        fun uniforms(a: Adjust): FloatArray = floatArrayOf(a.brightness, a.contrast, a.saturation, a.brilliance, a.shadows, a.whites, a.blacks, a.temperature).map { it.coerceIn(-1f, 1f) }.toFloatArray()

        private const val VERTEX = """
attribute vec4 aFramePosition;
varying vec2 vTexSamplingCoord;
void main() {
  gl_Position = aFramePosition;
  vTexSamplingCoord = aFramePosition.xy * 0.5 + 0.5;
}
"""

        private const val FRAGMENT = """
precision highp float;
uniform sampler2D uTexSampler;
uniform float uBrightness;
uniform float uContrast;
uniform float uSaturation;
uniform float uBrilliance;
uniform float uShadows;
uniform float uWhites;
uniform float uBlacks;
uniform float uTemperature;
varying vec2 vTexSamplingCoord;
void main() {
  vec4 c = texture2D(uTexSampler, vTexSamplingCoord);
  vec3 rgb = c.rgb;
  // Temperature: warmer pushes red up and blue down, cooler the other way.
  rgb.r += uTemperature * 0.10;
  rgb.g += uTemperature * 0.02;
  rgb.b -= uTemperature * 0.10;
  float l = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
  // Blacks and whites move the two ends of the range, shadows the dark half; positive makes them brighter.
  rgb += uBlacks * 0.15 * (1.0 - smoothstep(0.0, 0.35, l));
  rgb += uWhites * 0.15 * smoothstep(0.65, 1.0, l);
  rgb += uShadows * 0.25 * (1.0 - smoothstep(0.15, 0.6, l));
  // Brilliance lifts the middle tones and eases the brightest ones, so a flat picture gets depth without burning.
  rgb += uBrilliance * (0.20 * sin(3.14159 * clamp(l, 0.0, 1.0)) - 0.08 * smoothstep(0.7, 1.0, l));
  rgb += uBrightness * 0.25;
  rgb = (rgb - 0.5) * (1.0 + uContrast) + 0.5;
  float g = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
  rgb = mix(vec3(g), rgb, 1.0 + uSaturation);
  gl_FragColor = vec4(clamp(rgb, 0.0, 1.0), c.a);
}
"""
    }

    @UnstableApi
    private class ColorGradeProgram(private val adjust: Adjust, useHdr: Boolean) : BaseGlShaderProgram(useHdr, 1) {
        private val program = GlProgram(VERTEX, FRAGMENT).also {
            it.setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
        }

        override fun configure(inputWidth: Int, inputHeight: Int): Size = Size(inputWidth, inputHeight)

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            val u = uniforms(adjust)
            program.use()
            program.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
            listOf("uBrightness", "uContrast", "uSaturation", "uBrilliance", "uShadows", "uWhites", "uBlacks", "uTemperature").forEachIndexed { i, name -> program.setFloatUniform(name, u[i]) }
            program.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GlUtil.checkGlError()
        }

        override fun release() {
            super.release()
            program.delete()
        }
    }
}
