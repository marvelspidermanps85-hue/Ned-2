package com.portbay.prototype

import android.opengl.GLES20
import android.util.Log

class Prog {
    var id = 0
    val u = HashMap<String, Int>()

    companion object {
        const val VS = """
            uniform mat4 uMVP; uniform mat4 uModel; uniform vec3 uEye;
            attribute vec3 aPos; attribute vec3 aNrm; attribute vec2 aUV; attribute vec3 aCol;
            varying vec3 vN; varying vec2 vUV; varying vec3 vCol; varying vec3 vW;
            void main(){
                vec4 w = uModel*vec4(aPos,1.0);
                vW = w.xyz - uEye;
                vN = (uModel*vec4(aNrm,0.0)).xyz;
                vUV = aUV; vCol = aCol;
                gl_Position = uMVP*vec4(aPos,1.0);
            }"""
        const val FS = """
            #ifdef GL_FRAGMENT_PRECISION_HIGH
            precision highp float;
            #else
            precision mediump float;
            #endif
            uniform sampler2D uTex; uniform float uUseTex; uniform vec4 uColor;
            uniform vec3 uSun; uniform vec3 uSunCol; uniform vec3 uAmbSky; uniform vec3 uAmbGround;
            uniform vec3 uFog; uniform float uFogDensity;
            uniform float uSpec; uniform float uGloss; uniform float uTwo; uniform float uUnlit;
            varying vec3 vN; varying vec2 vUV; varying vec3 vCol; varying vec3 vW;
            void main(){
                vec4 base = vec4(vCol,1.0)*uColor;
                if(uUseTex>0.5) base *= texture2D(uTex,vUV);
                if(uUnlit>0.5){ gl_FragColor = vec4(base.rgb, base.a); return; }
                vec3 N = normalize(vN);
                vec3 V = normalize(-vW);
                float ndl = dot(N,uSun);
                ndl = uTwo>0.5 ? abs(ndl) : max(ndl,0.0);
                vec3 amb = mix(uAmbGround,uAmbSky,N.y*0.5+0.5);
                vec3 col = base.rgb*(amb + uSunCol*ndl);
                if(uSpec>0.0){
                    vec3 H = normalize(uSun+V);
                    float sp = pow(max(dot(N,H),0.0), uGloss)*uSpec;
                    float fres = pow(1.0-max(dot(N,V),0.0),3.0);
                    vec3 R = reflect(-V,N);
                    vec3 env = mix(uAmbGround*1.1, uAmbSky*1.5, clamp(R.y*0.8+0.5,0.0,1.0));
                    col += uSunCol*sp + env*fres*uSpec*0.9 + env*uSpec*0.12;
                }
                float d = length(vW);
                float f = 1.0 - exp(-pow(d*uFogDensity,2.0));
                col = mix(col, uFog, clamp(f,0.0,1.0));
                gl_FragColor = vec4(col, base.a);
            }"""
    }

    private fun compile(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src); GLES20.glCompileShader(s)
        val ok = IntArray(1); GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) Log.e("PortBay", "Shader error: " + GLES20.glGetShaderInfoLog(s))
        return s
    }

    fun build() {
        id = GLES20.glCreateProgram()
        GLES20.glAttachShader(id, compile(GLES20.GL_VERTEX_SHADER, VS))
        GLES20.glAttachShader(id, compile(GLES20.GL_FRAGMENT_SHADER, FS))
        GLES20.glBindAttribLocation(id, 0, "aPos"); GLES20.glBindAttribLocation(id, 1, "aNrm")
        GLES20.glBindAttribLocation(id, 2, "aUV"); GLES20.glBindAttribLocation(id, 3, "aCol")
        GLES20.glLinkProgram(id)
        val ok = IntArray(1); GLES20.glGetProgramiv(id, GLES20.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) Log.e("PortBay", "Link error: " + GLES20.glGetProgramInfoLog(id))
        for (n in listOf("uMVP", "uModel", "uTex", "uUseTex", "uColor", "uSun", "uSunCol", "uAmbSky", "uAmbGround",
            "uFog", "uFogDensity", "uEye", "uSpec", "uGloss", "uTwo", "uUnlit"))
            u[n] = GLES20.glGetUniformLocation(id, n)
    }

    fun loc(n: String) = u[n] ?: -1
}
