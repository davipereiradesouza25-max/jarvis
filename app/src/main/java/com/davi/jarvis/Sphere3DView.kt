
package com.davi.jarvis

import android.content.Context
import android.graphics.PixelFormat
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class Sphere3DView(context: Context) : GLSurfaceView(context) {

    private val sphereRenderer = SphereRenderer()

    @Volatile
    var talking: Boolean = false
        set(value) {
            field = value
            sphereRenderer.talking = value
        }

    init {
        setEGLContextClientVersion(2)

        setEGLConfigChooser(
            8, 8, 8, 8, 16, 0
        )

        holder.setFormat(PixelFormat.TRANSLUCENT)
        setZOrderMediaOverlay(true)

        setRenderer(sphereRenderer)

        renderMode = RENDERMODE_CONTINUOUSLY
    }

    private class SphereRenderer : GLSurfaceView.Renderer {

        @Volatile
        var talking = false

        private var program = 0

        private var positionBuffer: FloatBuffer? = null
        private var normalBuffer: FloatBuffer? = null
        private var indexBuffer: ShortBuffer? = null

        private var indexCount = 0

        private val projection = FloatArray(16)
        private val model = FloatArray(16)
        private val mvp = FloatArray(16)

        private var rotation = 0f
        private val startTime = System.nanoTime()

        private var positionHandle = 0
        private var normalHandle = 0

        private var mvpHandle = 0
        private var modelHandle = 0
        private var timeHandle = 0
        private var talkingHandle = 0

        override fun onSurfaceCreated(
            gl: GL10?,
            config: EGLConfig?
        ) {

            GLES20.glClearColor(
                0f, 0f, 0f, 0f
            )

            GLES20.glEnable(GLES20.GL_DEPTH_TEST)

            GLES20.glEnable(GLES20.GL_BLEND)

            GLES20.glBlendFunc(
                GLES20.GL_SRC_ALPHA,
                GLES20.GL_ONE_MINUS_SRC_ALPHA
            )

            program = createProgram(
                VERTEX_SHADER,
                FRAGMENT_SHADER
            )

            if (program == 0) return

            positionHandle =
                GLES20.glGetAttribLocation(program, "aPosition")

            normalHandle =
                GLES20.glGetAttribLocation(program, "aNormal")

            mvpHandle =
                GLES20.glGetUniformLocation(program, "uMvp")

            modelHandle =
                GLES20.glGetUniformLocation(program, "uModel")

            timeHandle =
                GLES20.glGetUniformLocation(program, "uTime")

            talkingHandle =
                GLES20.glGetUniformLocation(program, "uTalking")

            createSphere()
        }

        override fun onSurfaceChanged(
            gl: GL10?,
            width: Int,
            height: Int
        ) {

            GLES20.glViewport(0, 0, width, height)

            val safeHeight = height.coerceAtLeast(1)

            Matrix.perspectiveM(
                projection,
                0,
                38f,
                width.toFloat() / safeHeight,
                0.1f,
                100f
            )
        }

        override fun onDrawFrame(gl: GL10?) {

            GLES20.glClear(
                GLES20.GL_COLOR_BUFFER_BIT or
                    GLES20.GL_DEPTH_BUFFER_BIT
            )

            if (program == 0) return

            val positions = positionBuffer ?: return
            val normals = normalBuffer ?: return
            val indices = indexBuffer ?: return

            val elapsed =
                (System.nanoTime() - startTime) / 1_000_000_000f

            rotation += if (talking) 0.55f else 0.16f

            if (rotation >= 360f) {
                rotation -= 360f
            }

            val pulse = if (talking) {
                1.035f + 0.025f * sin(elapsed * 5f)
            } else {
                1f + 0.008f * sin(elapsed * 1.8f)
            }

            Matrix.setIdentityM(model, 0)

            Matrix.translateM(
                model, 0,
                0f, 0f, -3.15f
            )

            Matrix.rotateM(
                model, 0,
                rotation,
                0f, 1f, 0f
            )

            Matrix.rotateM(
                model, 0,
                -14f,
                1f, 0f, 0f
            )

            Matrix.scaleM(
                model, 0,
                pulse, pulse, pulse
            )

            Matrix.multiplyMM(
                mvp, 0,
                projection, 0,
                model, 0
            )

            GLES20.glUseProgram(program)

            GLES20.glUniformMatrix4fv(
                mvpHandle, 1, false, mvp, 0
            )

            GLES20.glUniformMatrix4fv(
                modelHandle, 1, false, model, 0
            )

            GLES20.glUniform1f(
                timeHandle,
                elapsed
            )

            GLES20.glUniform1f(
                talkingHandle,
                if (talking) 1f else 0f
            )

            positions.position(0)
            normals.position(0)
            indices.position(0)

            GLES20.glEnableVertexAttribArray(positionHandle)

            GLES20.glVertexAttribPointer(
                positionHandle,
                3,
                GLES20.GL_FLOAT,
                false,
                0,
                positions
            )

            GLES20.glEnableVertexAttribArray(normalHandle)

            GLES20.glVertexAttribPointer(
                normalHandle,
                3,
                GLES20.GL_FLOAT,
                false,
                0,
                normals
            )

            GLES20.glDrawElements(
                GLES20.GL_TRIANGLES,
                indexCount,
                GLES20.GL_UNSIGNED_SHORT,
                indices
            )

            GLES20.glDisableVertexAttribArray(positionHandle)
            GLES20.glDisableVertexAttribArray(normalHandle)
        }

        private fun createSphere() {

            val rings = 48
            val sectors = 64

            val positions = ArrayList<Float>()
            val normals = ArrayList<Float>()
            val indices = ArrayList<Short>()

            for (ring in 0..rings) {

                val theta = PI.toFloat() * ring / rings

                val y = cos(theta)
                val radius = sin(theta)

                for (sector in 0..sectors) {

                    val phi =
                        2f * PI.toFloat() * sector / sectors

                    val x = radius * cos(phi)
                    val z = radius * sin(phi)

                    positions.add(x)
                    positions.add(y)
                    positions.add(z)

                    // Normais da superfície da esfera.
                    normals.add(x)
                    normals.add(y)
                    normals.add(z)
                }
            }

            for (ring in 0 until rings) {

                for (sector in 0 until sectors) {

                    val a = (
                        ring * (sectors + 1) + sector
                    ).toShort()

                    val b = (
                        (ring + 1) * (sectors + 1) + sector
                    ).toShort()

                    val c = (a.toInt() + 1).toShort()
                    val d = (b.toInt() + 1).toShort()

                    indices.add(a)
                    indices.add(c)
                    indices.add(b)

                    indices.add(c)
                    indices.add(d)
                    indices.add(b)
                }
            }

            val positionArray = positions.toFloatArray()
            val normalArray = normals.toFloatArray()
            val indexArray = indices.toShortArray()

            positionBuffer = ByteBuffer
                .allocateDirect(positionArray.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply {
                    put(positionArray)
                    position(0)
                }

            normalBuffer = ByteBuffer
                .allocateDirect(normalArray.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply {
                    put(normalArray)
                    position(0)
                }

            indexBuffer = ByteBuffer
                .allocateDirect(indexArray.size * 2)
                .order(ByteOrder.nativeOrder())
                .asShortBuffer()
                .apply {
                    put(indexArray)
                    position(0)
                }

            indexCount = indexArray.size
        }

        private fun createProgram(
            vertexSource: String,
            fragmentSource: String
        ): Int {

            val vertex = compileShader(
                GLES20.GL_VERTEX_SHADER,
                vertexSource
            )

            val fragment = compileShader(
                GLES20.GL_FRAGMENT_SHADER,
                fragmentSource
            )

            if (vertex == 0 || fragment == 0) {
                return 0
            }

            val result = GLES20.glCreateProgram()

            GLES20.glAttachShader(result, vertex)
            GLES20.glAttachShader(result, fragment)

            GLES20.glLinkProgram(result)

            val status = IntArray(1)

            GLES20.glGetProgramiv(
                result,
                GLES20.GL_LINK_STATUS,
                status,
                0
            )

            GLES20.glDeleteShader(vertex)
            GLES20.glDeleteShader(fragment)

            if (status[0] == 0) {

                Log.e(
                    "Sphere3DView",
                    GLES20.glGetProgramInfoLog(result)
                )

                GLES20.glDeleteProgram(result)

                return 0
            }

            return result
        }

        private fun compileShader(
            type: Int,
            source: String
        ): Int {

            val shader = GLES20.glCreateShader(type)

            GLES20.glShaderSource(shader, source)
            GLES20.glCompileShader(shader)

            val status = IntArray(1)

            GLES20.glGetShaderiv(
                shader,
                GLES20.GL_COMPILE_STATUS,
                status,
                0
            )

            if (status[0] == 0) {

                Log.e(
                    "Sphere3DView",
                    GLES20.glGetShaderInfoLog(shader)
                )

                GLES20.glDeleteShader(shader)

                return 0
            }

            return shader
        }
    }

    companion object {

        private val VERTEX_SHADER = """
            uniform mat4 uMvp;
            uniform mat4 uModel;

            attribute vec3 aPosition;
            attribute vec3 aNormal;

            varying vec3 vNormal;
            varying vec3 vPosition;

            void main() {

                vNormal = normalize(
                    mat3(uModel) * aNormal
                );

                vPosition = aPosition;

                gl_Position =
                    uMvp * vec4(aPosition, 1.0);
            }
        """.trimIndent()

        private val FRAGMENT_SHADER = """
            precision mediump float;

            uniform float uTime;
            uniform float uTalking;

            varying vec3 vNormal;
            varying vec3 vPosition;

            void main() {

                vec3 normal = normalize(vNormal);

                vec3 viewDirection =
                    normalize(vec3(0.0, 0.0, 1.8) - vPosition);

                vec3 lightDirection =
                    normalize(vec3(-0.45, 0.65, 0.85));

                float diffuse = max(
                    dot(normal, lightDirection),
                    0.0
                );

                float fresnel = pow(
                    1.0 - max(dot(normal, viewDirection), 0.0),
                    2.4
                );

                float specular = pow(
                    max(
                        dot(
                            reflect(-lightDirection, normal),
                            viewDirection
                        ),
                        0.0
                    ),
                    38.0
                );

                float longitude = atan(
                    vPosition.z,
                    vPosition.x
                );

                float wave = sin(
                    longitude * 5.0 +
                    vPosition.y * 15.0 -
                    uTime * 1.25
                );

                float energyLine = smoothstep(
                    0.78,
                    0.98,
                    0.5 + 0.5 * wave
                );

                float pulse = 0.85 + 0.15 * sin(
                    uTime * (2.0 + uTalking * 4.0)
                );

                vec3 deepBlue = vec3(
                    0.008, 0.035, 0.10
                );

                vec3 oceanBlue = vec3(
                    0.015, 0.25, 0.48
                );

                vec3 cyan = vec3(
                    0.08, 0.72, 0.95
                );

                vec3 color = mix(
                    deepBlue,
                    oceanBlue,
                    0.25 + diffuse * 0.75
                );

                color += cyan * (
                    fresnel * 0.9 +
                    specular * 0.9 +
                    energyLine * 0.22
                );

                color *= pulse;

                gl_FragColor = vec4(
                    color,
                    0.98
                );
            }
        """.trimIndent()
    }
}
