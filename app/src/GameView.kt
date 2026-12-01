package com.partsez.flappykotlin

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowInsets
import java.util.Random
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

class GameView(context: Context) : SurfaceView(context), SurfaceHolder.Callback, Runnable {

    private enum class State { READY, PLAYING, PAUSED, OVER }

    private class Pipe(var x: Float, val gapTop: Float, val gap: Float) {
        var scored = false
    }

    private class Cloud(var x: Float, val yFrac: Float, val k: Float, val speed: Float)
    private class Building(val x: Int, val w: Int, val h: Int, val seed: Int)

    // ---- oýun sabitleri (logiki piksel birlikleri) ----
    private val worldW = 128f
    private var worldH = 280f
    private val gravity = 450f
    private val flapV = -140f
    private val maxFall = 210f
    private val capW = 26f
    private val capH = 10f
    private val bodyW = 22f
    private val spacing = 84f
    private val birdX = 36f
    private val strip = 192
    private val baseSpeed = 46f

    // ---- reňkler ----
    private val cK = 0xFF3B2A3A.toInt()
    private val cOrange = 0xFFF29A2E.toInt()
    private val cOrangeL = 0xFFFFC24B.toInt()
    private val cOrangeD = 0xFFC9661A.toInt()
    private val cEye = 0xFF222222.toInt()
    private val cBeak = 0xFFE8502A.toInt()
    private val cBeakL = 0xFFFF7A4A.toInt()
    private val cProp = 0xFF9AA3B5.toInt()
    private val cPropD = 0xFF3A3F55.toInt()
    private val cPipeOut = 0xFF1F3A1A.toInt()
    private val cPipe = 0xFF4DB838.toInt()
    private val cPipeL = 0xFF8BE05A.toInt()
    private val cPipeD = 0xFF2F8A2B.toInt()
    private val cCloud = 0xFFDDEEF5.toInt()
    private val cCloudSh = 0xFFA8C3DA.toInt()
    private val cInk = 0xFF2A2250.toInt()

    private val skyColors = intArrayOf(
        0xFF4F6FC4.toInt(), 0xFF6A78C4.toInt(), 0xFF8D74B5.toInt(), 0xFFD0788A.toInt(),
        0xFFE9876F.toInt(), 0xFFF59A68.toInt(), 0xFFF9AC62.toInt()
    )
    private val skyStops = floatArrayOf(0.14f, 0.26f, 0.36f, 0.46f, 0.58f, 0.70f, 1f)

    // ---- ýagdaý ----
    private val lock = Any()
    private var thread: Thread? = null

    @Volatile
    private var running = false
    private val prefs = context.getSharedPreferences("flappy_kotlin", Context.MODE_PRIVATE)
    private val sfx = SoundFx()
    private val music = MusicFx(context)
    private var musicOn = prefs.getBoolean("music", true)
    private var best = prefs.getInt("best", 0)
    private var soundOn = prefs.getBoolean("sound", true)

    private var state = State.READY
    private var score = 0
    private var birdY = 0f
    private var vy = 0f
    private var time = 0f
    private var overTime = 0f
    private var scrollFar = 0f
    private var scrollNear = 0f
    private var inited = false

    private val pipes = ArrayList<Pipe>()
    private val clouds = ArrayList<Cloud>()
    private val farCity = ArrayList<Building>()
    private val nearCity = ArrayList<Building>()
    private val rnd = Random(42)

    private var viewW = 0
    private var viewH = 0
    private var scale = 1f
    private val dens = resources.displayMetrics.density

    @Volatile
    private var topInset = 0

    // ---- boýag gurallary ----
    private val fill = Paint().apply { isAntiAlias = false; style = Paint.Style.FILL }
    private val ui = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint().apply {
        isAntiAlias = false
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        strokeJoin = Paint.Join.MITER
    }
    private val pauseBtn = RectF()
    private val soundBtn = RectF()
    private val musicBtn = RectF()
    private val emailBtn = RectF()
    private val tmpRect = RectF()
    private val tmpPath = Path()

    init {
        holder.addCallback(this)
        sfx.enabled = soundOn
        music.enabled = musicOn
        isFocusable = true
    }

    // =====================================================================
    //  Ömür tapgyry
    // =====================================================================

