
package com.davi.jarvis

import android.content.Context
import android.graphics.PixelFormat
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.util.Log
import android.view.MotionEvent
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.Random
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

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

        isClickable = true
    }

    // Detecta o toque na esfera.
    override fun onTouchEvent(event: MotionEvent): Boolean {

        when (event.actionMasked) {

            MotionEvent.ACTION_DOWN -> {
                return true
            }

            MotionEvent.ACTION_UP -> {
                performClick()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                return true
            }
        }

        return true
    }

    override fun performClick(): Boolean {
        super.performClick()

        queueEvent {
            sphereRenderer.explode()
        }

        requestRender()
        return true
    }

    private class SphereRenderer : GLSurfaceView.Renderer {

        companion object {
            private const val PARTICLE_COUNT = 260
            private const val STRIDE = 5
            private const val STRIDE_BYTES = STRIDE * 4

            private const val BASE_RADIUS = 0.84f
        }

        @Volatile
        var talking = false

        private val random = Random()

        // Posição original de cada bolinha.
        private val basePositions =
            FloatArray(PARTICLE_COUNT * 3)

        // Posição atual.
        private val positions =
            FloatArray(PARTICLE_COUNT * 3)

        // Velocidade de cada bolinha.
        private val velocities =
            FloatArray(PARTICLE_COUNT * 3)

        // Brilho causado pelas colisões.
        private val collisionGlow =
            FloatArray(PARTICLE_COUNT)

        private val phases =
            FloatArray(PARTICLE_COUNT)

        // Dados enviados para a GPU:
        // X, Y, Z, brilho e tamanho.
        private val particleData =
            FloatArray(PARTICLE_COUNT * STRIDE)

        private var particleBuffer: FloatBuffer? = null

        private var program = 0

        private val projection = FloatArray(16)
        private val model = FloatArray(16)
        private val mvp = FloatArray(16)

        private var positionHandle = 0
        private var glowHandle = 0
        private var sizeHandle = 0
        private var mvpHandle = 0
        private var talkingHandle = 0

        private var rotation = 0f
        private var elapsed = 0f
        private var lastFrameTime = 0L

        private var burstActive = false
        private var burstAge = 0f

        init {
            createParticles()
        }

        // Distribui as bolinhas formando uma esfera.
        private fun createParticles() {

            val goldenAngle =
                (PI * (3.0 - sqrt(5.0))).toFloat()

            for (i in 0 until PARTICLE_COUNT) {

                val y =
                    1f - 2f * (i + 0.5f) / PARTICLE_COUNT

                val radius =
                    sqrt(1f - y * y)

                val angle =
                    goldenAngle * i

                val variation =
                    0.97f + random.nextFloat() * 0.06f

                val sphereRadius =
                    BASE_RADIUS * variation

                val index = i * 3

                val x =
                    cos(angle) * radius * sphereRadius

                val finalY =
                    y * sphereRadius

                val z =
                    sin(angle) * radius * sphereRadius

                basePositions[index] = x
                basePositions[index + 1] = finalY
                basePositions[index + 2] = z

                positions[index] = x
                positions[index + 1] = finalY
                positions[index + 2] = z

                phases[i] =
                    random.nextFloat() * 6.28f
            }
        }

        override fun onSurfaceCreated(
            gl: GL10?,
            config: EGLConfig?
        ) {

            GLES20.glClearColor(
                0f, 0f, 0f, 0f
            )

            GLES20.glDisable(GLES20.GL_DEPTH_TEST)

            GLES20.glEnable(GLES20.GL_BLEND)

            // Brilho aditivo das partículas.
            GLES20.glBlendFunc(
                GLES20.GL_SRC_ALPHA,
                GLES20.GL_ONE
            )

            program = createProgram(
                VERTEX_SHADER,
                FRAGMENT_SHADER
            )

            if (program == 0) return

            positionHandle =
                GLES20.glGetAttribLocation(
                    program, "aPosition"
                )

            glowHandle =
                GLES20.glGetAttribLocation(
                    program, "aGlow"
                )

            sizeHandle =
                GLES20.glGetAttribLocation(
                    program, "aSize"
                )

            mvpHandle =
                GLES20.glGetUniformLocation(
                    program, "uMvp"
                )

            talkingHandle =
                GLES20.glGetUniformLocation(
                    program, "uTalking"
                )

            particleBuffer = ByteBuffer
                .allocateDirect(
                    particleData.size * 4
                )
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
        }

        override fun onSurfaceChanged(
            gl: GL10?,
            width: Int,
            height: Int
        ) {

            GLES20.glViewport(
                0, 0, width, height
            )

            Matrix.perspectiveM(
                projection,
                0,
                40f,
                width.toFloat() / height.coerceAtLeast(1),
                0.1f,
                100f
            )
        }

        override fun onDrawFrame(gl: GL10?) {

            GLES20.glClear(
                GLES20.GL_COLOR_BUFFER_BIT
            )

            if (program == 0) return

            val buffer = particleBuffer ?: return

            val now = System.nanoTime()

            if (lastFrameTime == 0L) {
                lastFrameTime = now
            }

            val delta =
                ((now - lastFrameTime) / 1_000_000_000f)
                    .coerceIn(0.001f, 0.033f)

            lastFrameTime = now
            elapsed += delta

            updateParticles(delta)
            prepareParticleData()

            rotation += when {
                burstActive -> 0.48f
                talking -> 0.34f
                else -> 0.13f
            }

            if (rotation >= 360f) {
                rotation -= 360f
            }

            val pulse =
                1f + 0.012f * sin(elapsed * 2f)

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
                mvpHandle,
                1,
                false,
                mvp,
                0
            )

            GLES20.glUniform1f(
                talkingHandle,
                if (talking) 1f else 0f
            )

            buffer.position(0)
            buffer.put(particleData)
            buffer.position(0)

            GLES20.glEnableVertexAttribArray(
                positionHandle
            )

            GLES20.glVertexAttribPointer(
                positionHandle,
                3,
                GLES20.GL_FLOAT,
                false,
                STRIDE_BYTES,
                buffer
            )

            buffer.position(3)

            GLES20.glEnableVertexAttribArray(
                glowHandle
            )

            GLES20.glVertexAttribPointer(
                glowHandle,
                1,
                GLES20.GL_FLOAT,
                false,
                STRIDE_BYTES,
                buffer
            )

            buffer.position(4)

            GLES20.glEnableVertexAttribArray(
                sizeHandle
            )

            GLES20.glVertexAttribPointer(
                sizeHandle,
                1,
                GLES20.GL_FLOAT,
                false,
                STRIDE_BYTES,
                buffer
            )

            buffer.position(0)

            GLES20.glDrawArrays(
                GLES20.GL_POINTS,
                0,
                PARTICLE_COUNT
            )

            GLES20.glDisableVertexAttribArray(
                positionHandle
            )

            GLES20.glDisableVertexAttribArray(
                glowHandle
            )

            GLES20.glDisableVertexAttribArray(
                sizeHandle
            )
        }

        // Explosão provocada pelo toque.
        fun explode() {

            burstActive = true
            burstAge = 0f

            for (i in 0 until PARTICLE_COUNT) {

                val index = i * 3

                var x = positions[index]
                var y = positions[index + 1]
                var z = positions[index + 2]

                var length =
                    sqrt(x * x + y * y + z * z)

                if (length < 0.001f) {
                    length = 1f
                    x = 0f
                    y = 1f
                    z = 0f
                }

                x /= length
                y /= length
                z /= length

                val force =
                    0.55f + random.nextFloat() * 0.9f

                // Direção principal para fora.
                velocities[index] =
                    x * force +
                        (random.nextFloat() - 0.5f) * 1.5f

                velocities[index + 1] =
                    y * force +
                        (random.nextFloat() - 0.5f) * 1.5f

                velocities[index + 2] =
                    z * force +
                        (random.nextFloat() - 0.5f) * 1.5f

                collisionGlow[i] = 1f
            }
        }

        // Atualiza a física das bolinhas.
        private fun updateParticles(dt: Float) {

            if (!burstActive) {

                // Movimento discreto durante o repouso.
                for (i in 0 until PARTICLE_COUNT) {

                    val index = i * 3
                    val phase = phases[i]

                    positions[index] =
                        basePositions[index] +
                            sin(elapsed * 1.2f + phase) * 0.009f

                    positions[index + 1] =
                        basePositions[index + 1] +
                            cos(elapsed * 0.9f + phase) * 0.009f

                    positions[index + 2] =
                        basePositions[index + 2] +
                            sin(elapsed + phase) * 0.009f
                }

                return
            }

            burstAge += dt

            for (i in 0 until PARTICLE_COUNT) {

                val index = i * 3

                if (burstAge < 1.25f) {

                    // As partículas continuam voando.
                    positions[index] +=
                        velocities[index] * dt

                    positions[index + 1] +=
                        velocities[index + 1] * dt

                    positions[index + 2] +=
                        velocities[index + 2] * dt

                    val damping = exp(-0.45f * dt)

                    velocities[index] *= damping
                    velocities[index + 1] *= damping
                    velocities[index + 2] *= damping

                } else {

                    // Depois da explosão, começam a voltar.
                    val spring = 3.2f

                    velocities[index] +=
                        (basePositions[index] -
                            positions[index]) * spring * dt

                    velocities[index + 1] +=
                        (basePositions[index + 1] -
                            positions[index + 1]) * spring * dt

                    velocities[index + 2] +=
                        (basePositions[index + 2] -
                            positions[index + 2]) * spring * dt

                    val damping = exp(-2.1f * dt)

                    velocities[index] *= damping
                    velocities[index + 1] *= damping
                    velocities[index + 2] *= damping

                    positions[index] +=
                        velocities[index] * dt

                    positions[index + 1] +=
                        velocities[index + 1] * dt

                    positions[index + 2] +=
                        velocities[index + 2] * dt
                }
            }

            // Colisões físicas entre as bolinhas.
            if (burstAge < 2.0f) {
                resolveCollisions()
            }

            // Finaliza o efeito e reorganiza a esfera.
            if (burstAge > 3.25f) {

                burstActive = false

                for (i in 0 until PARTICLE_COUNT) {

                    val index = i * 3

                    positions[index] =
                        basePositions[index]

                    positions[index + 1] =
                        basePositions[index + 1]

                    positions[index + 2] =
                        basePositions[index + 2]

                    velocities[index] = 0f
                    velocities[index + 1] = 0f
                    velocities[index + 2] = 0f
                }
            }
        }

        // Colisão entre duas partículas.
        private fun resolveCollisions() {

            val minimumDistance = 0.145f
            val minimumDistanceSquared =
                minimumDistance * minimumDistance

            for (i in 0 until PARTICLE_COUNT) {

                val a = i * 3

                for (j in i + 1 until PARTICLE_COUNT) {

                    val b = j * 3

                    val dx =
                        positions[a] - positions[b]

                    val dy =
                        positions[a + 1] - positions[b + 1]

                    val dz =
                        positions[a + 2] - positions[b + 2]

                    val distanceSquared =
                        dx * dx + dy * dy + dz * dz

                    if (
                        distanceSquared > 0.000001f &&
                        distanceSquared < minimumDistanceSquared
                    ) {

                        val distance =
                            sqrt(distanceSquared)

                        val nx = dx / distance
                        val ny = dy / distance
                        val nz = dz / distance

                        // Separam as partículas sobrepostas.
                        val overlap =
                            (minimumDistance - distance) * 0.5f

                        positions[a] += nx * overlap
                        positions[a + 1] += ny * overlap
                        positions[a + 2] += nz * overlap

                        positions[b] -= nx * overlap
                        positions[b + 1] -= ny * overlap
                        positions[b + 2] -= nz * overlap

                        // Calcula o movimento relativo.
                        val relativeVelocity =
                            (velocities[a] - velocities[b]) * nx +
                                (velocities[a + 1] -
                                    velocities[b + 1]) * ny +
                                (velocities[a + 2] -
                                    velocities[b + 2]) * nz

                        // Troca de impulso quando estão se aproximando.
                        if (relativeVelocity < 0f) {

                            val impulse =
                                -relativeVelocity * 0.85f

                            velocities[a] += nx * impulse
                            velocities[a + 1] += ny * impulse
                            velocities[a + 2] += nz * impulse

                            velocities[b] -= nx * impulse
                            velocities[b + 1] -= ny * impulse
                            velocities[b + 2] -= nz * impulse

                            // O impacto acende as duas partículas.
                            collisionGlow[i] = 1f
                            collisionGlow[j] = 1f
                        }
                    }
                }
            }
        }

        // Calcula o brilho e tamanho de cada bolinha.
        private fun prepareParticleData() {

            for (i in 0 until PARTICLE_COUNT) {

                val index = i * 3
                val dataIndex = i * STRIDE

                val phase = phases[i]

                val wave =
                    0.5f + 0.5f *
                        sin(elapsed * 1.4f + phase * 4f)

                val spark =
                    max(
                        0f,
                        sin(elapsed * 0.8f + phase * 9f) - 0.91f
                    ) * 5f

                collisionGlow[i] =
                    max(0f, collisionGlow[i] - 1.5f / 60f)

                var brightness =
                    0.16f +
                        wave * 0.30f +
                        spark * 0.55f +
                        collisionGlow[i] * 0.85f

                if (talking) {
                    brightness += 0.15f
                }

                if (burstActive) {
                    brightness +=
                        max(0f, 1f - burstAge / 2.5f) * 0.55f
                }

                brightness =
                    brightness.coerceIn(0f, 1.5f)

                val particleSize =
                    4.2f + brightness * 4.2f

                particleData[dataIndex] =
                    positions[index]

                particleData[dataIndex + 1] =
                    positions[index + 1]

                particleData[dataIndex + 2] =
                    positions[index + 2]

                particleData[dataIndex + 3] =
                    brightness

                particleData[dataIndex + 4] =
                    particleSize
            }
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
                    "MollySphere",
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
                    "MollySphere",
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
            uniform float uTalking;

            attribute vec3 aPosition;
            attribute float aGlow;
            attribute float aSize;

            varying float vGlow;

            void main() {

                vec4 position =
                    uMvp * vec4(aPosition, 1.0);

                gl_Position = position;

                float depthScale =
                    clamp(
                        3.0 / max(1.0, -position.z),
                        0.75,
                        1.35
                    );

                gl_PointSize =
                    aSize *
                    depthScale *
                    (1.0 + uTalking * 0.15);

                vGlow = aGlow;
            }
        """.trimIndent()

        private val FRAGMENT_SHADER = """
            precision mediump float;

            varying float vGlow;

            void main() {

                vec2 center =
                    gl_PointCoord - vec2(0.5);

                float distanceFromCenter =
                    length(center);

                float core =
                    1.0 - smoothstep(
                        0.08,
                        0.48,
                        distanceFromCenter
                    );

                float halo =
                    exp(-distanceFromCenter * 10.0) * 0.45;

                vec3 darkBlue =
                    vec3(0.015, 0.13, 0.32);

                vec3 cyan =
                    vec3(0.08, 0.78, 1.0);

                vec3 color =
                    mix(
                        darkBlue,
                        cyan,
                        clamp(vGlow, 0.0, 1.0)
                    );

                float alpha =
                    (core * 0.85 + halo) *
                    clamp(0.25 + vGlow * 0.75, 0.0, 1.0);

                gl_FragColor =
                    vec4(color, alpha);
            }
        """.trimIndent()
    }
}
