package com.example.memoryarena

object GameEngine {
    init {
        System.loadLibrary("memoryarena")
    }

    external fun init(width: Float, height: Float)
    external fun update(dt: Float, touchX: Float, touchY: Float, isMoving: Boolean)
    external fun fire(targetX: Float, targetY: Float)
    external fun fireSpreadLaser(targetX: Float, targetY: Float)
    external fun fireMultiLaser(targetX: Float, targetY: Float, numBeams: Int)
    external fun getHudStats(): IntArray
    external fun getPlayerPos(): FloatArray
    external fun getEnemiesData(): FloatArray
    external fun getKilledEnemiesData(): FloatArray
    external fun getBulletsData(): FloatArray
    external fun getEnemyBulletsData(): FloatArray
    external fun resetGame()
    external fun startSpecificLevel(level: Int)
    external fun revivePlayer()
    external fun isGameOver(): Boolean
    external fun isLevelCleared(): Boolean
    external fun addShield(amount: Int)
    external fun addScore(points: Int)
}
