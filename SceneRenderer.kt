package com.portbay.prototype

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.util.Log
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

class SceneRenderer(private val ctx: Context, private val game: GameState) : GLSurfaceView.Renderer {
    private val prog = Prog()
    private val proj = FloatArray(16); private val view = FloatArray(16); private val vp = FloatArray(16)
    private val model = FloatArray(16); private val mvp = FloatArray(16); private val tmp = FloatArray(16)
    private val ident = FloatArray(16)

    private var world: World? = null
    private var groundMesh: GpuMesh? = null; private var roadMesh: GpuMesh? = null; private var sideMesh: GpuMesh? = null
    private var facadeMesh: GpuMesh? = null; private var propsMesh: GpuMesh? = null; private var skyMesh: GpuMesh? = null
    private var blobMesh: GpuMesh? = null
    private var texAsphalt = 0; private var texFacade = 0; private var texGrain = 0; private var texBlob = 0

    private class CarPart(val mesh: GpuMesh, val tex: Int, val g: ModelGroup)
    private val carParts = ArrayList<CarPart>()
    private var fallbackCar: GpuMesh? = null
    private var modelGroups: List<ModelGroup>? = null
    private var viewW = 1; private var viewH = 1
    private var lastNs = 0L; private var clock = 0f

    private val sun = floatArrayOf(0.45f, 0.78f, 0.42f)
    private val white = floatArrayOf(1f, 1f, 1f, 1f)
    private val fogColor = floatArrayOf(0.74f, 0.81f, 0.90f)

    init { Matrix.setIdentityM(ident, 0) }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(fogColor[0], fogColor[1], fogColor[2], 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        prog.build()
        val l = sqrt(sun[0] * sun[0] + sun[1] * sun[1] + sun[2] * sun[2]); for (i in 0..2) sun[i] /= l

        texAsphalt = Textures.upload(Textures.asphalt())
        texFacade = Textures.upload(Textures.facade())
        texGrain = Textures.upload(Textures.grain())
        texBlob = Textures.upload(Textures.blob(), repeat = false, mips = false)

        if (world == null) world = World(game.track)
        val w = world!!
        groundMesh = GpuMesh.upload(w.ground); roadMesh = GpuMesh.upload(w.road); sideMesh = GpuMesh.upload(w.side)
        facadeMesh = GpuMesh.upload(w.facades); propsMesh = GpuMesh.upload(w.props)

        val sky = MeshBuilder(8)
        val top = Col(0.28f, 0.48f, 0.84f); val hor = Col(fogColor[0], fogColor[1], fogColor[2])
        fun sv(x: Float, y: Float, c: Col) = sky.vert(x, y, 0.999f, 0f, 1f, 0f, 0f, 0f, c)
        sv(-1f, -1f, hor); sv(1f, -1f, hor); sv(1f, 0.1f, hor); sv(-1f, -1f, hor); sv(1f, 0.1f, hor); sv(-1f, 0.1f, hor)
        sv(-1f, 0.1f, hor); sv(1f, 0.1f, hor); sv(1f, 1f, top); sv(-1f, 0.1f, hor); sv(1f, 1f, top); sv(-1f, 1f, top)
        skyMesh = GpuMesh.upload(sky)
        val blob = MeshBuilder(8)
        val n = Col(1f, 1f, 1f)
        blob.vert(-1f, 0f, -1f, 0f, 1f, 0f, 0f, 0f, n); blob.vert(1f, 0f, -1f, 0f, 1f, 0f, 1f, 0f, n); blob.vert(1f, 0f, 1f, 0f, 1f, 0f, 1f, 1f, n)
        blob.vert(-1f, 0f, -1f, 0f, 1f, 0f, 0f, 0f, n); blob.vert(1f, 0f, 1f, 0f, 1f, 0f, 1f, 1f, n); blob.vert(-1f, 0f, 1f, 0f, 1f, 0f, 0f, 1f, n)
        blobMesh = GpuMesh.upload(blob)

        loadCar()
        game.stats = "${w.buildingCount} buildings, ${w.treeCount} trees"
        lastNs = 0L
    }

