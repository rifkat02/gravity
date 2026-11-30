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

    private val maxSpeed = 28f
    private val maxAngularSpeed = 2.5f

    private var topInset = 0f
    private var bottomInset = 0f

    private var draggedApp: AppItem? = null
    private var touchStartX = 0f
    private var touchStartY = 0f
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var isDraggingMoved = false

    private var lastHapticTime = 0L

    private val bgDimPaint = Paint().apply {
        color = Color.argb(95, 10, 12, 20)
    }

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(90, 0, 0, 0)
    }

    private val glassBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.argb(120, 255, 255, 255)
    }

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(160, 255, 255, 255)
        textSize = 34f
        textAlign = Paint.Align.CENTER
    }

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDoubleTap(e: MotionEvent): Boolean {
            if (draggedApp == null) {
                arrangeInGrid()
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
        gx = (-sensorX * 0.9f).coerceIn(-12f, 12f)
        gy = (sensorY * 0.9f).coerceIn(-12f, 12f)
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
            val iconDiameter = (58 * density).toInt()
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
                arrangeInGrid()
                invalidate()
            }
        }.start()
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

        paint.color = Color.argb(235, 30, 34, 46)
        canvas.drawCircle(radius, radius, radius, paint)

        val shader = BitmapShader(raw, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        paint.shader = shader
        canvas.drawCircle(radius, radius, radius * 0.92f, paint)

        return output
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgDimPaint)

        stepPhysics()

        for (app in apps) {
            canvas.save()
            canvas.translate(app.x, app.y)

            canvas.drawCircle(4f, 8f, app.radius, shadowPaint)

            canvas.rotate(app.angle)
            canvas.drawBitmap(app.iconBitmap, -app.radius, -app.radius, bitmapPaint)

            canvas.drawCircle(0f, 0f, app.radius - 1.5f, glassBorderPaint)
            canvas.restore()
        }

        if (apps.isNotEmpty()) {
            canvas.drawText(
                "Двойной тап — собрать в сетку",
                width / 2f,
                height - bottomInset - 28f,
                hintPaint
            )
        }

        postInvalidateOnAnimation()
    }

    private fun stepPhysics() {
        if (width == 0 || height == 0) return

        val damping = 0.96f
        val bounce = 0.32f
        val minX = 0f
        val maxX = width.toFloat()
        val minY = topInset
        val maxY = height.toFloat() - bottomInset - 60f

        for (app in apps) {
            if (app.isDragged) continue

            app.vx = ((app.vx + gx * 0.25f) * damping).coerceIn(-maxSpeed, maxSpeed)
            app.vy = ((app.vy + gy * 0.25f) * damping).coerceIn(-maxSpeed, maxSpeed)

            app.x += app.vx
            app.y += app.vy

            app.vAngle = (app.vAngle * 0.86f).coerceIn(-maxAngularSpeed, maxAngularSpeed)
            app.angle = (app.angle + app.vAngle) % 360f

            if (app.x - app.radius < minX) {
                app.x = minX + app.radius
                triggerMicroHaptic(abs(app.vx))
                app.vx = -app.vx * bounce
                app.vAngle = (app.vAngle + app.vy * 0.02f).coerceIn(-maxAngularSpeed, maxAngularSpeed)
            } else if (app.x + app.radius > maxX) {
                app.x = maxX - app.radius
                triggerMicroHaptic(abs(app.vx))
                app.vx = -app.vx * bounce
                app.vAngle = (app.vAngle - app.vy * 0.02f).coerceIn(-maxAngularSpeed, maxAngularSpeed)
            }

            if (app.y - app.radius < minY) {
                app.y = minY + app.radius
                triggerMicroHaptic(abs(app.vy))
                app.vy = -app.vy * bounce
                app.vAngle = (app.vAngle - app.vx * 0.02f).coerceIn(-maxAngularSpeed, maxAngularSpeed)
            } else if (app.y + app.radius > maxY) {
                app.y = maxY - app.radius
                triggerMicroHaptic(abs(app.vy))
                app.vy = -app.vy * bounce
                app.vAngle = (app.vAngle + app.vx * 0.02f).coerceIn(-maxAngularSpeed, maxAngularSpeed)
            }
        }

        repeat(3) {
            for (i in 0 until apps.size) {
                val a = apps[i]
                for (j in i + 1 until apps.size) {
                    val b = apps[j]
                    val dx = b.x - a.x
                    val dy = b.y - a.y
                    val distSq = dx * dx + dy * dy
                    val minDist = a.radius + b.radius + 4f

                    if (distSq < minDist * minDist && distSq > 0.001f) {
                        val dist = sqrt(distSq)
                        val nx = dx / dist
                        val ny = dy / dist
                        val overlap = minDist - dist

                        val moveX = nx * overlap * 0.5f
                        val moveY = ny * overlap * 0.5f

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

                        if (velAlongNormal < 0) {
                            val impulse = -(1f + bounce) * velAlongNormal * 0.5f
                            if (!a.isDragged) {
                                a.vx = (a.vx - impulse * nx).coerceIn(-maxSpeed, maxSpeed)
                                a.vy = (a.vy - impulse * ny).coerceIn(-maxSpeed, maxSpeed)
                                a.vAngle = (a.vAngle - impulse * 0.03f).coerceIn(-maxAngularSpeed, maxAngularSpeed)
                            }
                            if (!b.isDragged) {
                                b.vx = (b.vx + impulse * nx).coerceIn(-maxSpeed, maxSpeed)
                                b.vy = (b.vy + impulse * ny).coerceIn(-maxSpeed, maxSpeed)
                                b.vAngle = (b.vAngle + impulse * 0.03f).coerceIn(-maxAngularSpeed, maxAngularSpeed)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun triggerMicroHaptic(speed: Float) {
        val now = System.currentTimeMillis()
        if (speed > 14f && now - lastHapticTime > 70L) {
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
                    hypot(event.x - app.x, event.y - app.y) <= app.radius * 1.15f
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