    override fun surfaceCreated(h: SurfaceHolder) {
        running = true
        music.start()
        thread = Thread(this, "flappy-loop").also { it.start() }
    }

    override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, hh: Int) {
        synchronized(lock) {
            viewW = w
            viewH = hh
            scale = w / worldW
            worldH = hh / scale
            if (!inited) {
                initWorld()
                inited = true
            }
        }
    }

    override fun surfaceDestroyed(h: SurfaceHolder) {
        running = false
        music.pause()
        try {
            thread?.join()
        } catch (e: InterruptedException) {
        }
        thread = null
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        val sb = insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
        val cut = insets.displayCutout?.safeInsetTop ?: 0
        topInset = max(sb, cut)
        return super.onApplyWindowInsets(insets)
    }

    fun pauseGame() {
        synchronized(lock) {
            if (state == State.PLAYING) state = State.PAUSED
        }
    }

    fun release() {
        sfx.release()
        music.release()
    }

    // =====================================================================
    //  Dünýäni taýýarlamak
    // =====================================================================

    private fun initWorld() {
        genCity(farCity, 60, 100, 12, 24)
        genCity(nearCity, 28, 62, 14, 28)
        clouds.clear()
        for (i in 0 until 6) {
            clouds.add(
                Cloud(
                    rnd.nextFloat() * (worldW + 40f), 0.05f + rnd.nextFloat() * 0.5f,
                    1f + rnd.nextFloat() * 1.3f, 4f + rnd.nextFloat() * 6f
                )
            )
        }
        resetToReady()
    }

    private fun genCity(list: ArrayList<Building>, minH: Int, maxH: Int, minW: Int, maxW: Int) {
        list.clear()
        var x = 0
        while (x < strip) {
            val w = minW + rnd.nextInt(maxW - minW + 1)
            val h = minH + rnd.nextInt(maxH - minH + 1)
            list.add(Building(x, min(w, strip - x), h, rnd.nextInt()))
            x += w
        }
    }

    private fun resetToReady() {
        pipes.clear()
        score = 0
        vy = 0f
        birdY = worldH * 0.42f
        state = State.READY
    }

    private fun startGame() {
        pipes.clear()
        score = 0
        state = State.PLAYING
        flap()
    }

    private fun flap() {
        vy = flapV
        sfx.flap()
    }

    private fun die() {
        state = State.OVER
        overTime = 0f
        vy = -60f
        sfx.hit()
        if (score > best) {
            best = score
            prefs.edit().putInt("best", best).apply()
        }
    }

    // =====================================================================
    //  Oýun toklary
    // =====================================================================

    override fun run() {
        var last = System.nanoTime()
        while (running) {
            val start = System.nanoTime()
            var dt = (start - last) / 1_000_000_000f
            last = start
            if (dt > 0.05f) dt = 0.05f

            var canvas: Canvas? = null
            try {
                canvas = try {
                    holder.lockHardwareCanvas()
                } catch (e: Exception) {
                    holder.lockCanvas()
                }
                val cv: Canvas? = canvas
                if (cv != null) {
                    synchronized(lock) {
                        if (viewW > 0 && inited) {
                            update(dt)
                            drawGame(cv)
                        }
                    }
                }
            } catch (e: Exception) {
            } finally {
                if (canvas != null) {
                    try {
                        holder.unlockCanvasAndPost(canvas)
                    } catch (e: Exception) {
                    }
                }
            }
            val elapsed = (System.nanoTime() - start) / 1_000_000L
            if (elapsed < 4) {
                try {
                    Thread.sleep(4 - elapsed)
                } catch (e: InterruptedException) {
                }
            }
        }
    }

    // =====================================================================
    //  Täzelenme
    // =====================================================================

    private fun currentSpeed() = baseSpeed + min(score, 40) * 0.3f

    private fun update(dt: Float) {
        if (state != State.PAUSED) time += dt
        when (state) {
            State.READY -> {
                scrollWorld(dt, 24f)
                birdY = worldH * 0.42f + sin(time * 4f) * 3f
                vy = 0f
            }
            State.PLAYING -> {
                val speed = currentSpeed()
                scrollWorld(dt, speed)
                vy = min(vy + gravity * dt, maxFall)
                birdY += vy * dt
                if (birdY < 0f) {
                    birdY = 0f
                    if (vy < 0f) vy = 0f
                }
                movePipes(dt, speed)
                if (collides()) die()
            }
            State.OVER -> {
                overTime += dt
                if (birdY < worldH + 30f) {
                    vy = min(vy + gravity * dt, maxFall * 1.5f)
                    birdY += vy * dt
                }
            }
            State.PAUSED -> {
            }
        }
    }

    private fun scrollWorld(dt: Float, speed: Float) {
        scrollFar += speed * 0.18f * dt
        scrollNear += speed * 0.40f * dt
        for (c in clouds) {
            c.x -= c.speed * dt * (speed / baseSpeed)
            if (c.x + 22f * c.k < 0f) c.x = worldW + rnd.nextFloat() * 30f
        }
    }

    private fun movePipes(dt: Float, speed: Float) {
        for (p in pipes) p.x -= speed * dt
        while (pipes.isNotEmpty() && pipes[0].x + capW < -2f) pipes.removeAt(0)
        while (pipes.isEmpty() || pipes[pipes.size - 1].x + spacing <= worldW + 10f) addPipe()
        for (p in pipes) {
            if (!p.scored && p.x + capW < birdX - 6f) {
                p.scored = true
                score++
                sfx.point()
            }
        }
    }

    private fun addPipe() {
        val gap = max(48f, 56f - score * 0.2f)
        val prev = if (pipes.isEmpty()) worldH * 0.38f else pipes[pipes.size - 1].gapTop
        val lo = max(26f, prev - 90f)
        val hi = max(lo, min(worldH - 26f - gap, prev + 90f))
        val top = lo + rnd.nextFloat() * (hi - lo)
        val x = if (pipes.isEmpty()) worldW + 10f else pipes[pipes.size - 1].x + spacing
        pipes.add(Pipe(x, top, gap))
    }

    private fun hit(l: Float, t: Float, r: Float, b: Float, x0: Float, y0: Float, x1: Float, y1: Float) =
        l < x1 && r > x0 && t < y1 && b > y0

    private fun collides(): Boolean {
        if (birdY + 10f >= worldH) return true
        val l = birdX - 5f
        val r = birdX + 9f
        val t = birdY + 1f
        val b = birdY + 9f
        for (p in pipes) {
            val bx0 = p.x + (capW - bodyW) / 2f
            val bx1 = bx0 + bodyW
            val topCapY = p.gapTop - capH
            val botCapY = p.gapTop + p.gap
            if (hit(l, t, r, b, p.x, topCapY, p.x + capW, p.gapTop)) return true
            if (hit(l, t, r, b, bx0, -100f, bx1, topCapY)) return true
            if (hit(l, t, r, b, p.x, botCapY, p.x + capW, botCapY + capH)) return true
            if (hit(l, t, r, b, bx0, botCapY + capH, bx1, worldH + 100f)) return true
        }
        return false
    }

    // =====================================================================
    //  Barmak
    // =====================================================================

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val a = e.actionMasked
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) {
            val i = e.actionIndex
            onTap(e.getX(i), e.getY(i))
        }
        return true
    }

    private fun openGmail() {
        val uri = Uri.parse("mailto:daykhanpro@gmail.com")
        try {
            val gmail = Intent(Intent.ACTION_SENDTO, uri)
            gmail.setPackage("com.google.android.gm")
            gmail.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(gmail)
        } catch (e: Exception) {
            try {
                val any = Intent(Intent.ACTION_SENDTO, uri)
                any.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(any)
            } catch (e2: Exception) {
            }
        }
    }

    private fun onTap(x: Float, y: Float) {
        synchronized(lock) {
            tmpRect.set(pauseBtn)
            tmpRect.inset(-8 * dens, -8 * dens)
            if (tmpRect.contains(x, y)) {
                if (state == State.PLAYING) state = State.PAUSED
                else if (state == State.PAUSED) state = State.PLAYING
                return
            }
            tmpRect.set(soundBtn)
            tmpRect.inset(-8 * dens, -8 * dens)
            if (tmpRect.contains(x, y)) {
                soundOn = !soundOn
                sfx.enabled = soundOn
                prefs.edit().putBoolean("sound", soundOn).apply()
                return
            }
            tmpRect.set(musicBtn)
            tmpRect.inset(-8 * dens, -8 * dens)
            if (tmpRect.contains(x, y)) {
                musicOn = !musicOn
                music.enabled = musicOn
                if (musicOn) music.start() else music.pause()
                prefs.edit().putBoolean("music", musicOn).apply()
                return
            }
            tmpRect.set(emailBtn)
            tmpRect.inset(-6 * dens, -6 * dens)
            if (tmpRect.contains(x, y)) {
                openGmail()
                return
            }
            when (state) {
                State.READY -> startGame()
                State.PLAYING -> flap()
                State.PAUSED -> state = State.PLAYING
                State.OVER -> if (overTime > 0.6f) resetToReady()
            }
            Unit
        }
    }

    // =====================================================================
    //  Çyzgy
    // =====================================================================

    /** Piksele ýapyşdyrylan gönüburçluk (gurşawyň pikseli boýunça tegelekleýär). */
    private fun rect(c: Canvas, color: Int, x: Float, y: Float, w: Float, h: Float) {
        fill.color = color
        val l = (x * scale).roundToInt() / scale
        val t = (y * scale).roundToInt() / scale
        val r = ((x + w) * scale).roundToInt() / scale
        val b = ((y + h) * scale).roundToInt() / scale
        c.drawRect(l, t, r, b, fill)
    }

    private fun drawGame(c: Canvas) {
        c.drawColor(Color.BLACK)
        c.save()
        c.scale(scale, scale)
        drawSky(c)
        for (cl in clouds) drawCloud(c, cl.x, cl.yFrac * worldH, cl.k)
        drawCity(c, farCity, scrollFar, 0xFF8A5C86.toInt(), 0xFFA3708F.toInt(), 0xFFFFB878.toInt(), 0xFFB57A8E.toInt())
        drawCity(c, nearCity, scrollNear, 0xFF3F2E56.toInt(), 0xFF54406C.toInt(), 0xFFFFC46B.toInt(), 0xFF6F86D6.toInt())
        drawPipes(c)
        drawBird(c)
        c.restore()

        if (state == State.OVER && overTime < 0.15f) {
            ui.style = Paint.Style.FILL
            ui.color = Color.argb((180 * (1f - overTime / 0.15f)).toInt(), 255, 255, 255)
            c.drawRect(0f, 0f, viewW.toFloat(), viewH.toFloat(), ui)
        }
        drawHud(c)
        drawOverlay(c)
    }

    private fun drawSky(c: Canvas) {
        var y0 = 0f
        for (i in skyColors.indices) {
            val y1 = worldH * skyStops[i]
            rect(c, skyColors[i], 0f, y0, worldW, y1 - y0 + 0.5f)
            y0 = y1
        }
    }

    private fun drawCloud(c: Canvas, x: Float, y: Float, k: Float) {
        rect(c, cCloudSh, x, y + 4f * k, 20f * k, 2f * k)
        rect(c, cCloud, x, y + 2f * k, 20f * k, 2f * k)
        rect(c, cCloud, x + 3f * k, y, 6f * k, 2f * k)
        rect(c, cCloud, x + 9f * k, y - k, 6f * k, 3f * k)
    }

    private fun drawCity(
        c: Canvas, list: List<Building>, scroll: Float,
        color: Int, roof: Int, lit: Int, blue: Int
    ) {
        var base = -(scroll % strip)
        while (base < worldW) {
            for (b in list) {
                val bx = base + b.x
                if (bx > worldW || bx + b.w < 0f) continue
                val top = worldH - b.h
                rect(c, color, bx, top, b.w.toFloat(), b.h.toFloat() + 2f)
                rect(c, roof, bx, top, b.w.toFloat(), 1f)
                if ((b.seed and 7) == 0) rect(c, color, bx + b.w / 2f, top - 6f, 1f, 6f)
                var j = 0
                var wy = top + 4f
                while (wy < worldH - 2f) {
                    var i = 0
                    var wx = bx + 3f
                    while (wx + 2f < bx + b.w) {
                        val v = (b.seed ushr ((i * 5 + j * 3) and 31)) and 7
                        if (v == 0) rect(c, lit, wx, wy, 2f, 3f)
                        else if (v == 1) rect(c, blue, wx, wy, 2f, 3f)
                        i++
                        wx += 5f
                    }
                    j++
                    wy += 6f
                }
            }
            base += strip
        }
    }

    private fun drawPipes(c: Canvas) {
        for (p in pipes) {
            val topCapY = p.gapTop - capH
            val botCapY = p.gapTop + p.gap
            val bx = p.x + (capW - bodyW) / 2f
            pipeBody(c, bx, -2f, topCapY + 1f)
            pipeCap(c, p.x, topCapY)
            pipeBody(c, bx, botCapY + capH - 1f, worldH + 2f)
            pipeCap(c, p.x, botCapY)
        }
    }

    private fun pipeBody(c: Canvas, x: Float, y0: Float, y1: Float) {
        val h = y1 - y0
        rect(c, cPipeOut, x, y0, bodyW, h)
        rect(c, cPipe, x + 1f, y0, bodyW - 2f, h)
        rect(c, cPipeL, x + 3f, y0, 3f, h)
        rect(c, cPipeD, x + bodyW - 6f, y0, 4f, h)
    }

    private fun pipeCap(c: Canvas, x: Float, y: Float) {
        rect(c, cPipeOut, x, y, capW, capH)
        rect(c, cPipe, x + 1f, y + 1f, capW - 2f, capH - 2f)
        rect(c, cPipeL, x + 3f, y + 1f, 4f, capH - 2f)
        rect(c, cPipeD, x + capW - 8f, y + 1f, 5f, capH - 2f)
    }

    private val hw = intArrayOf(3, 5, 6, 7, 7, 7, 7, 6, 5, 3)

    private fun drawBird(c: Canvas) {
        val cx = birdX
        val by = birdY

        // yzyndan gelýän çyzyklar
        if (state == State.PLAYING || state == State.READY) {
            val off = (time * 40f) % 5f
            for (i in 0 until 3) {
                rect(c, 0xB0FFF3E6.toInt(), cx - 16f - i * 5f - off, by + 2f + i * 3f, 5f, 1f)
            }
        }

        val ang = if (state == State.READY) 0f else (vy * 0.11f).coerceIn(-22f, 40f)
        c.save()
        c.rotate(ang, cx, by + 5f)

        // guýruk
        rect(c, cK, cx - 10f, by + 2f, 4f, 4f)
        rect(c, cOrange, cx - 9f, by + 3f, 3f, 2f)

        // bedeni
        for (i in hw.indices) rect(c, cK, cx - hw[i], by + i, hw[i] * 2f, 1f)
        for (i in 1..8) {
            val h2 = hw[i] - 1
            val col = if (i <= 2) cOrangeL else if (i >= 7) cOrangeD else cOrange
            rect(c, col, cx - h2, by + i, h2 * 2f, 1f)
        }

        // ganat
        rect(c, cK, cx - 6f, by + 4f, 6f, 3f)
        rect(c, cOrangeL, cx - 5f, by + 5f, 4f, 1f)

        // göz
        rect(c, cK, cx + 1f, by + 2f, 5f, 5f)
        rect(c, Color.WHITE, cx + 2f, by + 3f, 3f, 3f)
        rect(c, cEye, cx + 3f, by + 4f, 2f, 2f)

        // dumşuk
        rect(c, cK, cx + 6f, by + 5f, 5f, 4f)
        rect(c, cBeak, cx + 7f, by + 6f, 3f, 2f)
        rect(c, cBeakL, cx + 7f, by + 6f, 3f, 1f)

        // pereň
        rect(c, cPropD, cx - 1f, by - 4f, 2f, 4f)
        val wide = ((time * 30f).toInt() and 1) == 0
        val half = if (wide) 9f else 4f
        rect(c, cProp, cx - half, by - 5f, half * 2f, 1f)
        rect(c, cPropD, cx - half, by - 4f, half * 2f, 1f)

        c.restore()
    }

    // ---------------------- HUD ----------------------

    private fun drawText(
        c: Canvas, s: String, x: Float, baseline: Float, sizeDp: Float,
        fillColor: Int, strokeColor: Int, align: Paint.Align = Paint.Align.CENTER
    ) {
        textPaint.textSize = sizeDp * dens
        textPaint.textAlign = align
        textPaint.style = Paint.Style.STROKE
        textPaint.strokeWidth = sizeDp * dens * 0.22f
        textPaint.color = strokeColor
        c.drawText(s, x, baseline, textPaint)
        textPaint.style = Paint.Style.FILL
        textPaint.color = fillColor
        c.drawText(s, x, baseline, textPaint)
    }

    private fun drawHud(c: Canvas) {
        val pad = 14 * dens
        val topY = max(topInset.toFloat(), 24 * dens) + 8 * dens
        drawText(c, "DAYKHAN", pad, topY + 24 * dens, 18f, 0xFF8FE3FF.toInt(), cInk, Paint.Align.LEFT)
        drawText(c, "PRO", pad, topY + 48 * dens, 18f, 0xFFFFA85A.toInt(), cInk, Paint.Align.LEFT)
        val mail = "Coder: daykhanpro@gmail.com"
        drawText(c, mail, pad, topY + 68 * dens, 10f, Color.WHITE, cInk, Paint.Align.LEFT)
        emailBtn.set(pad, topY + 52 * dens, pad + textPaint.measureText(mail), topY + 74 * dens)
        drawText(c, "UTUK: $score", viewW / 2f, topY + 32 * dens, 20f, Color.WHITE, cInk)

        val bs = 40 * dens
        pauseBtn.set(viewW - pad - bs, topY, viewW - pad, topY + bs)
        soundBtn.set(pauseBtn.left, topY + bs + 8 * dens, pauseBtn.right, topY + 2 * bs + 8 * dens)
        musicBtn.set(soundBtn.left, soundBtn.bottom + 8 * dens, soundBtn.right, soundBtn.bottom + 8 * dens + bs)
        drawButton(c, pauseBtn)
        drawButton(c, soundBtn)
        drawButton(c, musicBtn)

        // pauza nyşany
        val px = pauseBtn.centerX()
        val py = pauseBtn.centerY()
        ui.style = Paint.Style.FILL
        ui.color = Color.WHITE
        if (state == State.PAUSED) {
            tmpPath.reset()
            tmpPath.moveTo(px - 5 * dens, py - 9 * dens)
            tmpPath.lineTo(px + 8 * dens, py)
            tmpPath.lineTo(px - 5 * dens, py + 9 * dens)
            tmpPath.close()
            c.drawPath(tmpPath, ui)
        } else {
            c.drawRect(px - 8 * dens, py - 8 * dens, px - 3 * dens, py + 8 * dens, ui)
            c.drawRect(px + 3 * dens, py - 8 * dens, px + 8 * dens, py + 8 * dens, ui)
        }

        // ses nyşany
        val sx = soundBtn.centerX()
        val sy = soundBtn.centerY()
        c.drawRect(sx - 10 * dens, sy - 4 * dens, sx - 5 * dens, sy + 4 * dens, ui)
        tmpPath.reset()
        tmpPath.moveTo(sx - 5 * dens, sy - 4 * dens)
        tmpPath.lineTo(sx + 1 * dens, sy - 9 * dens)
        tmpPath.lineTo(sx + 1 * dens, sy + 9 * dens)
        tmpPath.lineTo(sx - 5 * dens, sy + 4 * dens)
        tmpPath.close()
        c.drawPath(tmpPath, ui)
        ui.style = Paint.Style.STROKE
        ui.strokeCap = Paint.Cap.ROUND
        ui.strokeWidth = 2 * dens
        if (soundOn) {
            tmpRect.set(sx - 4 * dens, sy - 5 * dens, sx + 6 * dens, sy + 5 * dens)
            c.drawArc(tmpRect, -50f, 100f, false, ui)
            tmpRect.set(sx - 6 * dens, sy - 9 * dens, sx + 11 * dens, sy + 9 * dens)
            c.drawArc(tmpRect, -50f, 100f, false, ui)
        } else {
            ui.color = 0xFFFF6B5A.toInt()
            c.drawLine(sx + 4 * dens, sy - 5 * dens, sx + 12 * dens, sy + 5 * dens, ui)
            c.drawLine(sx + 4 * dens, sy + 5 * dens, sx + 12 * dens, sy - 5 * dens, ui)
        }

        // saz nyşany
        val mx = musicBtn.centerX()
        val my = musicBtn.centerY()
        ui.style = Paint.Style.FILL
        ui.color = Color.WHITE
        tmpRect.set(mx - 8 * dens, my + 2 * dens, mx + 1 * dens, my + 9 * dens)
        c.drawOval(tmpRect, ui)
        c.drawRect(mx - 1 * dens, my - 10 * dens, mx + 1 * dens, my + 6 * dens, ui)
        ui.style = Paint.Style.STROKE
        ui.strokeCap = Paint.Cap.ROUND
        ui.strokeWidth = 2 * dens
        c.drawLine(mx + 1 * dens, my - 9 * dens, mx + 8 * dens, my - 3 * dens, ui)
        if (!musicOn) {
            ui.color = 0xFFFF6B5A.toInt()
            c.drawLine(mx + 4 * dens, my - 5 * dens, mx + 12 * dens, my + 5 * dens, ui)
            c.drawLine(mx + 4 * dens, my + 5 * dens, mx + 12 * dens, my - 5 * dens, ui)
        }
        ui.style = Paint.Style.FILL
    }

    private fun drawButton(c: Canvas, r: RectF) {
        ui.style = Paint.Style.FILL
        ui.color = 0xFF2A2E52.toInt()
        c.drawRoundRect(r, 8 * dens, 8 * dens, ui)
        tmpRect.set(r)
        tmpRect.inset(3 * dens, 3 * dens)
        ui.color = 0xFF4F5E9A.toInt()
        c.drawRoundRect(tmpRect, 6 * dens, 6 * dens, ui)
    }

    private fun drawOverlay(c: Canvas) {
        val cx = viewW / 2f
        when (state) {
            State.READY -> {
                drawText(c, "UÇMAK ÜÇIN BAS", cx, viewH * 0.60f, 26f, Color.WHITE, cInk)
                if (best > 0) drawText(c, "ÝOKARY UTUK: $best", cx, viewH * 0.60f + 34 * dens, 18f, 0xFFFFE08A.toInt(), cInk)
            }
            State.PAUSED -> {
                dim(c)
                drawText(c, "OÝUN SAKLANDY", cx, viewH * 0.46f, 34f, Color.WHITE, cInk)
                drawText(c, "DOWAM ETMEK ÜÇIN BAS", cx, viewH * 0.46f + 40 * dens, 18f, 0xFFFFE08A.toInt(), cInk)
            }
            State.OVER -> {
                if (overTime > 0.4f) {
                    dim(c)
                    val pw = viewW * 0.78f
                    val ph = 210 * dens
                    val l = (viewW - pw) / 2f
                    val t = viewH * 0.5f - ph / 2f
                    tmpRect.set(l, t, l + pw, t + ph)
                    ui.style = Paint.Style.FILL
                    ui.color = cInk
                    c.drawRoundRect(tmpRect, 14 * dens, 14 * dens, ui)
                    tmpRect.inset(5 * dens, 5 * dens)
                    ui.color = 0xFFE8C98A.toInt()
                    c.drawRoundRect(tmpRect, 10 * dens, 10 * dens, ui)
                    val panel = 0xFFE8C98A.toInt()
                    drawText(c, "OÝUN GUTARDY!", cx, t + 50 * dens, 30f, 0xFFE8402F.toInt(), cInk)
                    drawText(c, "UTUK  $score", cx, t + 98 * dens, 22f, 0xFF4A3560.toInt(), panel)
                    drawText(c, "ÝOKARY UTUK  $best", cx, t + 134 * dens, 22f, 0xFF4A3560.toInt(), panel)
                    if (((time * 2f).toInt() and 1) == 0) {
                        drawText(c, "GAÝTA OÝNAMAK ÜÇIN BAS", cx, t + 184 * dens, 18f, 0xFF2F8A2B.toInt(), panel)
                    }
                }
            }
            State.PLAYING -> {
            }
        }
    }

    private fun dim(c: Canvas) {
        ui.style = Paint.Style.FILL
        ui.color = 0x88000000.toInt()
        c.drawRect(0f, 0f, viewW.toFloat(), viewH.toFloat(), ui)
    }
}
