package com.example.gravitylauncher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.Drawable
import android.media.AudioAttributes
import android.media.SoundPool
import android.provider.Settings
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import kotlin.random.Random

class GravityLauncherView(context: Context) : View(context) {

    private val apps = mutableListOf<AppItem>()

    private var gx = 0f
    private var gy = 9.8f
    private var targetGx = 0f
    private var targetGy = 9.8f

    private val maxSpeed = 22f
    private val soundEnabled = true

    private var topInset = 0f
    private var bottomInset = 0f

    private var draggedApp: AppItem? = null
    private var touchStartX = 0f
    private var touchStartY = 0f
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var isDraggingMoved = false

    private var lastHapticTime = 0L
    private var lastSoundTime = 0L

    private var soundPool: SoundPool? = null
    private var bumpSoundId = 0
    private var snapSoundId = 0

    // Состояние баннера выбора лаунчера по умолчанию
    private var showDefaultPrompt = false
    private val chooseButtonRect = RectF()
    private val dismissButtonRect = RectF()
    private val bannerRect = RectF()

    private val bgDimPaint = Paint().apply {
        color = Color.argb(105, 12, 16, 26)
    }

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(85, 0, 0, 0)
    }

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
        color = Color.argb(115, 255, 255, 255)
    }

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(165, 255, 255, 255)
        textSize = 32f
        textAlign = Paint.Align.CENTER
    }

    private val bannerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(235, 24, 31, 48)
    }

    private val bannerBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = Color.argb(120, 125, 175, 255)
    }

    private val bannerTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 36f
        isFakeBoldText = true
    }

    private val bannerSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(205, 200, 215, 240)
        textSize = 28f
    }

    private val chooseBtnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(66, 133, 244)
    }

    private val dismissBtnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(90, 255, 255, 255)
    }

    private val btnTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 30f
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }

    private val squareRect = RectF()
    private val shadowRect = RectF()

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDoubleTap(e: MotionEvent): Boolean {
            if (draggedApp == null) {
                arrangeInGrid()
                playSnapSound()
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                return true
            }
            return false
        }
    })

    init {
        initSounds()
    }

    fun refreshDefaultLauncherState() {
        showDefaultPrompt = !isDefaultLauncher()
        invalidate()
    }

    private fun isDefaultLauncher(): Boolean {
        val testIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
        }
        val resolveInfo = context.packageManager.resolveActivity(
            testIntent,
            PackageManager.MATCH_DEFAULT_ONLY
        )
        val defaultPkg = resolveInfo?.activityInfo?.packageName
        return defaultPkg == context.packageName
    }

    private fun openDefaultLauncherSettings() {
        try {
            val intent = Intent(Settings.ACTION_HOME_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            val fallback = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        }
    }

    fun shakeApps() {
        if (apps.isEmpty()) return
        for (app in apps) {
            if (app.isDragged) continue
            app.vx = (app.vx + Random.nextFloat() * 14f - 7f).coerceIn(-maxSpeed, maxSpeed)
            app.vy = (app.vy - Random.nextFloat() * 11f - 3f).coerceIn(-maxSpeed, maxSpeed)
        }
        playSnapSound()
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        invalidate()
    }

    private fun initSounds() {
        if (!soundEnabled) return
        try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            soundPool = SoundPool.Builder()
                .setMaxStreams(4)
                .setAudioAttributes(attrs)
                .build()

            val bumpFile = writeToneWavToCache("gravity_bump.wav", durationMs = 24, startFreq = 155.0, endFreq = 68.0, volume = 0.22)
            val snapFile = writeToneWavToCache("gravity_snap.wav", durationMs = 42, startFreq = 340.0, endFreq = 520.0, volume = 0.18)

            bumpSoundId = soundPool?.load(bumpFile.absolutePath, 1) ?: 0
            snapSoundId = soundPool?.load(snapFile.absolutePath, 1) ?: 0
        } catch (_: Exception) {
            soundPool = null
        }
    }

    private fun writeToneWavToCache(
        fileName: String,
        durationMs: Int,
        startFreq: Double,
        endFreq: Double,
        volume: Double
    ): File {
        val sampleRate = 22050
        val numSamples = max(1, (sampleRate * durationMs) / 1000)
        val pcmData = ByteArray(numSamples * 2)

        for (i in 0 until numSamples) {
            val progress = i.toDouble() / numSamples
            val freq = startFreq + (endFreq - startFreq) * progress
            val envelope = sin(PI * progress)
            val sample = sin(2.0 * PI * freq * i / sampleRate) * envelope * volume
            val pcmValue = (sample * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()

            pcmData[i * 2] = (pcmValue.toInt() and 0xff).toByte()
            pcmData[i * 2 + 1] = ((pcmValue.toInt() shr 8) and 0xff).toByte()
        }

        val wavBytes = wrapPcmInWav(pcmData, sampleRate, 1, 16)
        val outFile = File(context.cacheDir, fileName)
        FileOutputStream(outFile).use { it.write(wavBytes) }
        return outFile
    }

    private fun wrapPcmInWav(pcmData: ByteArray, sampleRate: Int, channels: Int, bitsPerSample: Int): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val totalDataLen = pcmData.size + 36
        val out = ByteArrayOutputStream(pcmData.size + 44)
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)

        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(totalDataLen)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16)
        header.putShort(1)
        header.putShort(channels.toShort())
        header.putInt(sampleRate)
        header.putInt(byteRate)
        header.putShort((channels * bitsPerSample / 8).toShort())
        header.putShort(bitsPerSample.toShort())
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(pcmData.size)

        out.write(header.array())
        out.write(pcmData)
        return out.toByteArray()
    }

    private fun playBumpSound(speed: Float) {
        if (!soundEnabled || bumpSoundId == 0) return
        val now = System.currentTimeMillis()
        if (speed > 7f && now - lastSoundTime > 85L) {
            lastSoundTime = now
            val vol = ((speed - 6f) / 16f).coerceIn(0.15f, 0.75f)
            soundPool?.play(bumpSoundId, vol, vol, 1, 0, 1.0f)
        }
    }

    private fun playSnapSound() {
        if (!soundEnabled || snapSoundId == 0) return
        soundPool?.play(snapSoundId, 0.5f, 0.5f, 1, 0, 1.0f)
    }

    fun releaseSounds() {
        soundPool?.release()
        soundPool = null
    }

    fun setSystemInsets(top: Int, bottom: Int) {
        topInset = top.toFloat()
        bottomInset = bottom.toFloat()
    }

    fun updateGravity(sensorX: Float, sensorY: Float) {
        var nx = -sensorX
        var ny = sensorY

        if (abs(nx) < 0.25f) nx = 0f
        if (abs(ny) < 0.25f) ny = 0f

        targetGx = nx.coerceIn(-12f, 12f)
        targetGy = ny.coerceIn(-12f, 12f)
    }

    fun loadInstalledApps() {
        Thread {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolveInfos = pm.queryIntentActivities(intent, 0)
            val myPackage = context.packageName

            val density = resources.displayMetrics.density
            val iconSize = (58 * density).toInt()
            val halfSize = iconSize / 2f

            val loaded = mutableListOf<AppItem>()
            for (info in resolveInfos) {
                val pkg = info.activityInfo.packageName
                if (pkg == myPackage) continue
                val label = info.loadLabel(pm).toString()
                val drawable = info.loadIcon(pm)
                val roundedBmp = createRoundedSquareIcon(drawable, iconSize)

                loaded.add(
                    AppItem(
                        label = label,
                        packageName = pkg,
                        iconBitmap = roundedBmp,
                        x = Random.nextFloat() * 600f + 100f,
                        y = Random.nextFloat() * 400f + 150f,
                        radius = halfSize
                    )
                )
            }

            post {
                apps.clear()
                apps.addAll(loaded.sortedBy { it.label.lowercase() })
                arrangeInGrid()
                invalidate()
            }
        }.start()
    }

    fun arrangeInGrid() {
        if (width == 0 || apps.isEmpty()) return
        val half = apps.first().radius
        val step = half * 2.45f
        val cols = max(4, ((width - step) / step).toInt())
        val startX = (width - (cols - 1) * step) / 2f
        val startY = topInset + half * 2.4f

        apps.forEachIndexed { index, app ->
            val col = index % cols
            val row = index / cols
            app.x = startX + col * step
            app.y = startY + row * step
            app.vx = 0f
            app.vy = 0f
            app.angle = 0f
            app.vAngle = 0f
        }
    }

    private fun createRoundedSquareIcon(drawable: Drawable, size: Int): Bitmap {
        val raw = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val rawCanvas = Canvas(raw)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(rawCanvas)

        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val cornerRadius = size * 0.22f

        paint.color = Color.argb(235, 28, 32, 44)
        canvas.drawRoundRect(0f, 0f, size.toFloat(), size.toFloat(), cornerRadius, cornerRadius, paint)

        val shader = BitmapShader(raw, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        paint.shader = shader
        val inset = size * 0.04f
        canvas.drawRoundRect(
            inset,
            inset,
            size - inset,
            size - inset,
            cornerRadius * 0.9f,
            cornerRadius * 0.9f,
            paint
        )

        return output
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgDimPaint)

        stepPhysics()

        for (app in apps) {
            val half = app.radius
            val cornerRadius = half * 0.44f

            canvas.save()
            canvas.translate(app.x, app.y)

            shadowRect.set(-half + 4f, -half + 7f, half + 4f, half + 7f)
            canvas.drawRoundRect(shadowRect, cornerRadius, cornerRadius, shadowPaint)

            canvas.drawBitmap(app.iconBitmap, -half, -half, bitmapPaint)

            squareRect.set(-half + 1.5f, -half + 1.5f, half - 1.5f, half - 1.5f)
            canvas.drawRoundRect(squareRect, cornerRadius, cornerRadius, borderPaint)

            canvas.restore()
        }

        if (showDefaultPrompt && width > 0) {
            drawDefaultLauncherBanner(canvas)
        }

        if (apps.isNotEmpty()) {
            canvas.drawText(
                "Встряхни — перемешать · Двойной тап — сетка",
                width / 2f,
                height - bottomInset - 28f,
                hintPaint
            )
        }

        postInvalidateOnAnimation()
    }

    private fun drawDefaultLauncherBanner(canvas: Canvas) {
        val margin = 28f
        val left = margin
        val right = width - margin
        val top = topInset + 18f
        val bannerHeight = 176f
        val bottom = top + bannerHeight

        bannerRect.set(left, top, right, bottom)
        canvas.drawRoundRect(bannerRect, 28f, 28f, bannerBgPaint)
        canvas.drawRoundRect(bannerRect, 28f, 28f, bannerBorderPaint)

        canvas.drawText("Gravity Launcher", left + 26f, top + 52f, bannerTitlePaint)
        canvas.drawText("Назначить домашним экраном по умолчанию?", left + 26f, top + 92f, bannerSubPaint)

        val btnTop = top + 112f
        val btnBottom = bottom - 18f
        val dismissW = 150f
        val chooseW = 190f

        dismissButtonRect.set(right - dismissW - chooseW - 42f, btnTop, right - chooseW - 42f, btnBottom)
        chooseButtonRect.set(right - chooseW - 26f, btnTop, right - 26f, btnBottom)

        canvas.drawRoundRect(dismissButtonRect, 18f, 18f, dismissBtnPaint)
        canvas.drawRoundRect(chooseButtonRect, 18f, 18f, chooseBtnPaint)

        val textY = btnTop + (btnBottom - btnTop) / 2f + 10f
        canvas.drawText("Скрыть", dismissButtonRect.centerX(), textY, btnTextPaint)
        canvas.drawText("Выбрать", chooseButtonRect.centerX(), textY, btnTextPaint)
    }

    private fun stepPhysics() {
        if (width == 0 || height == 0 || apps.isEmpty()) return

        val alpha = 0.14f
        gx += (targetGx - gx) * alpha
        gy += (targetGy - gy) * alpha

        val damping = 0.92f
        val bounce = 0.16f
        val gravityScale = 0.045f
        val minX = 0f
        val maxX = width.toFloat()
        val minY = topInset
        val maxY = height.toFloat() - bottomInset - 60f

        for (app in apps) {
            if (app.isDragged) continue

            app.vx = ((app.vx + gx * gravityScale) * damping).coerceIn(-maxSpeed, maxSpeed)
            app.vy = ((app.vy + gy * gravityScale) * damping).coerceIn(-maxSpeed, maxSpeed)

            if (abs(app.vx) < 0.08f && abs(gx) < 0.6f) app.vx = 0f
            if (abs(app.vy) < 0.08f && abs(gy) < 0.6f) app.vy = 0f

            app.x += app.vx
            app.y += app.vy
            app.angle = 0f
            app.vAngle = 0f

            if (app.x - app.radius < minX) {
                app.x = minX + app.radius
                val impact = abs(app.vx)
                if (impact > 4f) {
                    triggerMicroHaptic(impact)
                    playBumpSound(impact)
                }
                app.vx = if (impact < 0.8f) 0f else -app.vx * bounce
            } else if (app.x + app.radius > maxX) {
                app.x = maxX - app.radius
                val impact = abs(app.vx)
                if (impact > 4f) {
                    triggerMicroHaptic(impact)
                    playBumpSound(impact)
                }
                app.vx = if (impact < 0.8f) 0f else -app.vx * bounce
            }

            if (app.y - app.radius < minY) {
                app.y = minY + app.radius
                val impact = abs(app.vy)
                if (impact > 4f) {
                    triggerMicroHaptic(impact)
                    playBumpSound(impact)
                }
                app.vy = if (impact < 0.8f) 0f else -app.vy * bounce
            } else if (app.y + app.radius > maxY) {
                app.y = maxY - app.radius
                val impact = abs(app.vy)
                if (impact > 4f) {
                    triggerMicroHaptic(impact)
                    playBumpSound(impact)
                }
                app.vy = if (impact < 0.8f) 0f else -app.vy * bounce
            }
        }

        repeat(6) {
            for (i in 0 until apps.size) {
                val a = apps[i]
                for (j in i + 1 until apps.size) {
                    val b = apps[j]
                    val dx = b.x - a.x
                    val dy = b.y - a.y
                    val distSq = dx * dx + dy * dy
                    val minDist = (a.radius + b.radius) * 1.04f

                    if (distSq < minDist * minDist && distSq > 0.001f) {
                        val dist = sqrt(distSq)
                        val nx = dx / dist
                        val ny = dy / dist
                        val overlap = minDist - dist

                        val slop = 0.5f
                        val correction = max(0f, overlap - slop) * 0.4f
                        val moveX = nx * correction
                        val moveY = ny * correction

                        if (!a.isDragged) {
                            a.x -= moveX
                            a.y -= moveY
                        }
                        if (!b.isDragged) {
                            b.x += moveX
                            b.y += moveY
                        }

                        val rvx = b.vx - a.vx
                        val rvy = b.vy - a.vy
                        val velAlongNormal = rvx * nx + rvy * ny

                        if (velAlongNormal < 0f) {
                            val impactSpeed = abs(velAlongNormal)
                            if (impactSpeed > 8f) {
                                playBumpSound(impactSpeed)
                            }
                            val effectiveBounce = if (impactSpeed < 1.2f) 0f else bounce
                            val impulse = -(1f + effectiveBounce) * velAlongNormal * 0.5f

                            if (!a.isDragged) {
                                a.vx = (a.vx - impulse * nx).coerceIn(-maxSpeed, maxSpeed)
                                a.vy = (a.vy - impulse * ny).coerceIn(-maxSpeed, maxSpeed)
                            }
                            if (!b.isDragged) {
                                b.vx = (b.vx + impulse * nx).coerceIn(-maxSpeed, maxSpeed)
                                b.vy = (b.vy + impulse * ny).coerceIn(-maxSpeed, maxSpeed)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun triggerMicroHaptic(speed: Float) {
        val now = System.currentTimeMillis()
        if (speed > 12f && now - lastHapticTime > 90L) {
            lastHapticTime = now
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN && showDefaultPrompt) {
            if (chooseButtonRect.contains(event.x, event.y)) {
                openDefaultLauncherSettings()
                return true
            }
            if (dismissButtonRect.contains(event.x, event.y)) {
                showDefaultPrompt = false
                invalidate()
                return true
            }
        }

        gestureDetector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchStartX = event.x
                touchStartY = event.y
                lastTouchX = event.x
                lastTouchY = event.y
                isDraggingMoved = false

                draggedApp = apps.asReversed().firstOrNull { app ->
                    abs(event.x - app.x) <= app.radius * 1.15f &&
                        abs(event.y - app.y) <= app.radius * 1.15f
                }
                draggedApp?.apply {
                    isDragged = true
                    vx = 0f
                    vy = 0f
                    vAngle = 0f
                    apps.remove(this)
                    apps.add(this)
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                draggedApp?.let { app ->
                    val dx = event.x - lastTouchX
                    val dy = event.y - lastTouchY
                    if (hypot(event.x - touchStartX, event.y - touchStartY) > 18f) {
                        isDraggingMoved = true
                    }
                    app.x = event.x
                    app.y = event.y
                    app.vx = (dx * 0.5f).coerceIn(-maxSpeed, maxSpeed)
                    app.vy = (dy * 0.5f).coerceIn(-maxSpeed, maxSpeed)
                    lastTouchX = event.x
                    lastTouchY = event.y
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                draggedApp?.let { app ->
                    app.isDragged = false
                    if (!isDraggingMoved && event.actionMasked == MotionEvent.ACTION_UP) {
                        launchApp(app.packageName)
                    }
                }
                draggedApp = null
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun launchApp(packageName: String) {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
        }
    }
}
