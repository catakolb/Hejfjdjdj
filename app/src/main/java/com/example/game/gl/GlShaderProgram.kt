package com.example.game.gl

import android.opengl.GLES20
import android.util.Log

/**
 * Lit 3D PBR-inspired OpenGL ES 2.0 shader program supporting:
 * - Directional sunlight + hemisphere sky/ground ambient lighting
 * - Blinn-Phong metallic clearcoat specular highlights
 * - Optional 2D texture sampling with UV tiling
 * - Emissive glow + automatic night-time window illumination boost
 * - Smooth horizon atmospheric distance fog
 */
class LitShaderProgram {
    val programId: Int
    val aPosition: Int
    val aNormal: Int
    val aTexCoord: Int

    val uMvpMatrix: Int
    val uModelMatrix: Int
    val uCameraPos: Int
    val uSunDir: Int
    val uSunColor: Int
    val uSkyAmbient: Int
    val uGroundAmbient: Int
    val uBaseColor: Int
    val uEmissive: Int
    val uSpecularStrength: Int
    val uShininess: Int
    val uUseTexture: Int
    val uUvScale: Int
    val uTexture: Int
    val uNightWindowGlow: Int
    val uFogColor: Int
    val uFogStart: Int
    val uFogEnd: Int

    init {
        programId = compileProgram(VERTEX_SRC, FRAGMENT_SRC)
        aPosition = GLES20.glGetAttribLocation(programId, "aPosition")
        aNormal = GLES20.glGetAttribLocation(programId, "aNormal")
        aTexCoord = GLES20.glGetAttribLocation(programId, "aTexCoord")

        uMvpMatrix = GLES20.glGetUniformLocation(programId, "uMvpMatrix")
        uModelMatrix = GLES20.glGetUniformLocation(programId, "uModelMatrix")
        uCameraPos = GLES20.glGetUniformLocation(programId, "uCameraPos")
        uSunDir = GLES20.glGetUniformLocation(programId, "uSunDir")
        uSunColor = GLES20.glGetUniformLocation(programId, "uSunColor")
        uSkyAmbient = GLES20.glGetUniformLocation(programId, "uSkyAmbient")
        uGroundAmbient = GLES20.glGetUniformLocation(programId, "uGroundAmbient")
        uBaseColor = GLES20.glGetUniformLocation(programId, "uBaseColor")
        uEmissive = GLES20.glGetUniformLocation(programId, "uEmissive")
        uSpecularStrength = GLES20.glGetUniformLocation(programId, "uSpecularStrength")
        uShininess = GLES20.glGetUniformLocation(programId, "uShininess")
        uUseTexture = GLES20.glGetUniformLocation(programId, "uUseTexture")
        uUvScale = GLES20.glGetUniformLocation(programId, "uUvScale")
        uTexture = GLES20.glGetUniformLocation(programId, "uTexture")
        uNightWindowGlow = GLES20.glGetUniformLocation(programId, "uNightWindowGlow")
        uFogColor = GLES20.glGetUniformLocation(programId, "uFogColor")
        uFogStart = GLES20.glGetUniformLocation(programId, "uFogStart")
        uFogEnd = GLES20.glGetUniformLocation(programId, "uFogEnd")
    }

