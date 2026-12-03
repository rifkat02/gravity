package com.example.gravitylauncher

import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.Drawable
import android.media.AudioAttributes
import android.media.SoundPool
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

    private enum class ScreenState {
        LEVEL_SELECT,
        PLAYING,
        LEVEL_WIN,
        LEVEL_FAIL
    }

    private enum class TargetKind {
        NORMAL,     // 1 попадание
        ARMORED,    // 2 попадания (синяя рамка)
        EXPLOSIVE   // взрывает соседей при попадании (красная рамка)
    }

    private data class TargetBlock(
        val iconBitmap: Bitmap,
        var x: Float,
        var y: Float,
        var vx: Float = 0f,
        var vy: Float = 0f,
        val radius: Float,
        val kind: TargetKind,
        var hp: Int,
        val maxHp: Int,
        var destroyed: Boolean = false
    )

    private data class BarrierWall(
        val rect: RectF
    )

    private data class Particle(
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        var radius: Float,
        var color: Int,
        var life: Float,
        var maxLife: Float
    )

    private data class Shockwave(
        var x: Float,
        var y: Float,
        var radius: Float,
        var maxRadius: Float,
        var alpha: Int,
        var color: Int
    )

    private val prefs = context.getSharedPreferences("icon_smash_progress", Context.MODE_PRIVATE)
    private val totalLevels = 6

    private var state = ScreenState.PLAYING
    private var currentLevel = 1
    private var unlockedLevel = prefs.getInt("unlocked_level", 1).coerceIn(1, totalLevels)

    private val iconPool = mutableListOf<Bitmap>()
    private val targets = mutableListOf<TargetBlock>()
    private val barriers = mutableListOf<BarrierWall>()
    private val particles = mutableListOf<Particle>()
    private val shockwaves = mutableListOf<Shockwave>()

    private var topInset = 0f
    private var bottomInset = 0f

    // Снаряд в рогатке
    private var shooterBitmap: Bitmap? = null
    private var shooterAnchorX = 0f
    private var shooterAnchorY = 0f
    private var shooterX = 0f
    private var shooterY = 0f
    private var shooterVx = 0f
    private var shooterVy = 0f
    private var shooterRadius = 64f
    private var isAiming = false
    private var isProjectileFlying = false
    private var flightStartTime = 0L

    private var shotsLeft = 5
    private var maxShotsForLevel = 5
    private var score = 0
    private var earnedStars = 0

    private val maxSpeed = 30f
    private val soundEnabled = true

    private var lastBumpSoundTime = 0L
    private var soundPool: SoundPool? = null
    private var launchSoundId = 0
    private var bumpSoundId = 0
    private var popSoundId = 0
    private var winSoundId = 0

    // Кнопки интерфейса
    private val levelsBtnRect = RectF()
    private val restartBtnRect = RectF()
    private val modalPrimaryBtnRect = RectF()
    private val modalSecondaryBtnRect = RectF()
    private val levelCardRects = Array(totalLevels) { RectF() }

    private val bgPaint = Paint().apply {
        color = Color.rgb(15, 21, 34)
    }

    private val topBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(215, 24, 33, 52)
    }

    private val hudTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 32f
        isFakeBoldText = true
    }

    private val hudSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(255, 205, 85)
        textSize = 30f
        isFakeBoldText = true
    }

    private val btnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(52, 72, 108)
    }

    private val accentBtnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(230, 98, 44)
    }

    private val greenBtnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(46, 168, 92)
    }

    private val lockedCardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(140, 40, 48, 66)
    }

    private val btnTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 28f
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }

    private val titleCenterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 48f
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }

    private val subtitleCenterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(195, 212, 238)
        textSize = 32f
        textAlign = Paint.Align.CENTER
    }

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(95, 0, 0, 0)
    }

    private val normalBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.argb(165, 255, 255, 255)
    }

    private val armoredBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
        color = Color.rgb(75, 185, 255)
    }

    private val explosiveBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
        color = Color.rgb(255, 82, 72)
    }

    private val shooterBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4.5f
        color = Color.rgb(255, 195, 65)
    }

    private val barrierPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(66, 82, 112)
    }

    private val barrierStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.rgb(130, 155, 195)
    }

    private val slingshotBandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
        color = Color.rgb(255, 185, 60)
    }

    private val aimDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(215, 255, 225, 130)
    }

    private val overlayPaint = Paint().apply {
        color = Color.argb(185, 10, 14, 24)
    }

    private val modalCardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(26, 35, 54)
    }

    private val modalStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.rgb(110, 165, 245)
    }

    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shockwavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private val squareRect = RectF()
    private val shadowRect = RectF()
    private val modalRect = RectF()

    init {
        initSounds()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateUiLayout()
        if (iconPool.isNotEmpty() && targets.isEmpty() && state == ScreenState.PLAYING) {
            startLevel(currentLevel)
        }
    }

    fun setSystemInsets(top: Int, bottom: Int) {
        topInset = top.toFloat()
        bottomInset = bottom.toFloat()
        updateUiLayout()
    }

    private fun updateUiLayout() {
        if (width == 0 || height == 0) return
        val top = topInset + 16f
        levelsBtnRect.set(width - 210f, top, width - 24f, top + 64f)
        restartBtnRect.set(width - 370f, top, width - 224f, top + 64f)

        shooterAnchorX = width / 2f
        shooterAnchorY = height - bottomInset - 210f
        if (!isAiming && !isProjectileFlying) {
            shooterX = shooterAnchorX
            shooterY = shooterAnchorY
        }

        val modalW = width * 0.82f
        val modalH = 440f
        val left = (width - modalW) / 2f
        val mTop = (height - modalH) / 2f
        modalRect.set(left, mTop, left + modalW, mTop + modalH)

        val btnW = (modalW - 72f) / 2f
        val btnTop = modalRect.bottom - 104f
        val btnBottom = modalRect.bottom - 28f
        modalSecondaryBtnRect.set(modalRect.left + 24f, btnTop, modalRect.left + 24f + btnW, btnBottom)
        modalPrimaryBtnRect.set(modalRect.right - 24f - btnW, btnTop, modalRect.right - 24f, btnBottom)

        // Карточки выбора уровней (2 колонки x 3 ряда)
        val gridTop = topInset + 190f
        val gap = 26f
        val cardW = (width - gap * 3f) / 2f
        val cardH = 155f
        for (i in 0 until totalLevels) {
            val col = i % 2
            val row = i / 2
            val cLeft = gap + col * (cardW + gap)
            val cTop = gridTop + row * (cardH + gap)
            levelCardRects[i].set(cLeft, cTop, cLeft + cardW, cTop + cardH)
        }
    }

    fun loadIconsAndStart() {
        Thread {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolveInfos = pm.queryIntentActivities(intent, 0)
            val myPackage = context.packageName

            val density = resources.displayMetrics.density
            val iconSize = (56 * density).toInt()
            val loaded = mutableListOf<Bitmap>()

            for (info in resolveInfos) {
                if (info.activityInfo.packageName == myPackage) continue
                try {
                    val bmp = createRoundedSquareIcon(info.loadIcon(pm), iconSize)
                    loaded.add(bmp)
                } catch (_: Exception) {
                }
                if (loaded.size >= 40) break
            }

            // Если на устройстве/эмуляторе мало иконок, добиваем красивыми игровыми значками
            val fallbackColors = intArrayOf(
                Color.rgb(66, 133, 244),
                Color.rgb(234, 67, 53),
                Color.rgb(251, 188, 5),
                Color.rgb(52, 168, 83),
                Color.rgb(171, 71, 188),
                Color.rgb(0, 172, 193)
            )
            var idx = 0
            while (loaded.size < 24) {
                loaded.add(createFallbackGameIcon(iconSize, fallbackColors[idx % fallbackColors.size], idx + 1))
                idx++
            }

            post {
                shooterRadius = iconSize / 2f
                iconPool.clear()
                iconPool.addAll(loaded)
                updateUiLayout()
                startLevel(currentLevel)
                invalidate()
            }
        }.start()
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

        paint.color = Color.rgb(30, 36, 52)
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

    private fun createFallbackGameIcon(size: Int, bgColor: Int, number: Int): Bitmap {
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
        val r = size * 0.22f
        canvas.drawRoundRect(0f, 0f, size.toFloat(), size.toFloat(), r, r, paint)

        val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = size * 0.42f
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(number.toString(), size / 2f, size * 0.65f, txtPaint)
        return output
    }

    private fun startLevel(level: Int) {
        if (width == 0 || height == 0 || iconPool.isEmpty()) return

        currentLevel = level.coerceIn(1, totalLevels)
        state = ScreenState.PLAYING
        targets.clear()
        barriers.clear()
        particles.clear()
        shockwaves.clear()
        score = 0
        earnedStars = 0

        val shuffledIcons = iconPool.shuffled()
        var iconCursor = 0
        fun nextIcon(): Bitmap {
            val bmp = shuffledIcons[iconCursor % shuffledIcons.size]
            iconCursor++
            return bmp
        }

        shooterBitmap = nextIcon()
        resetShooter()

        val r = shooterRadius
        val step = r * 2.38f
        val cx = width / 2f
        val topArea = topInset + 150f

        when (currentLevel) {
            1 -> {
                // Уровень 1: Простая пирамида из 6 целей
                maxShotsForLevel = 5
                val rows = listOf(3, 2, 1)
                rows.forEachIndexed { rowIdx, count ->
                    val startX = cx - (count - 1) * step / 2f
                    val y = topArea + rowIdx * step
                    for (c in 0 until count) {
                        targets.add(TargetBlock(nextIcon(), startX + c * step, y, radius = r, kind = TargetKind.NORMAL, hp = 1, maxHp = 1))
                    }
                }
            }

            2 -> {
                // Уровень 2: Две башни + взрывная иконка в центре
                maxShotsForLevel = 5
                for (row in 0..2) {
                    val y = topArea + row * step
                    targets.add(TargetBlock(nextIcon(), cx - step * 1.4f, y, radius = r, kind = TargetKind.NORMAL, hp = 1, maxHp = 1))
                    targets.add(TargetBlock(nextIcon(), cx + step * 1.4f, y, radius = r, kind = TargetKind.NORMAL, hp = 1, maxHp = 1))
                }
                targets.add(TargetBlock(nextIcon(), cx, topArea + step, radius = r, kind = TargetKind.EXPLOSIVE, hp = 1, maxHp = 1))
            }

            3 -> {
                // Уровень 3: Полка-препятствие в центре и цели за ней (нужен рикошет или дуга)
                maxShotsForLevel = 6
                barriers.add(BarrierWall(RectF(cx - width * 0.24f, topArea + step * 2.3f, cx + width * 0.24f, topArea + step * 2.3f + 26f)))
                for (c in -1..1) {
                    targets.add(TargetBlock(nextIcon(), cx + c * step, topArea + step * 1.3f, radius = r, kind = TargetKind.NORMAL, hp = 1, maxHp = 1))
                }
                targets.add(TargetBlock(nextIcon(), cx - step * 0.6f, topArea + step * 0.2f, radius = r, kind = TargetKind.ARMORED, hp = 2, maxHp = 2))
                targets.add(TargetBlock(nextIcon(), cx + step * 0.6f, topArea + step * 0.2f, radius = r, kind = TargetKind.ARMORED, hp = 2, maxHp = 2))
            }

            4 -> {
                // Уровень 4: Крепость с бронированными и взрывными целями
                maxShotsForLevel = 6
                for (row in 0..2) {
                    for (col in -1..1) {
                        val kind = when {
                            row == 1 && col == 0 -> TargetKind.EXPLOSIVE
                            row == 2 -> TargetKind.ARMORED
                            else -> TargetKind.NORMAL
                        }
                        val hp = if (kind == TargetKind.ARMORED) 2 else 1
                        targets.add(TargetBlock(nextIcon(), cx + col * step, topArea + row * step, radius = r, kind = kind, hp = hp, maxHp = hp))
                    }
                }
            }

            5 -> {
                // Уровень 5: Две боковые стенки-коридор и 10 целей
                maxShotsForLevel = 7
                barriers.add(BarrierWall(RectF(width * 0.14f, topArea + step * 1.1f, width * 0.14f + 24f, topArea + step * 3.4f)))
                barriers.add(BarrierWall(RectF(width * 0.86f - 24f, topArea + step * 1.1f, width * 0.86f, topArea + step * 3.4f)))
                for (row in 0..2) {
                    for (col in -1..1) {
                        val kind = if ((row + col) % 2 == 0) TargetKind.ARMORED else TargetKind.NORMAL
                        val hp = if (kind == TargetKind.ARMORED) 2 else 1
                        targets.add(TargetBlock(nextIcon(), cx + col * step, topArea + row * step, radius = r, kind = kind, hp = hp, maxHp = hp))
                    }
                }
                targets.add(TargetBlock(nextIcon(), cx, topArea + step * 3.1f, radius = r, kind = TargetKind.EXPLOSIVE, hp = 1, maxHp = 1))
            }

            else -> {
                // Уровень 6: Финальный босс-ромб (12 целей + барьеры)
                maxShotsForLevel = 7
                barriers.add(BarrierWall(RectF(cx - width * 0.28f, topArea + step * 3.3f, cx - 24f, topArea + step * 3.3f + 24f)))
                barriers.add(BarrierWall(RectF(cx + 24f, topArea + step * 3.3f, cx + width * 0.28f, topArea + step * 3.3f + 24f)))
                for (row in 0..2) {
                    for (col in -1..1) {
                        val kind = when {
                            col == 0 && row == 1 -> TargetKind.EXPLOSIVE
                            row == 0 || row == 2 -> TargetKind.ARMORED
                            else -> TargetKind.NORMAL
                        }
                        val hp = if (kind == TargetKind.ARMORED) 2 else 1
                        targets.add(TargetBlock(nextIcon(), cx + col * step, topArea + row * step, radius = r, kind = kind, hp = hp, maxHp = hp))
                    }
                }
                targets.add(TargetBlock(nextIcon(), cx - step * 1.6f, topArea + step * 1.5f, radius = r, kind = TargetKind.EXPLOSIVE, hp = 1, maxHp = 1))
                targets.add(TargetBlock(nextIcon(), cx + step * 1.6f, topArea + step * 1.5f, radius = r, kind = TargetKind.EXPLOSIVE, hp = 1, maxHp = 1))
            }
        }

        shotsLeft = maxShotsForLevel
    }

    private fun resetShooter() {
        isAiming = false
        isProjectileFlying = false
        shooterX = shooterAnchorX
        shooterY = shooterAnchorY
        shooterVx = 0f
        shooterVy = 0f
        if (iconPool.isNotEmpty()) {
            shooterBitmap = iconPool.random()
        }
    }

    private fun initSounds() {
        if (!soundEnabled) return
        try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            soundPool = SoundPool.Builder()
                .setMaxStreams(6)
                .setAudioAttributes(attrs)
                .build()

            launchSoundId = soundPool?.load(writeToneWavToCache("g_launch.wav", 70, 220.0, 620.0, 0.30).absolutePath, 1) ?: 0
            bumpSoundId = soundPool?.load(writeToneWavToCache("g_bump.wav", 28, 170.0, 75.0, 0.26).absolutePath, 1) ?: 0
            popSoundId = soundPool?.load(writeToneWavToCache("g_pop.wav", 105, 310.0, 52.0, 0.42).absolutePath, 1) ?: 0
            winSoundId = soundPool?.load(writeToneWavToCache("g_win.wav", 180, 440.0, 880.0, 0.32).absolutePath, 1) ?: 0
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

    private fun playLaunchSound() {
        if (soundEnabled && launchSoundId != 0) soundPool?.play(launchSoundId, 0.75f, 0.75f, 2, 0, 1.0f)
    }

    private fun playBumpSound(speed: Float) {
        if (!soundEnabled || bumpSoundId == 0) return
        val now = System.currentTimeMillis()
        if (speed > 4f && now - lastBumpSoundTime > 70L) {
            lastBumpSoundTime = now
            val vol = ((speed - 3f) / 18f).coerceIn(0.2f, 0.85f)
            soundPool?.play(bumpSoundId, vol, vol, 1, 0, 1.0f)
        }
    }

    private fun playExplosionSound() {
        if (soundEnabled && popSoundId != 0) soundPool?.play(popSoundId, 0.95f, 0.95f, 3, 0, 0.92f)
    }

    private fun playWinSound() {
        if (soundEnabled && winSoundId != 0) soundPool?.play(winSoundId, 0.85f, 0.85f, 3, 0, 1.0f)
    }

    fun releaseSounds() {
        soundPool?.release()
        soundPool = null
    }

    private fun spawnExplosion(x: Float, y: Float, big: Boolean) {
        val color = if (big) Color.rgb(255, 85, 65) else Color.rgb(255, 195, 70)
        shockwaves.add(
            Shockwave(
                x = x,
                y = y,
                radius = 20f,
                maxRadius = if (big) 260f else 155f,
                alpha = 240,
                color = color
            )
        )

        val palette = intArrayOf(
            Color.rgb(255, 210, 75),
            Color.rgb(255, 105, 60),
            Color.rgb(95, 205, 255),
            Color.WHITE
        )
        val count = if (big) 38 else 22
        repeat(count) {
            val angle = Random.nextFloat() * PI.toFloat() * 2f
            val speed = Random.nextFloat() * (if (big) 16f else 11f) + 3f
            val life = Random.nextFloat() * 0.35f + 0.35f
            particles.add(
                Particle(
                    x = x,
                    y = y,
                    vx = cos(angle) * speed,
                    vy = sin(angle) * speed,
                    radius = Random.nextFloat() * 9f + 5f,
                    color = palette[it % palette.size],
                    life = life,
                    maxLife = life
                )
            )
        }

        playExplosionSound()
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    private fun damageTarget(target: TargetBlock, damage: Int) {
        if (target.destroyed) return
        target.hp -= damage
        if (target.hp <= 0) {
            target.destroyed = true
            score += if (target.maxHp > 1) 250 else 100
            val isExplosive = target.kind == TargetKind.EXPLOSIVE
            spawnExplosion(target.x, target.y, big = isExplosive)

            // Взрывная иконка сносит соседние цели в радиусе 230 px
            if (isExplosive) {
                for (other in targets) {
                    if (!other.destroyed && other != target) {
                        val d = hypot(other.x - target.x, other.y - target.y)
                        if (d < 230f) {
                            damageTarget(other, 2)
                        }
                    }
                }
            }
        } else {
            score += 50
            playBumpSound(14f)
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    private fun stepSimulation() {
        val iterP = particles.iterator()
        while (iterP.hasNext()) {
            val p = iterP.next()
            p.x += p.vx
            p.y += p.vy
            p.vx *= 0.94f
            p.vy = p.vy * 0.94f + 0.28f
            p.life -= 0.025f
            if (p.life <= 0f) iterP.remove()
        }

        val iterW = shockwaves.iterator()
        while (iterW.hasNext()) {
            val w = iterW.next()
            w.radius += 11f
            w.alpha -= 15
            if (w.alpha <= 0 || w.radius >= w.maxRadius) iterW.remove()
        }

        if (state != ScreenState.PLAYING || width == 0 || height == 0) return

        val minX = 0f
        val maxX = width.toFloat()
        val minY = topInset + 96f
        val maxY = height.toFloat() - bottomInset - 40f

        // Движение сбитых (но ещё не уничтоженных) целей
        for (t in targets) {
            if (t.destroyed) continue
            if (abs(t.vx) > 0.05f || abs(t.vy) > 0.05f) {
                t.x += t.vx
                t.y += t.vy
                t.vx *= 0.94f
                t.vy *= 0.94f
                if (t.x - t.radius < minX) {
                    t.x = minX + t.radius
                    t.vx = -t.vx * 0.6f
                } else if (t.x + t.radius > maxX) {
                    t.x = maxX - t.radius
                    t.vx = -t.vx * 0.6f
                }
                if (t.y - t.radius < minY) {
                    t.y = minY + t.radius
                    t.vy = -t.vy * 0.6f
                } else if (t.y + t.radius > maxY) {
                    t.y = maxY - t.radius
                    t.vy = -t.vy * 0.6f
                }
            }
        }

        if (isProjectileFlying) {
            shooterVy += 0.32f
            shooterVx *= 0.995f
            shooterVy *= 0.995f
            shooterX += shooterVx
            shooterY += shooterVy

            // Отскок от боковых стен и потолка
            if (shooterX - shooterRadius < minX) {
                shooterX = minX + shooterRadius
                shooterVx = -shooterVx * 0.72f
                playBumpSound(abs(shooterVx))
            } else if (shooterX + shooterRadius > maxX) {
                shooterX = maxX - shooterRadius
                shooterVx = -shooterVx * 0.72f
                playBumpSound(abs(shooterVx))
            }

            if (shooterY - shooterRadius < minY) {
                shooterY = minY + shooterRadius
                shooterVy = -shooterVy * 0.72f
                playBumpSound(abs(shooterVy))
            }

            // Столкновение с барьерами
            for (wall in barriers) {
                val r = wall.rect
                val closestX = shooterX.coerceIn(r.left, r.right)
                val closestY = shooterY.coerceIn(r.top, r.bottom)
                val dx = shooterX - closestX
                val dy = shooterY - closestY
                val distSq = dx * dx + dy * dy
                if (distSq < shooterRadius * shooterRadius) {
                    val dist = max(0.01f, sqrt(distSq))
                    val nx = dx / dist
                    val ny = dy / dist
                    shooterX += nx * (shooterRadius - dist)
                    shooterY += ny * (shooterRadius - dist)
                    val dot = shooterVx * nx + shooterVy * ny
                    if (dot < 0f) {
                        shooterVx -= 1.75f * dot * nx
                        shooterVy -= 1.75f * dot * ny
                        playBumpSound(hypot(shooterVx, shooterVy))
                    }
                }
            }

            // Столкновение снаряда с целями-иконками
            for (t in targets) {
                if (t.destroyed) continue
                val dx = t.x - shooterX
                val dy = t.y - shooterY
                val distSq = dx * dx + dy * dy
                val minDist = shooterRadius + t.radius
                if (distSq < minDist * minDist && distSq > 0.001f) {
                    val dist = sqrt(distSq)
                    val nx = dx / dist
                    val ny = dy / dist
                    val overlap = minDist - dist

                    shooterX -= nx * overlap * 0.5f
                    shooterY -= ny * overlap * 0.5f
                    t.x += nx * overlap * 0.5f
                    t.y += ny * overlap * 0.5f

                    val impact = hypot(shooterVx, shooterVy)
                    t.vx += nx * impact * 0.55f
                    t.vy += ny * impact * 0.55f

                    shooterVx = (shooterVx - nx * impact * 0.65f) * 0.82f
                    shooterVy = (shooterVy - ny * impact * 0.65f) * 0.82f

                    damageTarget(t, 1)
                }
            }

            val speed = hypot(shooterVx, shooterVy)
            val elapsed = System.currentTimeMillis() - flightStartTime
            val outBottom = shooterY - shooterRadius > maxY
            if (outBottom || (speed < 1.3f && elapsed > 600L) || elapsed > 4500L) {
                finishShot()
            }
        }
    }

    private fun finishShot() {
        isProjectileFlying = false
        val remaining = targets.count { !it.destroyed }
        if (remaining == 0) {
            earnedStars = when {
                shotsLeft >= 2 -> 3
                shotsLeft == 1 -> 2
                else -> 1
            }
            score += shotsLeft * 300
            if (currentLevel >= unlockedLevel && currentLevel < totalLevels) {
                unlockedLevel = currentLevel + 1
                prefs.edit().putInt("unlocked_level", unlockedLevel).apply()
            }
            state = ScreenState.LEVEL_WIN
            playWinSound()
        } else if (shotsLeft <= 0) {
            state = ScreenState.LEVEL_FAIL
        } else {
            resetShooter()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        stepSimulation()

        if (state == ScreenState.LEVEL_SELECT) {
            drawLevelSelect(canvas)
            postInvalidateOnAnimation()
            return
        }

        // Верхняя панель HUD
        canvas.drawRect(0f, 0f, width.toFloat(), topInset + 94f, topBarPaint)
        canvas.drawText("Уровень $currentLevel/$totalLevels", 24f, topInset + 44f, hudTextPaint)
        canvas.drawText("Выстрелы: $shotsLeft   Очки: $score", 24f, topInset + 80f, hudSubPaint)

        canvas.drawRoundRect(restartBtnRect, 16f, 16f, btnPaint)
        canvas.drawText("Заново", restartBtnRect.centerX(), restartBtnRect.centerY() + 9f, btnTextPaint)

        canvas.drawRoundRect(levelsBtnRect, 16f, 16f, accentBtnPaint)
        canvas.drawText("Уровни", levelsBtnRect.centerX(), levelsBtnRect.centerY() + 9f, btnTextPaint)

        // Барьеры
        for (wall in barriers) {
            canvas.drawRoundRect(wall.rect, 12f, 12f, barrierPaint)
            canvas.drawRoundRect(wall.rect, 12f, 12f, barrierStrokePaint)
        }

        // Цели-иконки
        for (t in targets) {
            if (t.destroyed) continue
            val border = when (t.kind) {
                TargetKind.ARMORED -> if (t.hp > 1) armoredBorderPaint else normalBorderPaint
                TargetKind.EXPLOSIVE -> explosiveBorderPaint
                TargetKind.NORMAL -> normalBorderPaint
            }
            drawIconCard(canvas, t.iconBitmap, t.x, t.y, t.radius, border)
        }

        // Точка рогатки и резинка натяжения
        if (state == ScreenState.PLAYING && (shotsLeft > 0 || isProjectileFlying)) {
            canvas.drawCircle(shooterAnchorX, shooterAnchorY, 12f, aimDotPaint)
            if (isAiming) {
                canvas.drawLine(shooterAnchorX, shooterAnchorY, shooterX, shooterY, slingshotBandPaint)
                val pullDx = shooterAnchorX - shooterX
                val pullDy = shooterAnchorY - shooterY
                val vx = (pullDx * 0.16f).coerceIn(-maxSpeed, maxSpeed)
                val vy = (pullDy * 0.16f).coerceIn(-maxSpeed, maxSpeed)
                for (i in 1..9) {
                    val t = i * 2.4f
                    val px = shooterAnchorX + vx * t
                    val py = shooterAnchorY + vy * t + 0.5f * 0.32f * t * t
                    canvas.drawCircle(px, py, max(4f, 11f - i * 0.7f), aimDotPaint)
                }
            }
            shooterBitmap?.let { bmp ->
                drawIconCard(canvas, bmp, shooterX, shooterY, shooterRadius, shooterBorderPaint)
            }
        }

        // Ударные волны и частицы
        for (w in shockwaves) {
            shockwavePaint.color = Color.argb(
                w.alpha.coerceIn(0, 255),
                Color.red(w.color),
                Color.green(w.color),
                Color.blue(w.color)
            )
            canvas.drawCircle(w.x, w.y, w.radius, shockwavePaint)
        }

        for (p in particles) {
            val alpha = ((p.life / p.maxLife) * 255f).toInt().coerceIn(0, 255)
            particlePaint.color = Color.argb(alpha, Color.red(p.color), Color.green(p.color), Color.blue(p.color))
            canvas.drawCircle(p.x, p.y, p.radius * (p.life / p.maxLife).coerceAtLeast(0.2f), particlePaint)
        }

        if (state == ScreenState.LEVEL_WIN || state == ScreenState.LEVEL_FAIL) {
            drawEndModal(canvas)
        }

        postInvalidateOnAnimation()
    }

    private fun drawIconCard(
        canvas: Canvas,
        bmp: Bitmap,
        cx: Float,
        cy: Float,
        half: Float,
        borderPaint: Paint
    ) {
        val corner = half * 0.44f
        canvas.save()
        canvas.translate(cx, cy)

        shadowRect.set(-half + 4f, -half + 7f, half + 4f, half + 7f)
        canvas.drawRoundRect(shadowRect, corner, corner, shadowPaint)

        canvas.drawBitmap(bmp, -half, -half, bitmapPaint)

        squareRect.set(-half + 2f, -half + 2f, half - 2f, half - 2f)
        canvas.drawRoundRect(squareRect, corner, corner, borderPaint)

        canvas.restore()
    }

    private fun drawLevelSelect(canvas: Canvas) {
        canvas.drawText("Выбор уровня", width / 2f, topInset + 95f, titleCenterPaint)
        canvas.drawText("Синяя рамка — 2 удара · Красная — взрывная", width / 2f, topInset + 142f, subtitleCenterPaint)

        for (i in 0 until totalLevels) {
            val levelNum = i + 1
            val rect = levelCardRects[i]
            val isUnlocked = levelNum <= unlockedLevel

            canvas.drawRoundRect(rect, 24f, 24f, if (isUnlocked) btnPaint else lockedCardPaint)
            canvas.drawRoundRect(rect, 24f, 24f, modalStrokePaint)

            canvas.drawText(
                "Уровень $levelNum",
                rect.centerX(),
                rect.centerY() - 6f,
                hudTextPaint.apply { textAlign = Paint.Align.CENTER }
            )
            canvas.drawText(
                if (isUnlocked) "Играть" else "Закрыто",
                rect.centerX(),
                rect.centerY() + 36f,
                btnTextPaint
            )
            hudTextPaint.textAlign = Paint.Align.LEFT
        }
    }

    private fun drawEndModal(canvas: Canvas) {
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), overlayPaint)
        canvas.drawRoundRect(modalRect, 28f, 28f, modalCardPaint)
        canvas.drawRoundRect(modalRect, 28f, 28f, modalStrokePaint)

        val isWin = state == ScreenState.LEVEL_WIN
        val title = if (isWin) "Уровень $currentLevel пройден!" else "Выстрелы закончились"
        val sub = if (isWin) {
            "Звёзды: ${"★".repeat(earnedStars)}${"☆".repeat(3 - earnedStars)}   Очки: $score"
        } else {
            "Осталось целей: ${targets.count { !it.destroyed }}"
        }

        canvas.drawText(title, modalRect.centerX(), modalRect.top + 95f, titleCenterPaint)
        canvas.drawText(sub, modalRect.centerX(), modalRect.top + 165f, subtitleCenterPaint)

        canvas.drawRoundRect(modalSecondaryBtnRect, 18f, 18f, btnPaint)
        canvas.drawText("Уровни", modalSecondaryBtnRect.centerX(), modalSecondaryBtnRect.centerY() + 9f, btnTextPaint)

        canvas.drawRoundRect(modalPrimaryBtnRect, 18f, 18f, if (isWin) greenBtnPaint else accentBtnPaint)
        val primaryLabel = when {
            isWin && currentLevel < totalLevels -> "Дальше"
            isWin -> "Сначала"
            else -> "Повторить"
        }
        canvas.drawText(primaryLabel, modalPrimaryBtnRect.centerX(), modalPrimaryBtnRect.centerY() + 9f, btnTextPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            if (state == ScreenState.LEVEL_SELECT) {
                for (i in 0 until totalLevels) {
                    if (levelCardRects[i].contains(event.x, event.y) && (i + 1) <= unlockedLevel) {
                        startLevel(i + 1)
                        return true
                    }
                }
                return true
            }

            if (state == ScreenState.LEVEL_WIN || state == ScreenState.LEVEL_FAIL) {
                if (modalSecondaryBtnRect.contains(event.x, event.y)) {
                    state = ScreenState.LEVEL_SELECT
                    invalidate()
                    return true
                }
                if (modalPrimaryBtnRect.contains(event.x, event.y)) {
                    if (state == ScreenState.LEVEL_WIN) {
                        val next = if (currentLevel < totalLevels) currentLevel + 1 else 1
                        startLevel(next)
                    } else {
                        startLevel(currentLevel)
                    }
                    return true
                }
                return true
            }

            if (levelsBtnRect.contains(event.x, event.y)) {
                state = ScreenState.LEVEL_SELECT
                invalidate()
                return true
            }
            if (restartBtnRect.contains(event.x, event.y)) {
                startLevel(currentLevel)
                return true
            }
        }

        if (state != ScreenState.PLAYING || isProjectileFlying || shotsLeft <= 0) {
            return true
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (hypot(event.x - shooterAnchorX, event.y - shooterAnchorY) <= shooterRadius * 2.2f) {
                    isAiming = true
                    updateAimPosition(event.x, event.y)
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (isAiming) {
                    updateAimPosition(event.x, event.y)
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isAiming) {
                    isAiming = false
                    val pullDx = shooterAnchorX - shooterX
                    val pullDy = shooterAnchorY - shooterY
                    if (hypot(pullDx, pullDy) > 28f) {
                        shooterVx = (pullDx * 0.16f).coerceIn(-maxSpeed, maxSpeed)
                        shooterVy = (pullDy * 0.16f).coerceIn(-maxSpeed, maxSpeed)
                        shotsLeft--
                        isProjectileFlying = true
                        flightStartTime = System.currentTimeMillis()
                        playLaunchSound()
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    } else {
                        shooterX = shooterAnchorX
                        shooterY = shooterAnchorY
                    }
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun updateAimPosition(touchX: Float, touchY: Float) {
        val maxPull = 230f
        val dx = touchX - shooterAnchorX
        val dy = touchY - shooterAnchorY
        val dist = hypot(dx, dy)
        if (dist > maxPull) {
            shooterX = shooterAnchorX + (dx / dist) * maxPull
            shooterY = shooterAnchorY + (dy / dist) * maxPull
        } else {
            shooterX = touchX
            shooterY = touchY
        }
    }
}
