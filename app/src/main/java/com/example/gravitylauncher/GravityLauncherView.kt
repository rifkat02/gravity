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
    private var gy = 0f
    private var targetGx = 0f
    private var targetGy = 0f

    private val maxSpeed = 14f

    private var topInset = 0f
    private var bottomInset = 0f

    private var draggedApp: AppItem? = null
    private var touchStartX = 0f
    private var touchStartY = 0f
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var isDraggingMoved = false

    private var lastHapticTime = 0L
    private var isAquariumMode = true
    private var animTime = 0f

    private val waterTintPaint = Paint().apply {
        color = Color.argb(115, 8, 28, 46)
    }

    private val fishBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(155, 95, 195, 235)
    }

    private val fishOutlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
        color = Color.argb(190, 210, 245, 255)
    }

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(65, 0, 10, 20)
    }

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(175, 235, 250, 255)
        textSize = 34f
        textAlign = Paint.Align.CENTER
    }

    private val fishPath = Path()
    private val tailPath = Path()
    private val bodyRect = RectF()

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDoubleTap(e: MotionEvent): Boolean {
            if (draggedApp == null) {
                if (isAquariumMode) {
                    isAquariumMode = false
                    arrangeInGrid()
                } else {
                    startAquarium()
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
        // В воде рыбки реагируют на наклон телефона, но не падают камнем вниз
        var nx = -sensorX * 0.45f
        var ny = (sensorY - 4.5f) * 0.35f

        if (abs(nx) < 0.2f) nx = 0f
        if (abs(ny) < 0.2f) ny = 0f

        targetGx = nx.coerceIn(-6f, 6f)
        targetGy = ny.coerceIn(-6f, 6f)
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
            val iconDiameter = (54 * density).toInt()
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
                        y = Random.nextFloat() * 600f + 150f,
                        vx = Random.nextFloat() * 3f - 1.5f,
                        vy = Random.nextFloat() * 2f - 1f,
                        radius = radius
                    )
                )
            }

            post {
                apps.clear()
                apps.addAll(loaded.sortedBy { it.label.lowercase() })
                if (isAquariumMode) {
                    startAquarium()
                } else {
                    arrangeInGrid()
                }
                invalidate()
            }
        }.start()
    }

    fun startAquarium() {
        if (apps.isEmpty()) return
        isAquariumMode = true
        val w = if (width > 0) width.toFloat() else 1080f
        val h = if (height > 0) height.toFloat() else 1920f

        apps.forEachIndexed { i, app ->
            app.x = Random.nextFloat() * max(100f, w - app.radius * 4f) + app.radius * 2f
            app.y = Random.nextFloat() * max(150f, h - topInset - bottomInset - app.radius * 5f) + topInset + app.radius * 2f
            val dir = if (i % 2 == 0) 1f else -1f
            app.vx = dir * (Random.nextFloat() * 1.8f + 0.8f)
            app.vy = Random.nextFloat() * 1.2f - 0.6f
            app.angle = if (dir > 0f) 0f else 180f
            app.vAngle = 0f
            app.isDragged = false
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

        paint.color = Color.argb(230, 18, 36, 54)
        canvas.drawCircle(radius, radius, radius, paint)

        val shader = BitmapShader(raw, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        paint.shader = shader
        canvas.drawCircle(radius, radius, radius * 0.90f, paint)

        return output
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        animTime += 0.08f
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), waterTintPaint)

        stepPhysics()

        for ((index, app) in apps.withIndex()) {
            drawFishApp(canvas, app, index)
        }

        if (apps.isNotEmpty()) {
            val hint = if (isAquariumMode) {
                "Двойной тап — сетка"
            } else {
                "Двойной тап — аквариум с рыбками"
            }
            canvas.drawText(
                hint,
                width / 2f,
                height - bottomInset - 26f,
                hintPaint
            )
        }

        postInvalidateOnAnimation()
    }

    private fun drawFishApp(canvas: Canvas, app: AppItem, index: Int) {
        val speed = hypot(app.vx, app.vy)
        val targetAngle = if (isAquariumMode && speed > 0.25f) {
            Math.toDegrees(atan2(app.vy.toDouble(), app.vx.toDouble())).toFloat()
        } else {
            0f
        }

        // Плавный разворот без резких скачков
        val diff = ((targetAngle - app.angle + 540f) % 360f) - 180f
        app.angle = (app.angle + diff * 0.12f) % 360f

        val bodyRx = app.radius * 1.25f
        val bodyRy = app.radius * 1.04f

        canvas.save()
        canvas.translate(app.x, app.y)

        // Мягкая тень в воде
        canvas.drawCircle(3f, 7f, app.radius * 0.92f, shadowPaint)

        // Поворачиваем корпус и хвост по направлению плавания
        canvas.save()
        canvas.rotate(app.angle)

        // Виляющий хвостик слева (в локальных координатах «нос» направлен в +X)
        val wag = sin(animTime * 2.2f + index * 0.9f) * (app.radius * 0.24f)
        tailPath.reset()
        tailPath.moveTo(-bodyRx * 0.85f, 0f)
        tailPath.lineTo(-bodyRx * 1.45f, -bodyRy * 0.58f + wag)
        tailPath.lineTo(-bodyRx * 1.28f, wag * 0.4f)
        tailPath.lineTo(-bodyRx * 1.45f, bodyRy * 0.58f + wag)
        tailPath.close()
        canvas.drawPath(tailPath, fishBodyPaint)
        canvas.drawPath(tailPath, fishOutlinePaint)

        // Овальное «туловище» рыбки
        fishPath.reset()
        bodyRect.set(-bodyRx, -bodyRy, bodyRx, bodyRy)
        fishPath.addOval(bodyRect, Path.Direction.CW)
        canvas.drawPath(fishPath, fishBodyPaint)
        canvas.drawPath(fishPath, fishOutlinePaint)

        canvas.restore()

        // Саму иконку приложения рисуем прямо, чтобы значок легко читался
        canvas.drawBitmap(app.iconBitmap, -app.radius, -app.radius, bitmapPaint)

        canvas.restore()
    }

    private fun stepPhysics() {
        if (width == 0 || height == 0 || apps.isEmpty()) return

        val alpha = 0.12f
        gx += (targetGx - gx) * alpha
        gy += (targetGy - gy) * alpha

        val minX = 0f
        val maxX = width.toFloat()
        val minY = topInset
        val maxY = height.toFloat() - bottomInset - 56f

        for ((index, app) in apps.withIndex()) {
            if (app.isDragged) continue

            if (isAquariumMode) {
                // Лёгкое «плавание» рыбки + влияние наклона телефона
                val swimImpulseX = cos(animTime * 0.55f + index * 1.3f) * 0.04f
                val swimImpulseY = sin(animTime * 0.7f + index * 1.7f) * 0.035f

                app.vx = ((app.vx + gx * 0.04f + swimImpulseX) * 0.975f).coerceIn(-maxSpeed, maxSpeed)
                app.vy = ((app.vy + gy * 0.04f + swimImpulseY) * 0.975f).coerceIn(-maxSpeed, maxSpeed)

                // Не даём рыбкам совсем замирать на месте
                if (hypot(app.vx, app.vy) < 0.7f) {
                    val fallbackDir = if (index % 2 == 0) 1f else -1f
                    app.vx += fallbackDir * 0.12f
                }
            } else {
                app.vx *= 0.85f
                app.vy *= 0.85f
                if (abs(app.vx) < 0.1f) app.vx = 0f
                if (abs(app.vy) < 0.1f) app.vy = 0f
            }

            app.x += app.vx
            app.y += app.vy

            val marginX = app.radius * 1.35f
            val marginY = app.radius * 1.15f

            if (app.x - marginX < minX) {
                app.x = minX + marginX
                if (abs(app.vx) > 5f) triggerMicroHaptic(abs(app.vx))
                app.vx = abs(app.vx) * 0.85f + 0.5f
            } else if (app.x + marginX > maxX) {
                app.x = maxX - marginX
                if (abs(app.vx) > 5f) triggerMicroHaptic(abs(app.vx))
                app.vx = -abs(app.vx) * 0.85f - 0.5f
            }

            if (app.y - marginY < minY) {
                app.y = minY + marginY
                if (abs(app.vy) > 5f) triggerMicroHaptic(abs(app.vy))
                app.vy = abs(app.vy) * 0.85f + 0.35f
            } else if (app.y + marginY > maxY) {
                app.y = maxY - marginY
                if (abs(app.vy) > 5f) triggerMicroHaptic(abs(app.vy))
                app.vy = -abs(app.vy) * 0.85f - 0.35f
            }
        }

        // Мягкое расхождение рыбок при встрече, чтобы не наезжали друг на друга
        repeat(4) {
            for (i in 0 until apps.size) {
                val a = apps[i]
                for (j in i + 1 until apps.size) {
                    val b = apps[j]
                    val dx = b.x - a.x
                    val dy = b.y - a.y
                    val distSq = dx * dx + dy * dy
                    val minDist = a.radius + b.radius + 14f

                    if (distSq < minDist * minDist && distSq > 0.001f) {
                        val dist = sqrt(distSq)
                        val nx = dx / dist
                        val ny = dy / dist
                        val overlap = (minDist - dist) * 0.35f

                        if (!a.isDragged) {
                            a.x -= nx * overlap
                            a.y -= ny * overlap
                        }
                        if (!b.isDragged) {
                            b.x += nx * overlap
                            b.y += ny * overlap
                        }

                        if (isAquariumMode) {
                            if (!a.isDragged) {
                                a.vx = (a.vx - nx * 0.25f).coerceIn(-maxSpeed, maxSpeed)
                                a.vy = (a.vy - ny * 0.25f).coerceIn(-maxSpeed, maxSpeed)
                            }
                            if (!b.isDragged) {
                                b.vx = (b.vx + nx * 0.25f).coerceIn(-maxSpeed, maxSpeed)
                                b.vy = (b.vy + ny * 0.25f).coerceIn(-maxSpeed, maxSpeed)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun triggerMicroHaptic(speed: Float) {
        val now = System.currentTimeMillis()
        if (speed > 10f && now - lastHapticTime > 100L) {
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
                    hypot(event.x - app.x, event.y - app.y) <= app.radius * 1.25f
                }
                draggedApp?.apply {
                    isDragged = true
                    vx = 0f
                    vy = 0f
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
                    app.vx = (dx * 0.6f).coerceIn(-maxSpeed, maxSpeed)
                    app.vy = (dy * 0.6f).coerceIn(-maxSpeed, maxSpeed)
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
