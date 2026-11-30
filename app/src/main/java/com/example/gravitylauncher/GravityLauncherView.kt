package com.example.gravitylauncher

import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.Drawable
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.*
import kotlin.random.Random

class GravityLauncherView(context: Context) : View(context) {

    private val apps = mutableListOf<AppItem>()

    private var gx = 0f
    private var gy = 9.8f
    private var targetGx = 0f
    private var targetGy = 9.8f

    private val maxSpeed = 20f

    private var topInset = 0f
    private var bottomInset = 0f

    private var draggedApp: AppItem? = null
    private var touchStartX = 0f
    private var touchStartY = 0f
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var isDraggingMoved = false

    private var lastHapticTime = 0L
    private var lastDropSpawnTime = 0L
    private var nextDropIndex = 0
    private var isRainMode = true
    private var animTime = 0f

    private val bgDimPaint = Paint().apply {
        color = Color.argb(110, 12, 18, 32)
    }

    private val cloudShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(95, 25, 34, 54)
    }

    private val cloudBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(210, 185, 205, 230)
    }

    private val cloudHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(120, 245, 250, 255)
    }

    private val dropWaterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(165, 120, 195, 255)
    }

    private val dropHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
        color = Color.argb(185, 225, 245, 255)
    }

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(75, 0, 0, 0)
    }

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(170, 255, 255, 255)
        textSize = 34f
        textAlign = Paint.Align.CENTER
    }

    private val dropPath = Path()
    private val dropRect = RectF()

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDoubleTap(e: MotionEvent): Boolean {
            if (draggedApp == null) {
                if (isRainMode) {
                    isRainMode = false
                    arrangeInGrid()
                } else {
                    startRainFromCloud()
                }
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                return true
            }
            return false
        }
    })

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
            val iconDiameter = (56 * density).toInt()
            val radius = iconDiameter / 2f

            val loaded = mutableListOf<AppItem>()
            for (info in resolveInfos) {
                val pkg = info.activityInfo.packageName
                if (pkg == myPackage) continue
                val label = info.loadLabel(pm).toString()
                val drawable = info.loadIcon(pm)
                val circularBmp = createCircularIcon(drawable, iconDiameter)

                loaded.add(
                    AppItem(
                        label = label,
                        packageName = pkg,
                        iconBitmap = circularBmp,
                        x = Random.nextFloat() * 600f + 100f,
                        y = Random.nextFloat() * 400f + 150f,
                        radius = radius
                    )
                )
            }

            post {
                apps.clear()
                apps.addAll(loaded.sortedBy { it.label.lowercase() })
                if (isRainMode) {
                    startRainFromCloud()
                } else {
                    arrangeInGrid()
                }
                invalidate()
            }
        }.start()
    }

    fun startRainFromCloud() {
        if (apps.isEmpty()) return
        isRainMode = true
        val cloudCenterY = getCloudCenterY()
        val w = if (width > 0) width.toFloat() else 1080f

        apps.forEachIndexed { idx, app ->
            app.x = Random.nextFloat() * (w * 0.6f) + (w * 0.2f)
            app.y = cloudCenterY
            app.vx = 0f
            app.vy = 0f
            app.angle = 0f
            app.vAngle = 0f
            app.isDragged = false
            // Скрываем до момента, пока капля не выйдет из тучи
            if (idx > 0) {
                app.y = -app.radius * 4f
            }
        }
        nextDropIndex = 1
        lastDropSpawnTime = System.currentTimeMillis()
    }

    private fun spawnNextDropIfNeeded() {
        if (!isRainMode || apps.isEmpty() || width == 0) return
        val now = System.currentTimeMillis()
        if (nextDropIndex < apps.size && now - lastDropSpawnTime >= 160L) {
            val app = apps[nextDropIndex]
            val cloudOffsetX = (gx * 16f).coerceIn(-140f, 140f)
            val spread = min(width * 0.36f, 260f)
            app.x = (width / 2f + cloudOffsetX + Random.nextFloat() * spread * 2f - spread)
                .coerceIn(app.radius + 24f, width - app.radius - 24f)
            app.y = getCloudCenterY() + 18f
            app.vx = Random.nextFloat() * 1.4f - 0.7f
            app.vy = 2.5f
            nextDropIndex++
            lastDropSpawnTime = now
        }
    }

    fun arrangeInGrid() {
        if (width == 0 || apps.isEmpty()) return
        val r = apps.first().radius
        val spacing = r * 2.45f
        val cols = max(4, ((width - spacing) / spacing).toInt())
        val startX = (width - (cols - 1) * spacing) / 2f
        val startY = topInset + r * 2.2f

        apps.forEachIndexed { index, app ->
            val col = index % cols
            val row = index / cols
            app.x = startX + col * spacing
            app.y = startY + row * spacing
            app.vx = 0f
            app.vy = 0f
            app.angle = 0f
            app.vAngle = 0f
        }
    }

    private fun createCircularIcon(drawable: Drawable, size: Int): Bitmap {
        val raw = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val rawCanvas = Canvas(raw)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(rawCanvas)

        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val radius = size / 2f

        paint.color = Color.argb(225, 24, 34, 52)
        canvas.drawCircle(radius, radius, radius, paint)

        val shader = BitmapShader(raw, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        paint.shader = shader
        canvas.drawCircle(radius, radius, radius * 0.90f, paint)

        return output
    }

    private fun getCloudCenterY(): Float {
        return topInset + (if (height > 0) height * 0.13f else 180f)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        animTime += 0.03f
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgDimPaint)

        spawnNextDropIfNeeded()
        stepPhysics()

        // Рисуем активные капли-приложения
        for (app in apps) {
            if (app.y < -app.radius * 3f && isRainMode) continue
            drawRainDropApp(canvas, app)
        }

        // Рисуем тучу поверх верхней части, откуда капают приложения
        if (isRainMode && width > 0) {
            drawCloud(canvas)
        }

        if (apps.isNotEmpty()) {
            val hintText = if (isRainMode) {
                "Двойной тап — сетка"
            } else {
                "Двойной тап — дождь из тучи"
            }
            canvas.drawText(
                hintText,
                width / 2f,
                height - bottomInset - 26f,
                hintPaint
            )
        }

        postInvalidateOnAnimation()
    }

    private fun drawCloud(canvas: Canvas) {
        val cx = width / 2f + (gx * 16f).coerceIn(-140f, 140f) + sin(animTime * 0.8f) * 8f
        val cy = getCloudCenterY() + cos(animTime * 1.1f) * 4f
        val baseR = min(width * 0.14f, 125f)

        // Тень под тучей
        canvas.drawCircle(cx - baseR * 1.2f, cy + 16f, baseR * 0.72f, cloudShadowPaint)
        canvas.drawCircle(cx, cy + 20f, baseR * 0.92f, cloudShadowPaint)
        canvas.drawCircle(cx + baseR * 1.25f, cy + 16f, baseR * 0.75f, cloudShadowPaint)

        // Основной объём тучи
        canvas.drawCircle(cx - baseR * 1.25f, cy + 8f, baseR * 0.72f, cloudBodyPaint)
        canvas.drawCircle(cx - baseR * 0.55f, cy - 12f, baseR * 0.85f, cloudBodyPaint)
        canvas.drawCircle(cx + baseR * 0.45f, cy - 10f, baseR * 0.82f, cloudBodyPaint)
        canvas.drawCircle(cx + baseR * 1.25f, cy + 8f, baseR * 0.75f, cloudBodyPaint)
        canvas.drawRoundRect(
            cx - baseR * 1.55f,
            cy - 4f,
            cx + baseR * 1.55f,
            cy + baseR * 0.68f,
            baseR * 0.35f,
            baseR * 0.35f,
            cloudBodyPaint
        )

        // Лёгкий блик сверху тучи
        canvas.drawCircle(cx - baseR * 0.55f, cy - 22f, baseR * 0.45f, cloudHighlightPaint)
        canvas.drawCircle(cx + baseR * 0.45f, cy - 20f, baseR * 0.42f, cloudHighlightPaint)
    }

    private fun drawRainDropApp(canvas: Canvas, app: AppItem) {
        val speed = hypot(app.vx, app.vy)
        // Лёгкая каплевидная вытянутость при быстром падении
        val stretch = if (isRainMode && !app.isDragged) {
            (speed / maxSpeed).coerceIn(0f, 0.35f)
        } else {
            0f
        }

        val dropRadius = app.radius * 1.14f
        val rx = dropRadius * (1f - stretch * 0.25f)
        val ry = dropRadius * (1f + stretch * 0.45f)

        canvas.save()
        canvas.translate(app.x, app.y)

        // Мягкая тень
        canvas.drawCircle(3f, 7f, dropRadius * 0.95f, shadowPaint)

        // Тело капли
        dropPath.reset()
        dropRect.set(-rx, -ry * 0.7f, rx, ry)
        dropPath.addArc(dropRect, 0f, 180f)
        // Заострённая верхушка капли, направленная против вектора падения
        val tipY = -ry * (1.28f + stretch * 0.5f)
        dropPath.quadTo(-rx, -ry * 0.1f, 0f, tipY)
        dropPath.quadTo(rx, -ry * 0.1f, rx, ry * 0.15f)
        dropPath.close()

        canvas.drawPath(dropPath, dropWaterPaint)
        canvas.drawPath(dropPath, dropHighlightPaint)

        // Иконка приложения внутри капли
        val iconYOffset = ry * 0.12f
        canvas.drawBitmap(
            app.iconBitmap,
            -app.radius,
            iconYOffset - app.radius,
            bitmapPaint
        )

        canvas.restore()
    }

    private fun stepPhysics() {
        if (width == 0 || height == 0) return

        val alpha = 0.14f
        gx += (targetGx - gx) * alpha
        gy += (targetGy - gy) * alpha

        val damping = 0.93f
        val bounce = 0.18f
        val gravityScale = 0.05f
        val minX = 0f
        val maxX = width.toFloat()
        val minY = if (isRainMode) -apps.firstOrNull()!!.radius * 4f else topInset
        val maxY = height.toFloat() - bottomInset - 56f

        for (app in apps) {
            if (app.isDragged) continue
            if (isRainMode && app.y < -app.radius * 3f) continue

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
                if (abs(app.vx) > 4f) triggerMicroHaptic(abs(app.vx))
                app.vx = if (abs(app.vx) < 0.8f) 0f else -app.vx * bounce
            } else if (app.x + app.radius > maxX) {
                app.x = maxX - app.radius
                if (abs(app.vx) > 4f) triggerMicroHaptic(abs(app.vx))
                app.vx = if (abs(app.vx) < 0.8f) 0f else -app.vx * bounce
            }

            if (!isRainMode && app.y - app.radius < minY) {
                app.y = minY + app.radius
                if (abs(app.vy) > 4f) triggerMicroHaptic(abs(app.vy))
                app.vy = if (abs(app.vy) < 0.8f) 0f else -app.vy * bounce
            } else if (app.y + app.radius > maxY) {
                app.y = maxY - app.radius
                if (abs(app.vy) > 4f) triggerMicroHaptic(abs(app.vy))
                app.vy = if (abs(app.vy) < 0.8f) 0f else -app.vy * bounce
            }
        }

        repeat(6) {
            for (i in 0 until apps.size) {
                val a = apps[i]
                if (isRainMode && a.y < -a.radius * 2f) continue
                for (j in i + 1 until apps.size) {
                    val b = apps[j]
                    if (isRainMode && b.y < -b.radius * 2f) continue

                    val dx = b.x - a.x
                    val dy = b.y - a.y
                    val distSq = dx * dx + dy * dy
                    val minDist = a.radius + b.radius + 4f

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
                            val effectiveBounce = if (abs(velAlongNormal) < 1.2f) 0f else bounce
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
        gestureDetector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchStartX = event.x
                touchStartY = event.y
                lastTouchX = event.x
                lastTouchY = event.y
                isDraggingMoved = false

                draggedApp = apps.asReversed().firstOrNull { app ->
                    hypot(event.x - app.x, event.y - app.y) <= app.radius * 1.2f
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
