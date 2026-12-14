#pragma once
#include <vector>
#include <cmath>
#include <cstdint>
#include <memory>
#include <cstdlib>

namespace MemoryArena {

enum class EnemyType : uint8_t {
    DANGLING_PTR,
    MEMORY_LEAK,
    BUFFER_OVERFLOW,
    OOM_KILLER
};

struct Bullet {
    float x, y;
    float vx, vy;
    float damage;
    int life;
};

struct EnemyBullet {
    float x, y;
    float vx, vy;
    int life;
};

struct Enemy {
    int id;
    float x, y;
    float vx, vy;
    float radius;
    int hp;
    int maxHp;
    EnemyType type;
    float dashTimer{0.0f};
    float attackTimer{0.0f};
    float contactCooldown{0.0f};
};

struct KillEvent {
    float x;
    float y;
    EnemyType type;
    int scoreReward;
    int rewardLevel;
};

struct Player {
    float x{400.0f}, y{300.0f};
    float speed{6.5f};
    int health{100};
    int maxHealth{100};
    int shield{2}; // RAII std::unique_ptr charges
    int score{0};
    uint64_t allocatedBytes{24 * 1024 * 1024};
};

class Engine {
public:
    Engine(float arenaWidth, float arenaHeight);
    ~Engine() = default;

    void update(float dt, float touchX, float touchY, bool isMoving);
    void fireLaser(float targetX, float targetY);
    void fireSpreadLaser(float targetX, float targetY);
    void fireMultiLaser(float targetX, float targetY, int numBeams);
    void reset();
    void startSpecificLevel(int level);
    void revivePlayer();

    void addShield(int amount) { player.shield = std::min(3, player.shield + amount); }
    void addScore(int points) { player.score += points; }

    // Getters for JNI rendering
    const Player& getPlayer() const { return player; }
    const std::vector<Bullet>& getBullets() const { return bullets; }
    const std::vector<EnemyBullet>& getEnemyBullets() const { return enemyBullets; }
    const std::vector<Enemy>& getEnemies() const { return enemies; }
    const std::vector<KillEvent>& getKillEvents() const { return killEvents; }
    int getWaveNumber() const { return waveNumber; }
    int getLevelNumber() const;
    int getRocketPowerLevel() const;
    int getWaveInLevel() const;
    int getWavesPerLevel() const;
    bool isBossActive() const;
    bool isLevelCleared() const { return levelCleared; }

private:
    float width, height;
    Player player;
    std::vector<Bullet> bullets;
    std::vector<EnemyBullet> enemyBullets;
    std::vector<Enemy> enemies;
    std::vector<Enemy> pendingEnemies;
    std::vector<KillEvent> killEvents;
    size_t nextPendingEnemy{0};
    float spawnTimer{0.0f};
    int waveNumber{1};
    int selectedLevel{1};
    bool levelCleared{false};

    void spawnWave();
    static int wavesPerLevel(int level);
};

} // namespace MemoryArena
