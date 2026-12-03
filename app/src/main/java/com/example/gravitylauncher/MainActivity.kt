package com.example.gravitylauncher

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class MainActivity : AppCompatActivity() {

    private lateinit var gameView: GravityLauncherView

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        gameView = GravityLauncherView(this)
        setContentView(gameView)

        ViewCompat.setOnApplyWindowInsetsListener(gameView) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            gameView.setSystemInsets(bars.top, bars.bottom)
            insets
        }

        gameView.loadIconsAndStart()
    }

    override fun onDestroy() {
        gameView.releaseSounds()
        super.onDestroy()
    }
}
