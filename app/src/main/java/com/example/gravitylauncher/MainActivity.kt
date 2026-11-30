package com.example.gravitylauncher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.sqrt

class MainActivity : AppCompatActivity(), SensorEventListener {

    private lateinit var launcherView: GravityLauncherView
    private lateinit var sensorManager: SensorManager
    private var gravitySensor: Sensor? = null

    private var lastShakeTime = 0L

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            launcherView.loadInstalledApps()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        launcherView = GravityLauncherView(this)
        setContentView(launcherView)

        ViewCompat.setOnApplyWindowInsetsListener(launcherView) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            launcherView.setSystemInsets(bars.top, bars.bottom)
            insets
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // На главном экране лаунчера системный «Назад» не закрывает приложение
            }
        })

        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        gravitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        launcherView.refreshDefaultLauncherState()
        launcherView.loadInstalledApps()

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(packageReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(packageReceiver, filter)
        }
    }

    override fun onResume() {
        super.onResume()
        launcherView.refreshDefaultLauncherState()
        gravitySensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    override fun onPause() {
        super.onPause()
        sensorManager.unregisterListener(this)
    }

    override fun onDestroy() {
        launcherView.releaseSounds()
        unregisterReceiver(packageReceiver)
        super.onDestroy()
    }

    override fun onSensorChanged(event: SensorEvent) {
        val sx = event.values[0]
        val sy = event.values[1]
        val sz = event.values[2]

        launcherView.updateGravity(sx, sy)

        // Оценка встряхивания по отклонению модуля вектора от ~9.8 м/с²
        val totalForce = sqrt((sx * sx + sy * sy + sz * sz).toDouble()).toFloat()
        val deltaForce = kotlin.math.abs(totalForce - SensorManager.GRAVITY_EARTH)
        val now = System.currentTimeMillis()
        if (deltaForce > 9.5f && now - lastShakeTime > 650L) {
            lastShakeTime = now
            launcherView.shakeApps()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