    private fun loadCar() {
        carParts.clear()
        try {
            if (modelGroups == null) modelGroups = ModelLoader.load(ctx, "bmw")
            val cache = HashMap<String, Int>()
            for (g in modelGroups!!) {
                var tex = 0
                if (g.texture.isNotEmpty()) {
                    tex = cache.getOrPut(g.texture) { Textures.fromAsset(ctx, "models/" + g.texture) }
                }
                carParts.add(CarPart(GpuMesh.upload(g.data, g.vertexCount), tex, g))
            }
            game.modelOk = true
            game.status = "BMW M3 GTR model loaded (${carParts.size} material groups)"
        } catch (e: Throwable) {
            Log.e("PortBay", "Car model failed", e)
            game.modelOk = false
            game.status = "MODEL LOAD FAILED – placeholder box car"
            val b = MeshBuilder(64)
            b.box(0f, 0.25f, 0f, 0.9f, 0.6f, 2.2f, 0f, 1f, Col(0.1f, 0.2f, 0.6f))
            b.box(0f, 0.85f, -0.2f, 0.75f, 0.45f, 1.1f, 0f, 1f, Col(0.6f, 0.7f, 0.8f))
            fallbackCar = GpuMesh.upload(b)
        }
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        viewW = w; viewH = h
        GLES20.glViewport(0, 0, w, h)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        var dt = if (lastNs == 0L) 0.016f else ((now - lastNs) / 1e9f)
        lastNs = now
        dt = dt.coerceIn(0.001f, 0.05f)
        clock += dt
        game.update(dt)
        game.cam.update(dt, game.car, game.brake, clock)

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val cam = game.cam
        Matrix.perspectiveM(proj, 0, cam.fov, viewW.toFloat() / viewH, 0.3f, 1100f)
        Matrix.setLookAtM(view, 0, cam.eye[0], cam.eye[1], cam.eye[2], cam.look[0], cam.look[1], cam.look[2], 0f, 1f, 0f)
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0)

        GLES20.glUseProgram(prog.id)
        GLES20.glUniform3f(prog.loc("uSun"), sun[0], sun[1], sun[2])
        GLES20.glUniform3f(prog.loc("uSunCol"), 0.95f, 0.88f, 0.74f)
        GLES20.glUniform3f(prog.loc("uAmbSky"), 0.46f, 0.55f, 0.68f)
        GLES20.glUniform3f(prog.loc("uAmbGround"), 0.30f, 0.29f, 0.26f)
        GLES20.glUniform3f(prog.loc("uFog"), fogColor[0], fogColor[1], fogColor[2])
        GLES20.glUniform1f(prog.loc("uFogDensity"), 1f / 780f)
        GLES20.glUniform3f(prog.loc("uEye"), cam.eye[0], cam.eye[1], cam.eye[2])
        GLES20.glUniform1i(prog.loc("uTex"), 0)

        // sky
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        draw(skyMesh!!, ident, ident, white, 0, unlit = 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)

        // static world
        draw(groundMesh!!, ident, vp, white, texGrain, spec = 0f)
        draw(roadMesh!!, ident, vp, white, texAsphalt, spec = 0.25f, gloss = 30f)
        draw(sideMesh!!, ident, vp, white, 0)
        draw(facadeMesh!!, ident, vp, white, texFacade, spec = 0.12f, gloss = 24f)
        draw(propsMesh!!, ident, vp, white, 0)