    companion object {
        private const val VERTEX_SRC = """
            uniform mat4 uMvpMatrix;
            uniform mat4 uModelMatrix;
            uniform vec2 uUvScale;

            attribute vec3 aPosition;
            attribute vec3 aNormal;
            attribute vec2 aTexCoord;

            varying vec3 vWorldPos;
            varying vec3 vWorldNormal;
            varying vec2 vTexCoord;

            void main() {
                vec4 worldPos = uModelMatrix * vec4(aPosition, 1.0);
                vWorldPos = worldPos.xyz;
                vWorldNormal = normalize((uModelMatrix * vec4(aNormal, 0.0)).xyz);
                vTexCoord = aTexCoord * uUvScale;
                gl_Position = uMvpMatrix * vec4(aPosition, 1.0);
            }
        """

        private const val FRAGMENT_SRC = """
            precision mediump float;

            uniform vec3 uCameraPos;
            uniform vec3 uSunDir;
            uniform vec3 uSunColor;
            uniform vec3 uSkyAmbient;
            uniform vec3 uGroundAmbient;
            uniform vec4 uBaseColor;
            uniform vec3 uEmissive;
            uniform float uSpecularStrength;
            uniform float uShininess;
            uniform float uUseTexture;
            uniform sampler2D uTexture;
            uniform float uNightWindowGlow;
            uniform vec3 uFogColor;
            uniform float uFogStart;
            uniform float uFogEnd;

            varying vec3 vWorldPos;
            varying vec3 vWorldNormal;
            varying vec2 vTexCoord;

            void main() {
                vec4 texSample = (uUseTexture > 0.5) ? texture2D(uTexture, vTexCoord) : vec4(1.0);
                vec3 albedo = uBaseColor.rgb * texSample.rgb;
                float alpha = uBaseColor.a * texSample.a;

                vec3 N = normalize(vWorldNormal);
                vec3 L = normalize(uSunDir);
                vec3 V = normalize(uCameraPos - vWorldPos);
                vec3 H = normalize(L + V);

                // Hemisphere sky/ground ambient + directional diffuse
                float hemi = N.y * 0.5 + 0.5;
                vec3 ambient = mix(uGroundAmbient, uSkyAmbient, hemi);
                float ndotl = max(dot(N, L), 0.0);
                vec3 diffuse = uSunColor * ndotl;

                // Dual-lobe Clearcoat / metallic Blinn-Phong + Fresnel reflection vector sky sheen
                float specPrimary = pow(max(dot(N, H), 0.0), uShininess) * uSpecularStrength;
                float specBroad = pow(max(dot(N, H), 0.0), max(8.0, uShininess * 0.25)) * uSpecularStrength * 0.28;
                vec3 R = reflect(-V, N);
                float envHemi = clamp(R.y * 0.5 + 0.5, 0.0, 1.0);
                float horizonBand = pow(1.0 - abs(R.y), 4.0) * 0.45;
                vec3 envReflect = mix(uGroundAmbient * 0.8, uSkyAmbient * 1.85, envHemi) + uSunColor * horizonBand;
                float fresnel = pow(1.0 - max(dot(N, V), 0.0), 2.8) * uSpecularStrength * 0.52;
                vec3 specular = (uSunColor * (specPrimary + specBroad)) + (envReflect * fresnel);

                // Nighttime window emission uses texture luminance mask (alpha channel or bright pixels)
                float winMask = step(0.58, max(texSample.r, max(texSample.g, texSample.b))) * uNightWindowGlow;
                vec3 windowLight = texSample.rgb * winMask * 1.48;

                vec3 color = albedo * (ambient + diffuse) + specular + uEmissive + windowLight;

                // Atmospheric distance fog
                float dist = length(uCameraPos - vWorldPos);
                float fogFactor = clamp((dist - uFogStart) / max(1.0, (uFogEnd - uFogStart)), 0.0, 1.0);
                color = mix(color, uFogColor, fogFactor * fogFactor);

                gl_FragColor = vec4(color, alpha);
            }
        """

        fun compileProgram(vsSrc: String, fsSrc: String): Int {
            val vs = compileShader(GLES20.GL_VERTEX_SHADER, vsSrc)
            val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fsSrc)
            val prog = GLES20.glCreateProgram()
            GLES20.glAttachShader(prog, vs)
            GLES20.glAttachShader(prog, fs)
            GLES20.glLinkProgram(prog)
            val linkStatus = IntArray(1)
            GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linkStatus, 0)
            if (linkStatus[0] == 0) {
                Log.e("GlShaderProgram", "Link error: ${GLES20.glGetProgramInfoLog(prog)}")
            }
            GLES20.glDeleteShader(vs)
            GLES20.glDeleteShader(fs)
            return prog
        }

        private fun compileShader(type: Int, src: String): Int {
            val id = GLES20.glCreateShader(type)
            GLES20.glShaderSource(id, src)
            GLES20.glCompileShader(id)
            val status = IntArray(1)
            GLES20.glGetShaderiv(id, GLES20.GL_COMPILE_STATUS, status, 0)
            if (status[0] == 0) {
                Log.e("GlShaderProgram", "Shader compile error: ${GLES20.glGetShaderInfoLog(id)}")
            }
            return id
        }
    }
}

/**
 * Unlit gradient / particle / sky dome shader for atmospheric skies, headlight beams,
 * tire smoke billboards, and glowing GPS light pillars.
 */
class SkyAndEffectShader {
    val programId: Int
    val aPosition: Int
    val aTexCoord: Int
    val uMvpMatrix: Int
    val uColorBottom: Int
    val uColorTop: Int
    val uUseTexture: Int
    val uTexture: Int

    init {
        programId = LitShaderProgram.compileProgram(VS, FS)
        aPosition = GLES20.glGetAttribLocation(programId, "aPosition")
        aTexCoord = GLES20.glGetAttribLocation(programId, "aTexCoord")
        uMvpMatrix = GLES20.glGetUniformLocation(programId, "uMvpMatrix")
        uColorBottom = GLES20.glGetUniformLocation(programId, "uColorBottom")
        uColorTop = GLES20.glGetUniformLocation(programId, "uColorTop")
        uUseTexture = GLES20.glGetUniformLocation(programId, "uUseTexture")
        uTexture = GLES20.glGetUniformLocation(programId, "uTexture")
    }

    companion object {
        private const val VS = """
            uniform mat4 uMvpMatrix;
            attribute vec3 aPosition;
            attribute vec2 aTexCoord;
            varying vec2 vUv;
            void main() {
                vUv = aTexCoord;
                gl_Position = uMvpMatrix * vec4(aPosition, 1.0);
            }
        """

        private const val FS = """
            precision mediump float;
            uniform vec4 uColorBottom;
            uniform vec4 uColorTop;
            uniform float uUseTexture;
            uniform sampler2D uTexture;
            varying vec2 vUv;
            void main() {
                vec4 grad = mix(uColorBottom, uColorTop, clamp(vUv.y, 0.0, 1.0));
                if (uUseTexture > 0.5) {
                    vec4 tex = texture2D(uTexture, vUv);
                    gl_FragColor = grad * tex;
                } else {
                    gl_FragColor = grad;
                }
            }
        """
    }
}
