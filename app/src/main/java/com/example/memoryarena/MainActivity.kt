package com.example.memoryarena

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.memoryarena.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: SharedPreferences
    private var highScore = 0
    private var unlockedLevel = 1
    private var selectedLevel = 1
    private var hasRevivedCurrentRun = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = getSharedPreferences("MemoryArenaPrefs", Context.MODE_PRIVATE)
        highScore = prefs.getInt("HIGH_SCORE", 0)
        unlockedLevel = prefs.getInt("UNLOCKED_LEVEL", 1)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        WindowInsetsControllerCompat(window, binding.root).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, windowInsets ->
            val safeInsets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            binding.gameplayControlsLayout.setPadding(
                safeInsets.left,
                safeInsets.top,
                safeInsets.right,
                safeInsets.bottom
            )
            binding.gameSurfaceView.setSafeInsets(
                safeInsets.left,
                safeInsets.top,
                safeInsets.right,
                safeInsets.bottom
            )
            windowInsets
        }
        ViewCompat.requestApplyInsets(binding.root)

        binding.gameSurfaceView.highScore = highScore
        updateHighScoreUI()
        updateLevelMapButtonsUI()

        binding.btnStartGame.setOnClickListener {
            hasRevivedCurrentRun = false
            binding.gameSurfaceView.startLevel(selectedLevel)
            showGameplayUI()
        }

        // Level Map Select Buttons
        binding.btnLvl1.setOnClickListener { selectLevel(1) }
        binding.btnLvl2.setOnClickListener { if (unlockedLevel >= 2) selectLevel(2) }
        binding.btnLvl3.setOnClickListener { if (unlockedLevel >= 3) selectLevel(3) }
        binding.btnLvl4.setOnClickListener { if (unlockedLevel >= 4) selectLevel(4) }

        // Next Level Button on Level Clear Victory Screen
        binding.btnNextLevel.setOnClickListener {
            selectedLevel++
            hasRevivedCurrentRun = false
            binding.gameSurfaceView.startLevel(selectedLevel)
            showGameplayUI()
        }

        binding.btnClearLevelMap.setOnClickListener {
            showStartScreen()
        }

        binding.btnGameOverMap.setOnClickListener {
            showStartScreen()
        }

        // Control Mode Buttons
        binding.btnControlMode.setOnClickListener { toggleControlMode() }
        binding.btnControlModeHud.setOnClickListener { toggleControlMode() }

        // Music Track Buttons
        binding.btnMusicTrack.setOnClickListener { changeMusicTrack() }
        binding.btnMusicHud.setOnClickListener { changeMusicTrack() }

        // Background Theme Buttons
        binding.btnChangeBg.setOnClickListener { changeBackgroundTheme() }
        binding.btnChangeBgHud.setOnClickListener { changeBackgroundTheme() }

        binding.btnReviveAd.setOnClickListener {
            if (!hasRevivedCurrentRun) {
                hasRevivedCurrentRun = true
                Toast.makeText(this, "Simulating Reward Video Ad... Reviving Divine Rocket!", Toast.LENGTH_SHORT).show()
                binding.gameSurfaceView.reviveGame()
                showGameplayUI()
            }
        }

        binding.btnRestart.setOnClickListener {
            hasRevivedCurrentRun = false
            binding.gameSurfaceView.startLevel(selectedLevel)
            showGameplayUI()
        }

        binding.gameSurfaceView.onLevelClearedListener = { clearedLevel ->
            if (clearedLevel >= unlockedLevel) {
                unlockedLevel = clearedLevel + 1
                prefs.edit().putInt("UNLOCKED_LEVEL", unlockedLevel).apply()
            }
            runOnUiThread {
                binding.tvClearLevelTitle.text = "LEVEL $clearedLevel COMPLETE!"
                updateLevelMapButtonsUI()
                showLevelClearScreen()
            }
        }

        binding.gameSurfaceView.onGameOverListener = { finalScore ->
            if (finalScore > highScore) {
                highScore = finalScore
                prefs.edit().putInt("HIGH_SCORE", highScore).apply()
                binding.gameSurfaceView.highScore = highScore
            }
            runOnUiThread {
                binding.tvFinalScore.text = "Final Score: $finalScore"
                updateHighScoreUI()
                binding.btnReviveAd.isEnabled = !hasRevivedCurrentRun
                showGameOverScreen()
            }
        }
    }

    private fun selectLevel(level: Int) {
        selectedLevel = level
        updateLevelMapButtonsUI()
        Toast.makeText(this, "LEVEL $level MISSION SELECTED", Toast.LENGTH_SHORT).show()
    }

    private fun updateLevelMapButtonsUI() {
        binding.btnLvl1.text = if (selectedLevel == 1) "LV 1 ★" else "LV 1"
        binding.btnLvl2.text = if (unlockedLevel >= 2) (if (selectedLevel == 2) "LV 2 ★" else "LV 2") else "LV 2 🔒"
        binding.btnLvl3.text = if (unlockedLevel >= 3) (if (selectedLevel == 3) "LV 3 ★" else "LV 3") else "LV 3 🔒"
        binding.btnLvl4.text = if (unlockedLevel >= 4) (if (selectedLevel == 4) "LV 4 ★" else "LV 4") else "LV 4 🔒"

        binding.btnLvl1.isEnabled = true
        binding.btnLvl2.isEnabled = unlockedLevel >= 2
        binding.btnLvl3.isEnabled = unlockedLevel >= 3
        binding.btnLvl4.isEnabled = unlockedLevel >= 4
    }

    private fun toggleControlMode() {
        val newMode = binding.gameSurfaceView.toggleControlMode()
        val modeLabel = if (newMode == GameSurfaceView.ControlMode.TWIN_STICK_MANUAL) "TWIN-STICK MANUAL" else "AUTO-LOCK TARGET"
        val hudLabel = if (newMode == GameSurfaceView.ControlMode.TWIN_STICK_MANUAL) "TWIN-STICK" else "AUTO-LOCK"
        binding.btnControlMode.text = "MODE: $modeLabel"
        binding.btnControlModeHud.text = hudLabel
    }

    private fun changeMusicTrack() {
        val trackNum = binding.gameSurfaceView.nextMusicTrack()
        val label = if (trackNum == 0) "MUSIC: OFF 🔇" else "MUSIC: TRACK $trackNum 🎵"
        val hudLabel = if (trackNum == 0) "OFF 🔇" else "TRK $trackNum 🎵"
        binding.btnMusicTrack.text = label
        binding.btnMusicHud.text = hudLabel
    }

    private fun changeBackgroundTheme() {
        val newTheme = binding.gameSurfaceView.nextBackgroundTheme()
        val themeName = newTheme.name.replace("_", " ")
        binding.btnChangeBg.text = "BG THEME: $themeName"
        binding.btnChangeBgHud.text = themeName.substring(0, Math.min(8, themeName.length))
    }

    private fun updateHighScoreUI() {
        binding.tvStartHighScore.text = "HIGH SCORE: $highScore"
        binding.tvGameOverHighScore.text = "HIGH SCORE: $highScore"
    }

    private fun showStartScreen() {
        binding.startScreenLayout.visibility = View.VISIBLE
        binding.gameplayControlsLayout.visibility = View.GONE
        binding.gameOverScreenLayout.visibility = View.GONE
        binding.levelClearScreenLayout.visibility = View.GONE
    }

    private fun showGameplayUI() {
        binding.startScreenLayout.visibility = View.GONE
        binding.gameplayControlsLayout.visibility = View.VISIBLE
        binding.gameOverScreenLayout.visibility = View.GONE
        binding.levelClearScreenLayout.visibility = View.GONE
    }

    private fun showLevelClearScreen() {
        binding.startScreenLayout.visibility = View.GONE
        binding.gameplayControlsLayout.visibility = View.GONE
        binding.gameOverScreenLayout.visibility = View.GONE
        binding.levelClearScreenLayout.visibility = View.VISIBLE
    }

    private fun showGameOverScreen() {
        binding.startScreenLayout.visibility = View.GONE
        binding.gameplayControlsLayout.visibility = View.GONE
        binding.gameOverScreenLayout.visibility = View.VISIBLE
        binding.levelClearScreenLayout.visibility = View.GONE
    }
}