        drawCar()
    }

    private fun carMatrix(): FloatArray {
        val c = game.car
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, c.x, 0.0f, c.z)
        Matrix.rotateM(model, 0, Math.toDegrees(c.heading.toDouble()).toFloat(), 0f, 1f, 0f)
        Matrix.rotateM(model, 0, c.roll, 0f, 0f, 1f)
        Matrix.rotateM(model, 0, c.pitch, 1f, 0f, 0f)
        return model
    }

    private fun drawCar() {
        val c = game.car
        // blob shadow
        GLES20.glEnable(GLES20.GL_BLEND); GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDepthMask(false)
        Matrix.setIdentityM(tmp, 0)
        Matrix.translateM(tmp, 0, c.x, 0.06f, c.z)
        Matrix.rotateM(tmp, 0, Math.toDegrees(c.heading.toDouble()).toFloat(), 0f, 1f, 0f)
        Matrix.scaleM(tmp, 0, 1.35f, 1f, 2.9f)
        val shadow = tmp.copyOf()
        draw(blobMesh!!, shadow, vp, floatArrayOf(1f, 1f, 1f, 0.85f), texBlob, unlit = 1f)
        GLES20.glDepthMask(true); GLES20.glDisable(GLES20.GL_BLEND)

        val m = carMatrix().copyOf()
        if (carParts.isEmpty()) {
            fallbackCar?.let { draw(it, m, vp, white, 0, spec = 0.4f, gloss = 40f, two = 0f) }
            return
        }
        val glass = ArrayList<CarPart>()
        for (p in carParts) {
            val n = p.g.name
            if (n.contains("Glass") || n.contains("glass")) { glass.add(p); continue }
            val col = if (p.tex != 0) white else floatArrayOf(p.g.r, p.g.g, p.g.b, 1f)
            val paint = n.contains("Carpaint")
            val shiny = paint || n.contains("Disk") || n.contains("Lights")
            draw(p.mesh, m, vp, col, p.tex, spec = if (paint) 0.9f else if (shiny) 0.5f else 0.12f,
                gloss = if (paint) 70f else 30f, two = 0f)
        }
        GLES20.glEnable(GLES20.GL_BLEND); GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDepthMask(false)
        for (p in glass) {
            val red = p.g.name.contains("red")
            val col = if (red) floatArrayOf(0.85f, 0.05f, 0.05f, if (c.brakeLight) 0.95f else 0.6f) else floatArrayOf(0.35f, 0.45f, 0.55f, 0.38f)
            draw(p.mesh, m, vp, col, 0, spec = 0.9f, gloss = 90f, two = 1f)
        }
        GLES20.glDepthMask(true); GLES20.glDisable(GLES20.GL_BLEND)
    }

    private fun draw(m: GpuMesh, modelM: FloatArray, vpM: FloatArray, color: FloatArray, tex: Int,
                     spec: Float = 0f, gloss: Float = 16f, two: Float = 1f, unlit: Float = 0f) {
        if (vpM === ident) System.arraycopy(ident, 0, mvp, 0, 16) else Matrix.multiplyMM(mvp, 0, vpM, 0, modelM, 0)
        GLES20.glUniformMatrix4fv(prog.loc("uMVP"), 1, false, mvp, 0)
        GLES20.glUniformMatrix4fv(prog.loc("uModel"), 1, false, modelM, 0)
        GLES20.glUniform4f(prog.loc("uColor"), color[0], color[1], color[2], color[3])
        GLES20.glUniform1f(prog.loc("uSpec"), spec); GLES20.glUniform1f(prog.loc("uGloss"), gloss)
        GLES20.glUniform1f(prog.loc("uTwo"), two); GLES20.glUniform1f(prog.loc("uUnlit"), unlit)
        if (tex != 0) {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
            GLES20.glUniform1f(prog.loc("uUseTex"), 1f)
        } else GLES20.glUniform1f(prog.loc("uUseTex"), 0f)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, m.vbo)
        val stride = FLOATS_PER_VERT * 4
        GLES20.glEnableVertexAttribArray(0); GLES20.glVertexAttribPointer(0, 3, GLES20.GL_FLOAT, false, stride, 0)
        GLES20.glEnableVertexAttribArray(1); GLES20.glVertexAttribPointer(1, 3, GLES20.GL_FLOAT, false, stride, 12)
        GLES20.glEnableVertexAttribArray(2); GLES20.glVertexAttribPointer(2, 2, GLES20.GL_FLOAT, false, stride, 24)
        GLES20.glEnableVertexAttribArray(3); GLES20.glVertexAttribPointer(3, 3, GLES20.GL_FLOAT, false, stride, 32)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, m.count)
    }
}
