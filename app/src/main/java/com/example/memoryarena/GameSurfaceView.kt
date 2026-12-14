package com.example.memoryarena

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView

class GameSurfaceView(context: Context, attrs: AttributeSet? = null) :
    SurfaceView(context, attrs), SurfaceHolder.Callback, Runnable {

    companion object {
        private const val INVALID_POINTER_ID = -1
    }

    enum class GameState {
        START,
        PLAYING,
        GAME_OVER,
        LEVEL_CLEAR
    }

    enum class BackgroundTheme {
        STARFIELD,
        CYBER_GRID,
        NEBULA_VORTEX,
        MATRIX_RAIN
    }

    enum class ControlMode {
        TWIN_STICK_MANUAL,
        AUTO_LOCK_TARGET
    }

    var gameState = GameState.START
        private set

    var backgroundTheme = BackgroundTheme.STARFIELD
    var controlMode = ControlMode.TWIN_STICK_MANUAL
    var currentMusicTrack = 1 // 0 = OFF/STOP, 1 to 6 = Tracks
    var highScore = 0
    var currentLevel = 1

    var onGameOverListener: ((score: Int) -> Unit)? = null
    var onLevelClearedListener: ((clearedLevel: Int) -> Unit)? = null
    var onHudStatsUpdated: ((kills: Int, reqKills: Int) -> Unit)? = null

    private var thread: Thread? = null
    private var audioThread: Thread? = null
    private var isRunning = false
    private var isAudioRunning = false
    private var engineInitialized = false

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    // Rocket Drawing Paths & Shapes
    private val rocketBodyRect = RectF()
    private val finPath = Path()
    private val nosePath = Path()
    private val flamePath = Path()

    // Dual Joystick State (Twin-Stick) - BOTH ANCHORED AT BOTTOM
    // Left Joystick (Movement in Lower Half)
    private var leftJoyCenterX = 0f
    private var leftJoyCenterY = 0f
    private var leftKnobX = 0f
    private var leftKnobY = 0f
    private var isLeftJoyActive = false
    private var leftJoyPointerId = INVALID_POINTER_ID

    // Right Joystick (Aim & Fire in Lower Half)
    private var rightJoyCenterX = 0f
    private var rightJoyCenterY = 0f
    private var rightKnobX = 0f
    private var rightKnobY = 0f
    private var isRightJoyActive = false
    private var rightJoyPointerId = INVALID_POINTER_ID

    private var joystickRadius = 85f

    private var safeLeftInset = 0f
    private var safeRightInset = 0f
    private var safeTopInset = 0f
    private var safeBottomInset = 0f

    private var rocketAngle = 0f // Degrees
    private var lastAutoFireTime = 0L

    private var lastRocketPowerLevel = 0

    private var previousHealth = 100
    private var previousShield = 2

    // Power-Up & Overdrive Timers
    private var overdriveEndTime = 0L

    // Screen Shake
    private var shakeIntensity = 0f

    // Starfield Background
    private class Star(var x: Float, var y: Float, var speed: Float, var alpha: Int, var size: Float)
    private val stars = mutableListOf<Star>()

    // Matrix Rain Stream
    private class MatrixDrop(var x: Float, var y: Float, var speed: Float, var char: Char, var size: Float)
    private val matrixDrops = mutableListOf<MatrixDrop>()

    // Particle System
    private class Particle(
        var x: Float, var y: Float,
        var vx: Float, var vy: Float,
        var color: Int, var size: Float,
        var maxLife: Int, var life: Int = maxLife
    )
    private val particles = mutableListOf<Particle>()

    // Floating Arcade Text
    private class FloatingText(
        var text: String, var x: Float, var y: Float,
        var color: Int, var scale: Float = 1f, var duration: Int = 40
    )
    private val floatingTexts = mutableListOf<FloatingText>()

    // Collectible Power-Ups with 10s expiry
    enum class PowerUpType { SHIELD, TRIPLE_LASER }
    private class PowerUpDrop(
        var x: Float,
        var y: Float,
        val type: PowerUpType,
        val rewardLevel: Int,
        var radius: Float = 18f,
        val spawnTime: Long = System.currentTimeMillis()
    )
    private val powerUpDrops = mutableListOf<PowerUpDrop>()

    private val random = java.util.Random()
    private val hudLevelRect = RectF()
    @Volatile private var missionWave = 1
    @Volatile private var missionGoal = 4
    @Volatile private var missionProgress = 0
    @Volatile private var missionCompleted = false

    init {
        holder.addCallback(this)
    }

    fun startGame() {
        startLevel(currentLevel)
    }

    fun startLevel(level: Int) {
        currentLevel = level
        GameEngine.startSpecificLevel(level)
        val stats = GameEngine.getHudStats()
        resetWaveMission(stats.getOrElse(6) { 1 })
        gameState = GameState.PLAYING
        lastRocketPowerLevel = 0
        previousHealth = 100
        previousShield = 2
        rocketAngle = 0f
        overdriveEndTime = 0L
        shakeIntensity = 0f
        particles.clear()
        floatingTexts.clear()
        powerUpDrops.clear()
    }

    fun reviveGame() {
        GameEngine.revivePlayer()
        gameState = GameState.PLAYING
        previousHealth = 100
        previousShield = 2
        shakeIntensity = 14f
        spawnExplosionParticles(width / 2f, height / 2f, Color.GREEN, 35)
        addFloatingText("DIVINE ROCKET REVIVED! +100% HEALTH", width / 2f, height / 2f - 40f, Color.GREEN, 1.3f)
    }

    fun nextBackgroundTheme(): BackgroundTheme {
        val themes = BackgroundTheme.entries.toTypedArray()
        backgroundTheme = themes[(backgroundTheme.ordinal + 1) % themes.size]
        return backgroundTheme
    }

    fun nextMusicTrack(): Int {
        currentMusicTrack = (currentMusicTrack + 1) % 7
        return currentMusicTrack
    }

    fun toggleControlMode(): ControlMode {
        controlMode = if (controlMode == ControlMode.TWIN_STICK_MANUAL) {
            ControlMode.AUTO_LOCK_TARGET
        } else {
            ControlMode.TWIN_STICK_MANUAL
        }
        return controlMode
    }

    private fun resetWaveMission(wave: Int) {
        val level = (wave - 1) / 3 + 1
        missionWave = wave
        missionGoal = (3 + level).coerceAtMost(10)
        missionProgress = 0
        missionCompleted = false
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        if (!engineInitialized) {
            GameEngine.init(width.toFloat(), height.toFloat())
            engineInitialized = true
        }
        updateJoysticksCenters(width.toFloat(), height.toFloat())

        initStarfield()
        initMatrixDrops()

        isRunning = true
        thread = Thread(this).apply { start() }

        startBackgroundMusicAudioThread()
    }

    private fun startBackgroundMusicAudioThread() {
        isAudioRunning = true
        audioThread = Thread {
            val sampleRate = 22050
            val bufferSize = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val audioTrack = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bufferSize)
                .build()

            audioTrack.play()
            val samples = ShortArray(1024)
            var sampleIdx = 0L

            while (isAudioRunning) {
                val track = currentMusicTrack
                val isMuted = (track == 0)

                for (i in samples.indices) {
                    sampleIdx++
                    if (isMuted) {
                        samples[i] = 0 // Music Muted
                    } else {
                        val timeSec = sampleIdx.toDouble() / sampleRate
                        val scale = when (track) {
                            1 -> doubleArrayOf(261.63, 329.63, 392.00, 523.25)
                            2 -> doubleArrayOf(220.00, 261.63, 329.63, 440.00)
                            3 -> doubleArrayOf(293.66, 369.99, 440.00, 587.33)
                            4 -> doubleArrayOf(196.00, 246.94, 293.66, 392.00)
                            5 -> doubleArrayOf(174.61, 220.00, 261.63, 349.23)
                            else -> doubleArrayOf(164.81, 196.00, 246.94, 329.63)
                        }
                        val noteIdx = ((timeSec * 3.5).toInt()) % scale.size
                        val noteFreq = scale[noteIdx]
                        val wave = Math.sin(2.0 * Math.PI * noteFreq * timeSec) * 0.08
                        samples[i] = (wave * Short.MAX_VALUE).toInt().toShort()
                    }
                }
                audioTrack.write(samples, 0, samples.size)
            }
            audioTrack.stop()
            audioTrack.release()
        }.apply { start() }
    }

    private fun initStarfield() {
        stars.clear()
        for (i in 0..45) {
            val sx = random.nextFloat() * width
            val sy = random.nextFloat() * height
            val spd = 1.5f + random.nextFloat() * 4f
            val alpha = 100 + random.nextInt(155)
            val sz = 1.5f + random.nextFloat() * 2.5f
            stars.add(Star(sx, sy, spd, alpha, sz))
        }
    }

    private fun initMatrixDrops() {
        matrixDrops.clear()
        val chars = "0123456789ABCDEFRAMHEAP"
        for (i in 0..30) {
            val mx = random.nextFloat() * width
            val my = random.nextFloat() * height
            val spd = 3f + random.nextFloat() * 6f
            val sz = 16f + random.nextFloat() * 10f
            val ch = chars[random.nextInt(chars.length)]
            matrixDrops.add(MatrixDrop(mx, my, spd, ch, sz))
        }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) {
        updateJoysticksCenters(w.toFloat(), h.toFloat())
    }

    fun setSafeInsets(left: Int, top: Int, right: Int, bottom: Int) {
        safeLeftInset = left.toFloat()
        safeRightInset = right.toFloat()
        safeTopInset = top.toFloat()
        safeBottomInset = bottom.toFloat()
        updateJoysticksCenters()
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        isRunning = false
        isAudioRunning = false
        thread?.join()
        audioThread?.join()
    }

    private fun updateJoysticksCenters(
        viewWidth: Float = width.toFloat(),
        viewHeight: Float = height.toFloat()
    ) {
        // BOTH JOYSTICKS ANCHORED AT BOTTOM OF SCREEN
        leftJoyCenterX = safeLeftInset + joystickRadius + 50f
        leftJoyCenterY = viewHeight - safeBottomInset - joystickRadius - 60f
        if (!isLeftJoyActive) {
            leftKnobX = leftJoyCenterX
            leftKnobY = leftJoyCenterY
        }

        rightJoyCenterX = viewWidth - safeRightInset - joystickRadius - 50f
        rightJoyCenterY = viewHeight - safeBottomInset - joystickRadius - 60f
        if (!isRightJoyActive) {
            rightKnobX = rightJoyCenterX
            rightKnobY = rightJoyCenterY
        }
    }

    override fun run() {
        var lastTime = System.nanoTime()

        while (isRunning) {
            val now = System.nanoTime()
            val dt = ((now - lastTime) / 1_000_000_000f).coerceAtMost(0.05f)
            lastTime = now

            updateBackgrounds()
            updateParticles()
            updateFloatingTexts()

            if (gameState == GameState.PLAYING) {
                val playerPos = GameEngine.getPlayerPos()
                val px = if (playerPos.size >= 2) playerPos[0] else width / 2f
                val py = if (playerPos.size >= 2) playerPos[1] else height * 0.8f

                // 1. DIVINE ROCKET MOVES FREELY IN LOWER HALF OF SCREEN
                var targetMoveX = px
                var targetMoveY = py
                var isMoving = false

                if (isLeftJoyActive) {
                    val ldx = leftKnobX - leftJoyCenterX
                    val ldy = leftKnobY - leftJoyCenterY
                    val ldist = Math.hypot(ldx.toDouble(), ldy.toDouble()).toFloat()
                    if (ldist > 6f) {
                        isMoving = true
                        val moveSpeed = 16f
                        targetMoveX = px + (ldx / ldist) * moveSpeed
                        targetMoveY = py + (ldy / ldist) * moveSpeed
                    }
                }

                // Step Engine update
                GameEngine.update(dt, targetMoveX, targetMoveY, isMoving)

                // Track Health & Shield Changes
                val stats = GameEngine.getHudStats()
                val currentHealth = if (stats.isNotEmpty()) stats[0] else 100
                val currentShield = if (stats.size > 1) stats[1] else 0
                val kills = stats.getOrElse(3) { 0 }
                val reqKills = stats.getOrElse(4) { 10 }
                val rocketPowerLevel = stats.getOrElse(9) { 1 }

                if (currentHealth < previousHealth) {
                    val dmg = previousHealth - currentHealth
                    shakeIntensity = 12f
                    spawnExplosionParticles(px, py, Color.RED, 15)
                    addFloatingText("-$dmg% INTEGRITY!", px, py - 60f, Color.RED, 1.2f)
                }
                if (currentShield < previousShield) {
                    shakeIntensity = 8f
                    spawnExplosionParticles(px, py, Color.parseColor("#10B981"), 10)
                    addFloatingText("DIVINE SHIELD HIT!", px, py - 60f, Color.parseColor("#34D399"), 1.1f)
                }
                previousHealth = currentHealth
                previousShield = currentShield

                onHudStatsUpdated?.invoke(kills, reqKills)

                val killedEnemies = GameEngine.getKilledEnemiesData()
                var killIndex = 0
                while (killIndex < killedEnemies.size - 4) {
                    val killX = killedEnemies[killIndex]
                    val killY = killedEnemies[killIndex + 1]
                    val enemyType = killedEnemies[killIndex + 2].toInt()
                    val reward = killedEnemies[killIndex + 3].toInt()
                    val rewardLevel = killedEnemies[killIndex + 4].toInt()
                    shakeIntensity = 6f
                    spawnExplosionParticles(killX, killY, Color.YELLOW, 12)
                    addFloatingText("+$reward PTS", killX, killY - 40f, Color.YELLOW, 1.1f)

                    if (!missionCompleted && missionProgress < missionGoal) {
                        missionProgress++
                        if (missionProgress >= missionGoal) {
                            missionCompleted = true
                            val bonus = 250 * rewardLevel
                            GameEngine.addScore(bonus)
                            shakeIntensity = 12f
                            spawnExplosionParticles(width / 2f, safeTopInset + 190f, Color.CYAN, 32)
                            addFloatingText(
                                "ASURA WAVE DEFEATED! +$bonus",
                                width / 2f,
                                safeTopInset + 210f,
                                Color.CYAN,
                                1.2f
                            )
                        }
                    }

                    val dropChance = (0.25f + (rewardLevel - 1) * 0.035f).coerceAtMost(0.6f)
                    if (enemyType == 3 || random.nextFloat() < dropChance) {
                        val types = PowerUpType.entries.toTypedArray()
                        val droppedType = types[random.nextInt(types.size)]
                        powerUpDrops.add(PowerUpDrop(killX, killY, droppedType, rewardLevel))
                    }
                    killIndex += 5
                }

                val activeWave = stats.getOrElse(6) { missionWave }
                if (activeWave != missionWave) {
                    resetWaveMission(activeWave)
                }
                if (rocketPowerLevel > lastRocketPowerLevel) {
                    if (lastRocketPowerLevel > 0) {
                        addFloatingText(
                            "ASTRA POWER UP! LV $rocketPowerLevel",
                            px,
                            py - 85f,
                            Color.parseColor("#38BDF8"),
                            1.3f
                        )
                    }
                    lastRocketPowerLevel = rocketPowerLevel
                }

                // Update PowerUp Collisions, Magnetic Fly-Down & 10s Expiry
                updatePowerUpDrops(px, py)

                // 2. FIRING LOGIC - NO AIM/FIRE UNTIL RIGHT JOYSTICK ROTATED IN TWIN-STICK
                val currentTime = System.currentTimeMillis()
                val isOverdriveActive = currentTime < overdriveEndTime
                val numBeams = when {
                    isOverdriveActive -> (3 + rocketPowerLevel).coerceAtMost(7)
                    rocketPowerLevel >= 3 -> 5
                    rocketPowerLevel >= 2 -> 3
                    else -> 1
                }

                if (controlMode == ControlMode.TWIN_STICK_MANUAL) {
                    // NO AIM/FIRE UNTIL RIGHT JOYSTICK IS ROTATED BEYOND DEADZONE
                    if (isRightJoyActive) {
                        val rdx = rightKnobX - rightJoyCenterX
                        val rdy = rightKnobY - rightJoyCenterY
                        val rdist = Math.hypot(rdx.toDouble(), rdy.toDouble()).toFloat()
                        if (rdist > 14f) {
                            val aimTargetX = px + rdx * 12f
                            val aimTargetY = py + rdy * 12f
                            val aimAngle = Math.toDegrees(Math.atan2(rdy.toDouble(), rdx.toDouble())).toFloat() + 90f
                            rocketAngle = lerpAngle(rocketAngle, aimAngle, 0.35f)

                            if (currentTime - lastAutoFireTime > (if (isOverdriveActive) 100L else 130L)) {
                                if (numBeams > 1) {
                                    GameEngine.fireMultiLaser(aimTargetX, aimTargetY, numBeams)
                                } else {
                                    GameEngine.fire(aimTargetX, aimTargetY)
                                }
                                lastAutoFireTime = currentTime
                            }
                        }
                    } else {
                        // Right joystick stationary -> Rocket faces straight up (0 degrees) and DOES NOT FIRE
                        rocketAngle = lerpAngle(rocketAngle, 0f, 0.2f)
                    }
                } else {
                    // Auto-Lock Mode
                    val nearest = findNearestEnemy(px, py)
                    if (nearest != null) {
                        val (ex, ey) = nearest
                        val targetAngle = Math.toDegrees(Math.atan2((ey - py).toDouble(), (ex - px).toDouble())).toFloat() + 90f
                        rocketAngle = lerpAngle(rocketAngle, targetAngle, 0.3f)

                        if (currentTime - lastAutoFireTime > (if (isOverdriveActive) 110L else 140L)) {
                            if (numBeams > 1) {
                                GameEngine.fireMultiLaser(ex, ey, numBeams)
                            } else {
                                GameEngine.fire(ex, ey)
                            }
                            lastAutoFireTime = currentTime
                        }
                    } else if (currentTime - lastAutoFireTime > 220L) {
                        if (numBeams > 1) {
                            GameEngine.fireMultiLaser(px, py - 300f, numBeams)
                        } else {
                            GameEngine.fire(px, py - 300f)
                        }
                        lastAutoFireTime = currentTime
                    }
                }

                // LEVEL CLEAR OR GAME OVER CHECK
                if (GameEngine.isLevelCleared()) {
                    gameState = GameState.LEVEL_CLEAR
                    onLevelClearedListener?.invoke(currentLevel)
                } else if (GameEngine.isGameOver()) {
                    gameState = GameState.GAME_OVER
                    val finalScore = if (stats.size > 2) stats[2] else 0
                    onGameOverListener?.invoke(finalScore)
                }
            }

            // Decay Screen Shake
            if (shakeIntensity > 0f) {
                shakeIntensity *= 0.85f
                if (shakeIntensity < 0.5f) shakeIntensity = 0f
            }

            // Render Frame
            val canvas: Canvas? = holder.lockCanvas()
            if (canvas != null) {
                try {
                    drawFrame(canvas)
                } finally {
                    holder.unlockCanvasAndPost(canvas)
                }
            }
        }
    }

    private fun updateBackgrounds() {
        when (backgroundTheme) {
            BackgroundTheme.STARFIELD, BackgroundTheme.NEBULA_VORTEX -> {
                for (star in stars) {
                    star.y += star.speed
                    if (star.y > height) {
                        star.y = 0f
                        star.x = random.nextFloat() * width
                    }
                }
            }
            BackgroundTheme.MATRIX_RAIN -> {
                val chars = "0123456789ABCDEFRAMHEAP"
                for (drop in matrixDrops) {
                    drop.y += drop.speed
                    if (drop.y > height) {
                        drop.y = -20f
                        drop.x = random.nextFloat() * width
                        drop.char = chars[random.nextInt(chars.length)]
                    }
                }
            }
            else -> {}
        }
    }

    private fun updateParticles() {
        val it = particles.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.x += p.vx
            p.y += p.vy
            p.life--
            if (p.life <= 0) {
                it.remove()
            }
        }
    }

    private fun updateFloatingTexts() {
        val it = floatingTexts.iterator()
        while (it.hasNext()) {
            val ft = it.next()
            ft.y -= 1.8f
            ft.duration--
            if (ft.duration <= 0) {
                it.remove()
            }
        }
    }

    private fun updatePowerUpDrops(px: Float, py: Float) {
        val now = System.currentTimeMillis()
        val it = powerUpDrops.iterator()
        while (it.hasNext()) {
            val p = it.next()

            // 1. FAST DESCENT TOWARDS LOWER HALF (PLAYER ZONE)
            p.y += 6.5f

            // 2. MAGNETIC ATTRACTION TOWARDS PLAYER ROCKET WHEN IN LOWER HALF OR NEARBY
            val dx = px - p.x
            val dy = py - p.y
            val dist = Math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
            if (dist < 280f || p.y >= height * 0.45f) {
                if (dist > 1f) {
                    p.x += (dx / dist) * 8.5f
                    p.y += (dy / dist) * 8.5f
                }
            }

            // 10s EXPIRE RULE: Pop out reward if user has not taken after 10s
            if (now - p.spawnTime > 10000L) {
                spawnExplosionParticles(p.x, p.y, Color.parseColor("#F59E0B"), 10)
                addFloatingText("EXPIRED!", p.x, p.y - 20f, Color.parseColor("#94A3B8"), 0.9f)
                it.remove()
                continue
            }

            // Check collision with rocket
            if (dist < p.radius + 28f) {
                val astraName = when (p.type) {
                    PowerUpType.SHIELD -> "DIVINE SHIELD"
                    PowerUpType.TRIPLE_LASER -> when (currentLevel) {
                        1 -> "SUDARSHANA CHAKRA"
                        2 -> "AGNEYSTRA FLAME"
                        3 -> "VAYAVYA WINDSTORM"
                        4 -> "VARUNASTRA TORRENT"
                        else -> "BRAHMASTRA ULTIMATE"
                    }
                }

                when (p.type) {
                    PowerUpType.SHIELD -> {
                        GameEngine.addShield(1)
                        addFloatingText("+1 $astraName", px, py - 50f, Color.parseColor("#10B981"), 1.2f)
                    }

                    PowerUpType.TRIPLE_LASER -> {
                        val durationMs = (8000L + (p.rewardLevel - 1) * 1500L).coerceAtMost(20000L)
                        overdriveEndTime = maxOf(overdriveEndTime, System.currentTimeMillis()) + durationMs
                        addFloatingText("$astraName ACTIVATED!", px, py - 50f, Color.parseColor("#38BDF8"), 1.3f)
                    }
                }
                spawnExplosionParticles(p.x, p.y, Color.WHITE, 15)
                it.remove()
                continue
            }

            if (p.y > height + 40f) {
                it.remove()
            }
        }
    }

    private fun spawnExplosionParticles(x: Float, y: Float, color: Int, count: Int) {
        for (i in 0 until count) {
            val angle = random.nextFloat() * (2 * Math.PI).toFloat()
            val speed = 2f + random.nextFloat() * 8f
            val vx = Math.cos(angle.toDouble()).toFloat() * speed
            val vy = Math.sin(angle.toDouble()).toFloat() * speed
            val size = 3f + random.nextFloat() * 5f
            val life = 15 + random.nextInt(20)
            particles.add(Particle(x, y, vx, vy, color, size, life))
        }
    }

    private fun addFloatingText(text: String, x: Float, y: Float, color: Int, scale: Float = 1f) {
        floatingTexts.add(FloatingText(text, x, y, color, scale))
    }

    private fun findNearestEnemy(px: Float, py: Float): Pair<Float, Float>? {
        val enemies = GameEngine.getEnemiesData()
        if (enemies.isEmpty()) return null

        var minSquareDist = Float.MAX_VALUE
        var nearestX = 0f
        var nearestY = 0f
        var found = false

        var i = 0
        while (i < enemies.size - 5) {
            val ex = enemies[i]
            val ey = enemies[i + 1]
            val sqDist = (ex - px) * (ex - px) + (ey - py) * (ey - py)
            if (sqDist < minSquareDist) {
                minSquareDist = sqDist
                nearestX = ex
                nearestY = ey
                found = true
            }
            i += 6
        }
        return if (found) Pair(nearestX, nearestY) else null
    }

    private fun lerpAngle(from: Float, to: Float, step: Float): Float {
        var diff = (to - from) % 360f
        if (diff < -180f) diff += 360f
        if (diff > 180f) diff -= 360f
        return from + diff * step
    }

    private fun drawFrame(canvas: Canvas) {
        canvas.save()

        // Apply Screen Shake Offset
        if (shakeIntensity > 0f) {
            val shakeX = (random.nextFloat() * 2f - 1f) * shakeIntensity
            val shakeY = (random.nextFloat() * 2f - 1f) * shakeIntensity
            canvas.translate(shakeX, shakeY)
        }

        // Render Chosen Background Theme
        drawSelectedBackground(canvas)

        if (gameState == GameState.START) {
            drawStartCanvasGraphics(canvas)
            canvas.restore()
            return
        }

        val stats = GameEngine.getHudStats()
        val health = if (stats.isNotEmpty()) stats[0] else 0
        val shield = if (stats.size > 1) stats[1] else 0
        val score = if (stats.size > 2) stats[2] else 0
        val allocMb = if (stats.size > 4) stats[4] else 0
        val level = if (stats.size > 5) stats[5] else 1
        val waveInLevel = stats.getOrElse(7) { 1 }
        val wavesPerLevel = stats.getOrElse(8) { 7 }
        val rocketPowerLevel = stats.getOrElse(9) { 1 }

        val playerPos = GameEngine.getPlayerPos()
        val px = if (playerPos.size >= 2) playerPos[0] else width / 2f
        val py = if (playerPos.size >= 2) playerPos[1] else height * 0.8f

        // 1. Draw Player Lasers
        val bullets = GameEngine.getBulletsData()
        paint.style = Paint.Style.FILL
        val isOverdrive = System.currentTimeMillis() < overdriveEndTime
        paint.color = if (isOverdrive) Color.parseColor("#FACC15") else Color.parseColor("#38BDF8")
        var i = 0
        while (i < bullets.size - 1) {
            val bx = bullets[i]
            val by = bullets[i + 1]
            canvas.drawCircle(bx, by, if (isOverdrive) 8.5f else 7f, paint)
            paint.color = Color.WHITE
            canvas.drawCircle(bx, by, 3f, paint)
            paint.color = if (isOverdrive) Color.parseColor("#FACC15") else Color.parseColor("#38BDF8")
            i += 2
        }

        // 2. Draw Enemy Fireballs (Asura Attacks - Larger Fireballs with Glow Aura)
        val enemyBullets = GameEngine.getEnemyBulletsData()
        paint.style = Paint.Style.FILL
        i = 0
        while (i < enemyBullets.size - 1) {
            val ebx = enemyBullets[i]
            val eby = enemyBullets[i + 1]
            paint.color = Color.parseColor("#EF4444") // Fireball Red Glow
            canvas.drawCircle(ebx, eby, 13f, paint)
            paint.color = Color.parseColor("#F59E0B") // Inner Flame
            canvas.drawCircle(ebx, eby, 8f, paint)
            paint.color = Color.WHITE
            canvas.drawCircle(ebx, eby, 4f, paint)
            i += 2
        }

        // 3. Draw ASURA DEMONS (Hovering in top section <= height * 0.50f) & ASURA KING BOSS
        val enemies = GameEngine.getEnemiesData()
        i = 0
        val nearest = findNearestEnemy(px, py)
        var bossEnemy: Pair<Float, Float>? = null
        var bossHp = 0
        var bossMaxHp = 1

        while (i < enemies.size - 5) {
            val ex = enemies[i]
            val ey = enemies[i + 1]
            val radius = enemies[i + 2]
            val type = enemies[i + 3].toInt()
            val hp = enemies[i + 4].toInt()
            val maxHp = enemies[i + 5].toInt()

            if (type == 3) {
                // ASURA KING MAHISHASURA BOSS
                bossEnemy = Pair(ex, ey)
                bossHp = hp
                bossMaxHp = maxHp

                drawAsuraBoss(canvas, ex, ey, radius, level)
            } else {
                drawAsuraEnemy(canvas, ex, ey, radius, type, level)
            }

            // ENEMY HEALTH LINE
            if (maxHp > 0) {
                val barW = radius * 2.2f
                val barH = 5f
                val barL = ex - barW / 2f
                val barT = ey - radius - 14f
                paint.style = Paint.Style.FILL
                paint.color = Color.parseColor("#334155")
                canvas.drawRect(barL, barT, barL + barW, barT + barH, paint)

                val ratio = (hp.toFloat() / maxHp).coerceIn(0f, 1f)
                paint.color = if (ratio > 0.5f) Color.GREEN else if (ratio > 0.25f) Color.YELLOW else Color.RED
                canvas.drawRect(barL, barT, barL + (barW * ratio), barT + barH, paint)
            }

            // Auto-Target Lock Reticle
            if (nearest != null && Math.abs(ex - nearest.first) < 1f && Math.abs(ey - nearest.second) < 1f) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 3.5f
                paint.color = Color.parseColor("#38BDF8")
                canvas.drawCircle(ex, ey, radius + 12f, paint)
            }
            i += 6
        }

        // 4. Draw Collectible Power-Up Capsules
        drawPowerUps(canvas)

        // 5. Draw Particles
        drawParticles(canvas)

        // 6. Draw Divine Astra Rocket & Health Bar
        drawDivineRocket(canvas, px, py, rocketAngle, shield, health)

        // 7. Draw Floating Arcade Text
        drawFloatingTexts(canvas)

        // 8. Draw Dual Joysticks (Twin-Stick) & Upgrade Buttons
        drawDualJoysticks(canvas)

        // 9. HUD Stats Header & HIGH SCORE
        val hudTop = safeTopInset + 12f
        val hudCenterX = width / 2f
        hudLevelRect.set(hudCenterX - 170f, hudTop, hudCenterX + 170f, hudTop + 72f)
        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#CC0F172A")
        canvas.drawRoundRect(hudLevelRect, 18f, 18f, paint)
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 28f
        paint.typeface = android.graphics.Typeface.DEFAULT_BOLD
        paint.color = Color.CYAN
        canvas.drawText("LEVEL $level  |  WAVE $waveInLevel/$wavesPerLevel", hudCenterX, hudTop + 30f, paint)

        // SHOW USERS HIGH SCORE BELOW WAVE TITLE
        paint.textSize = 22f
        paint.color = Color.parseColor("#FACC15")
        canvas.drawText("HIGH SCORE: $highScore", hudCenterX, hudTop + 58f, paint)

        paint.textAlign = Paint.Align.LEFT
        paint.typeface = android.graphics.Typeface.DEFAULT
        val hudLeft = maxOf(36f, safeLeftInset + 24f)

        // ROCKET HEALTH & SHIELD STATUS ON HUD
        paint.textSize = 24f
        paint.color = Color.WHITE
        canvas.drawText("Integrity: $health%", hudLeft, hudTop + 104f, paint)
        val hpBarW = 140f
        val hpBarL = hudLeft + 160f
        val hpBarT = hudTop + 88f
        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#334155")
        canvas.drawRoundRect(hpBarL, hpBarT, hpBarL + hpBarW, hpBarT + 16f, 6f, 6f, paint)
        val hpRatio = (health / 100f).coerceIn(0f, 1f)
        paint.color = if (hpRatio > 0.5f) Color.parseColor("#10B981") else if (hpRatio > 0.25f) Color.YELLOW else Color.RED
        canvas.drawRoundRect(hpBarL, hpBarT, hpBarL + (hpBarW * hpRatio), hpBarT + 16f, 6f, 6f, paint)

        paint.textSize = 20f
        paint.color = Color.parseColor("#34D399")
        val shieldText = if (shield > 0) "SHIELD: [$shield/3 🛡️]" else "SHIELD: OFF ❌"
        canvas.drawText(shieldText, hudLeft, hudTop + 132f, paint)

        paint.textSize = 22f
        paint.color = Color.CYAN
        canvas.drawText(
            "Score: $score | Allocated: $allocMb MB | Astra Lv $rocketPowerLevel",
            hudLeft,
            hudTop + 160f,
            paint
        )

        // Draw Boss Health Bar if Boss exists
        if (bossEnemy != null) {
            val barWidth = width * 0.6f
            val barLeft = (width - barWidth) / 2f
            val barTop = hudTop + 204f
            paint.style = Paint.Style.FILL
            paint.color = Color.parseColor("#334155")
            canvas.drawRect(barLeft, barTop, barLeft + barWidth, barTop + 18f, paint)

            val healthRatio = (bossHp.toFloat() / bossMaxHp).coerceIn(0f, 1f)
            paint.color = Color.parseColor("#EF4444")
            canvas.drawRect(barLeft, barTop, barLeft + (barWidth * healthRatio), barTop + 18f, paint)

            paint.textSize = 24f
            paint.color = Color.YELLOW
            canvas.drawText("BOSS: MAHISHASURA ASURA KING", barLeft + 10f, barTop - 4f, paint)
        }

        canvas.restore()
    }

    private fun drawAsuraEnemy(canvas: Canvas, ex: Float, ey: Float, radius: Float, type: Int, level: Int) {
        // 1. Draw 8 Sharp Asura Demonic Thorns / Spikes protruding around enemy body
        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#7F1D1D") // Dark Crimson Spike
        val nowTime = System.currentTimeMillis() / 600.0
        for (sIdx in 0 until 8) {
            val spikeAngle = (sIdx * (2 * Math.PI / 8) + nowTime).toFloat()
            val tipX = ex + Math.cos(spikeAngle.toDouble()).toFloat() * (radius + 12f)
            val tipY = ey + Math.sin(spikeAngle.toDouble()).toFloat() * (radius + 12f)
            val b1x = ex + Math.cos((spikeAngle - 0.22f).toDouble()).toFloat() * (radius - 2f)
            val b1y = ey + Math.sin((spikeAngle - 0.22f).toDouble()).toFloat() * (radius - 2f)
            val b2x = ex + Math.cos((spikeAngle + 0.22f).toDouble()).toFloat() * (radius - 2f)
            val b2y = ey + Math.sin((spikeAngle + 0.22f).toDouble()).toFloat() * (radius - 2f)

            flamePath.reset()
            flamePath.moveTo(tipX, tipY)
            flamePath.lineTo(b1x, b1y)
            flamePath.lineTo(b2x, b2y)
            flamePath.close()
            canvas.drawPath(flamePath, paint)
        }

        // 2. Base Demonic Body
        paint.style = Paint.Style.FILL
        paint.color = when (type) {
            0 -> Color.parseColor("#DC2626")
            1 -> Color.parseColor("#9333EA")
            else -> Color.parseColor("#EA580C")
        }
        canvas.drawCircle(ex, ey, radius, paint)

        // 3. Glowing Demonic Eyes
        paint.color = Color.YELLOW
        canvas.drawCircle(ex - radius * 0.35f, ey - radius * 0.2f, radius * 0.2f, paint)
        canvas.drawCircle(ex + radius * 0.35f, ey - radius * 0.2f, radius * 0.2f, paint)

        paint.color = Color.RED
        canvas.drawCircle(ex - radius * 0.35f, ey - radius * 0.2f, radius * 0.08f, paint)
        canvas.drawCircle(ex + radius * 0.35f, ey - radius * 0.2f, radius * 0.08f, paint)

        // 4. Asura Horns
        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#1E1B4B")
        flamePath.reset()
        flamePath.moveTo(ex - radius * 0.6f, ey - radius * 0.4f)
        flamePath.lineTo(ex - radius * 0.9f, ey - radius * 1.1f)
        flamePath.lineTo(ex - radius * 0.2f, ey - radius * 0.6f)
        flamePath.close()
        canvas.drawPath(flamePath, paint)

        flamePath.reset()
        flamePath.moveTo(ex + radius * 0.6f, ey - radius * 0.4f)
        flamePath.lineTo(ex + radius * 0.9f, ey - radius * 1.1f)
        flamePath.lineTo(ex + radius * 0.2f, ey - radius * 0.6f)
        flamePath.close()
        canvas.drawPath(flamePath, paint)
    }

    private fun drawAsuraBoss(canvas: Canvas, ex: Float, ey: Float, radius: Float, level: Int) {
        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#991B1B")
        canvas.drawCircle(ex, ey, radius, paint)

        paint.color = Color.parseColor("#F59E0B")
        canvas.drawCircle(ex, ey, radius * 0.5f, paint)

        paint.color = Color.WHITE
        canvas.drawCircle(ex - radius * 0.35f, ey - radius * 0.2f, radius * 0.22f, paint)
        canvas.drawCircle(ex + radius * 0.35f, ey - radius * 0.2f, radius * 0.22f, paint)
        paint.color = Color.RED
        canvas.drawCircle(ex - radius * 0.35f, ey - radius * 0.2f, radius * 0.1f, paint)
        canvas.drawCircle(ex + radius * 0.35f, ey - radius * 0.2f, radius * 0.1f, paint)

        val numBulbs = (3 + level).coerceAtMost(10)
        val bulbTime = System.currentTimeMillis() / 350.0
        for (bIdx in 0 until numBulbs) {
            val bulbAngle = bulbTime + (bIdx * (2 * Math.PI / numBulbs))
            val bulbX = ex + Math.cos(bulbAngle).toFloat() * (radius + 16f)
            val bulbY = ey + Math.sin(bulbAngle).toFloat() * (radius + 16f)
            paint.color = Color.parseColor("#F59E0B")
            canvas.drawCircle(bulbX, bulbY, 8f, paint)
            paint.color = Color.WHITE
            canvas.drawCircle(bulbX, bulbY, 3.5f, paint)
        }
    }

    private fun drawSelectedBackground(canvas: Canvas) {
        when (backgroundTheme) {
            BackgroundTheme.STARFIELD -> {
                canvas.drawColor(Color.parseColor("#060A12"))
                drawStarfield(canvas)
            }
            BackgroundTheme.CYBER_GRID -> {
                canvas.drawColor(Color.parseColor("#090D16"))
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2f
                paint.color = Color.parseColor("#1E293B")
                val gridStep = 70f
                var x = 0f
                while (x < width) {
                    canvas.drawLine(x, 0f, x, height.toFloat(), paint)
                    x += gridStep
                }
                var y = 0f
                while (y < height) {
                    canvas.drawLine(0f, y, width.toFloat(), y, paint)
                    y += gridStep
                }
            }
            BackgroundTheme.NEBULA_VORTEX -> {
                canvas.drawColor(Color.parseColor("#11071F"))
                drawStarfield(canvas)
            }
            BackgroundTheme.MATRIX_RAIN -> {
                canvas.drawColor(Color.parseColor("#031409"))
                paint.style = Paint.Style.FILL
                paint.color = Color.parseColor("#22C55E")
                for (drop in matrixDrops) {
                    paint.textSize = drop.size
                    canvas.drawText(drop.char.toString(), drop.x, drop.y, paint)
                }
            }
        }
    }

    private fun drawStarfield(canvas: Canvas) {
        for (s in stars) {
            paint.style = Paint.Style.FILL
            paint.color = Color.WHITE
            paint.alpha = s.alpha
            canvas.drawCircle(s.x, s.y, s.size, paint)
        }
        paint.alpha = 255
    }

    private fun drawParticles(canvas: Canvas) {
        for (p in particles) {
            paint.style = Paint.Style.FILL
            paint.color = p.color
            paint.alpha = ((p.life.toFloat() / p.maxLife) * 255).toInt().coerceIn(0, 255)
            canvas.drawCircle(p.x, p.y, p.size, paint)
        }
        paint.alpha = 255
    }

    private fun drawFloatingTexts(canvas: Canvas) {
        for (ft in floatingTexts) {
            paint.style = Paint.Style.FILL
            paint.textSize = 32f * ft.scale
            paint.color = ft.color
            canvas.drawText(ft.text, ft.x, ft.y, paint)
        }
    }

    private fun drawPowerUps(canvas: Canvas) {
        val now = System.currentTimeMillis()
        for (p in powerUpDrops) {
            val ageMs = now - p.spawnTime
            if (ageMs > 7000L && (ageMs / 150) % 2 == 0L) {
                continue
            }

            paint.style = Paint.Style.FILL
            paint.color = when (p.type) {
                PowerUpType.SHIELD -> Color.parseColor("#10B981")
                PowerUpType.TRIPLE_LASER -> Color.parseColor("#38BDF8")
            }
            canvas.drawCircle(p.x, p.y, p.radius, paint)

            paint.color = Color.WHITE
            paint.textSize = 20f
            val label = when (p.type) {
                PowerUpType.SHIELD -> "S"
                PowerUpType.TRIPLE_LASER -> "3X"
            }
            canvas.drawText(label, p.x - 8f, p.y + 6f, paint)
        }
    }

    private fun drawDivineRocket(
        canvas: Canvas,
        px: Float,
        py: Float,
        angleDegrees: Float,
        shield: Int,
        health: Int
    ) {
        canvas.save()
        canvas.translate(px, py)

        // Mini Health Bar Above Rocket
        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#334155")
        canvas.drawRoundRect(-20f, -56f, 20f, -48f, 3f, 3f, paint)
        val hpRatio = (health / 100f).coerceIn(0f, 1f)
        paint.color = if (hpRatio > 0.5f) Color.parseColor("#10B981") else if (hpRatio > 0.25f) Color.YELLOW else Color.RED
        canvas.drawRoundRect(-20f, -56f, -20f + (40f * hpRatio), -48f, 3f, 3f, paint)

        canvas.rotate(angleDegrees)

        // Celestial Aura Glow
        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#38BDF8")
        paint.alpha = 80
        canvas.drawCircle(0f, 0f, 32f, paint)
        paint.alpha = 255

        // 1. Divine Thruster Plasma Flames
        val flameLength = 24f + (Math.sin(System.currentTimeMillis() / 60.0) * 10f).toFloat()
        paint.style = Paint.Style.FILL

        paint.color = Color.parseColor("#F59E0B")
        flamePath.reset()
        flamePath.moveTo(-10f, 20f)
        flamePath.lineTo(0f, 20f + flameLength)
        flamePath.lineTo(10f, 20f)
        flamePath.close()
        canvas.drawPath(flamePath, paint)

        paint.color = Color.WHITE
        flamePath.reset()
        flamePath.moveTo(-5f, 20f)
        flamePath.lineTo(0f, 20f + (flameLength * 0.65f))
        flamePath.lineTo(5f, 20f)
        flamePath.close()
        canvas.drawPath(flamePath, paint)

        // 2. Sacred Divine Wings
        paint.color = Color.parseColor("#FACC15")
        finPath.reset()
        finPath.moveTo(-12f, 2f)
        finPath.lineTo(-26f, 24f)
        finPath.lineTo(-12f, 16f)
        finPath.moveTo(12f, 2f)
        finPath.lineTo(26f, 24f)
        finPath.lineTo(12f, 16f)
        finPath.close()
        canvas.drawPath(flamePath, paint)

        // 3. Metallic Celestial Rocket Fuselage
        paint.color = Color.parseColor("#F8FAFC")
        rocketBodyRect.set(-12f, -16f, 12f, 20f)
        canvas.drawRoundRect(rocketBodyRect, 6f, 6f, paint)

        paint.color = Color.parseColor("#0EA5E9")
        canvas.drawCircle(0f, 2f, 6f, paint)

        // 4. Divine Tip Nose Cone
        paint.color = Color.parseColor("#0284C7")
        nosePath.reset()
        nosePath.moveTo(-12f, -16f)
        nosePath.cubicTo(-12f, -30f, 0f, -44f, 0f, -44f)
        nosePath.cubicTo(0f, -44f, 12f, -30f, 12f, -16f)
        nosePath.close()
        canvas.drawPath(nosePath, paint)

        // 5. Cockpit Window
        paint.color = Color.parseColor("#38BDF8")
        canvas.drawCircle(0f, -8f, 7f, paint)
        paint.color = Color.WHITE
        canvas.drawCircle(-2f, -10f, 2.5f, paint)

        // 6. Divine Shield Aura Ring
        if (shield > 0) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 6f
            paint.color = Color.parseColor("#10B981")
            canvas.drawCircle(0f, -4f, 44f, paint)
        }

        canvas.restore()
    }

    private fun drawDualJoysticks(canvas: Canvas) {
        // 1. Left Joystick (Movement in Lower Half)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4f
        paint.color = Color.parseColor("#475569")
        canvas.drawCircle(leftJoyCenterX, leftJoyCenterY, joystickRadius, paint)
        paint.strokeWidth = 2f
        paint.color = Color.parseColor("#0284C7")
        canvas.drawCircle(leftJoyCenterX, leftJoyCenterY, joystickRadius * 0.5f, paint)

        paint.style = Paint.Style.FILL
        paint.color = if (isLeftJoyActive) Color.parseColor("#06B6D4") else Color.parseColor("#334155")
        canvas.drawCircle(leftKnobX, leftKnobY, 32f, paint)
        paint.color = Color.WHITE
        canvas.drawCircle(leftKnobX, leftKnobY, 10f, paint)

        paint.textSize = 18f
        paint.textAlign = Paint.Align.CENTER
        paint.color = Color.CYAN
        canvas.drawText("MOVE ◄►▲▼", leftJoyCenterX, leftJoyCenterY + joystickRadius + 24f, paint)

        // 2. Right Joystick (Aim & Fire)
        if (controlMode == ControlMode.TWIN_STICK_MANUAL) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f
            paint.color = Color.parseColor("#F59E0B")
            canvas.drawCircle(rightJoyCenterX, rightJoyCenterY, joystickRadius, paint)
            paint.strokeWidth = 2f
            paint.color = Color.parseColor("#EF4444")
            canvas.drawCircle(rightJoyCenterX, rightJoyCenterY, joystickRadius * 0.5f, paint)

            paint.style = Paint.Style.FILL
            paint.color = if (isRightJoyActive) Color.parseColor("#F59E0B") else Color.parseColor("#334155")
            canvas.drawCircle(rightKnobX, rightKnobY, 32f, paint)
            paint.color = Color.WHITE
            canvas.drawCircle(rightKnobX, rightKnobY, 10f, paint)

            paint.textSize = 18f
            paint.color = Color.YELLOW
            canvas.drawText("AIM & FIRE 🎯", rightJoyCenterX, rightJoyCenterY + joystickRadius + 24f, paint)
        }
        paint.textAlign = Paint.Align.LEFT
    }

    private fun drawStartCanvasGraphics(canvas: Canvas) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = Color.parseColor("#1E293B")
        val gridStep = 80f
        var x = 0f
        while (x < width) {
            canvas.drawLine(x, 0f, x, height.toFloat(), paint)
            x += gridStep
        }
        var y = 0f
        while (y < height) {
            canvas.drawLine(0f, y, width.toFloat(), y, paint)
            y += gridStep
        }

        drawDivineRocket(canvas, width / 2f, height / 2f - 60f, 0f, 2, 100)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (gameState != GameState.PLAYING) return true

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val pointerIndex = event.actionIndex
                val x = event.getX(pointerIndex)
                val y = event.getY(pointerIndex)
                val pointerId = event.getPointerId(pointerIndex)

                // Check Left Joystick (Movement)
                val ldx = x - leftJoyCenterX
                val ldy = y - leftJoyCenterY
                if (Math.hypot(ldx.toDouble(), ldy.toDouble()).toFloat() <= joystickRadius * 1.6f || x < width / 2f) {
                    if (!isLeftJoyActive) {
                        isLeftJoyActive = true
                        leftJoyPointerId = pointerId
                        updateLeftKnobPos(x, y)
                    }
                }

                // Check Right Joystick (Aim & Fire)
                if (controlMode == ControlMode.TWIN_STICK_MANUAL) {
                    val rdx = x - rightJoyCenterX
                    val rdy = y - rightJoyCenterY
                    if (Math.hypot(rdx.toDouble(), rdy.toDouble()).toFloat() <= joystickRadius * 1.6f || x >= width / 2f) {
                        if (!isRightJoyActive && pointerId != leftJoyPointerId) {
                            isRightJoyActive = true
                            rightJoyPointerId = pointerId
                            updateRightKnobPos(x, y)
                        }
                    }
                }
            }
            MotionEvent.ACTION_MOVE -> {
                for (pIdx in 0 until event.pointerCount) {
                    val pId = event.getPointerId(pIdx)
                    val px = event.getX(pIdx)
                    val py = event.getY(pIdx)

                    if (pId == leftJoyPointerId) {
                        updateLeftKnobPos(px, py)
                    } else if (pId == rightJoyPointerId) {
                        updateRightKnobPos(px, py)
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val pointerIndex = event.actionIndex
                val pointerId = event.getPointerId(pointerIndex)

                if (pointerId == leftJoyPointerId) {
                    isLeftJoyActive = false
                    leftJoyPointerId = INVALID_POINTER_ID
                    leftKnobX = leftJoyCenterX
                    leftKnobY = leftJoyCenterY
                }
                if (pointerId == rightJoyPointerId) {
                    isRightJoyActive = false
                    rightJoyPointerId = INVALID_POINTER_ID
                    rightKnobX = rightJoyCenterX
                    rightKnobY = rightJoyCenterY
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                isLeftJoyActive = false
                isRightJoyActive = false
                leftJoyPointerId = INVALID_POINTER_ID
                rightJoyPointerId = INVALID_POINTER_ID
                leftKnobX = leftJoyCenterX
                leftKnobY = leftJoyCenterY
                rightKnobX = rightJoyCenterX
                rightKnobY = rightJoyCenterY
            }
        }
        return true
    }

    private fun updateLeftKnobPos(touchX: Float, touchY: Float) {
        val dx = touchX - leftJoyCenterX
        val dy = touchY - leftJoyCenterY
        val dist = Math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
        if (dist <= joystickRadius) {
            leftKnobX = touchX
            leftKnobY = touchY
        } else {
            leftKnobX = leftJoyCenterX + (dx / dist) * joystickRadius
            leftKnobY = leftJoyCenterY + (dy / dist) * joystickRadius
        }
    }

    private fun updateRightKnobPos(touchX: Float, touchY: Float) {
        val dx = touchX - rightJoyCenterX
        val dy = touchY - rightJoyCenterY
        val dist = Math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
        if (dist <= joystickRadius) {
            rightKnobX = touchX
            rightKnobY = touchY
        } else {
            rightKnobX = rightJoyCenterX + (dx / dist) * joystickRadius
            rightKnobY = rightJoyCenterY + (dy / dist) * joystickRadius
        }
    }
}
