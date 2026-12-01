package com.example.gravitylauncher

import android.graphics.Bitmap

data class AppItem(
    val label: String,
    val packageName: String,
    val iconBitmap: Bitmap,
    var x: Float,
    var y: Float,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var angle: Float = 0f,
    var vAngle: Float = 0f,
    var radius: Float,
    var isDragged: Boolean = false,
    var inWindow: Boolean = false
)
