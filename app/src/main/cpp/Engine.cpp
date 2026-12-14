#include "Engine.hpp"
#include <algorithm>
#include <cmath>

namespace MemoryArena {

Engine::Engine(float arenaWidth, float arenaHeight)
    : width(arenaWidth), height(arenaHeight) {
    reset();
}

void Engine::reset() {
    startSpecificLevel(1);
}

void Engine::startSpecificLevel(int level) {
    selectedLevel = std::max(1, level);
    player = Player{};
    player.x = width / 2.0f;
    player.y = height * 0.82f; // Positioned in lower half
    bullets.clear();
    enemyBullets.clear();
    enemies.clear();
    pendingEnemies.clear();
    killEvents.clear();
    nextPendingEnemy = 0;
    spawnTimer = 0.0f;
    waveNumber = (selectedLevel - 1) * 7 + 1; // Start wave for selected level
    levelCleared = false;
    spawnWave();
}

void Engine::revivePlayer() {
    player.health = 100;
    player.shield = std::max(1, player.shield);
}

bool Engine::isBossActive() const {
    for (const auto& e : enemies) {
        if (e.type == EnemyType::OOM_KILLER) return true;
    }
    return false;
}

int Engine::wavesPerLevel(int level) {
    return 7;
}

int Engine::getLevelNumber() const {
    return (waveNumber - 1) / 7 + 1;
}

int Engine::getRocketPowerLevel() const {
    return getLevelNumber();
}

int Engine::getWaveInLevel() const {
    return (waveNumber - 1) % 7 + 1;
}

int Engine::getWavesPerLevel() const {
    return wavesPerLevel(getLevelNumber());
}

void Engine::spawnWave() {
    enemies.clear();
    pendingEnemies.clear();
    nextPendingEnemy = 0;
    spawnTimer = 0.0f;
    int level = getLevelNumber();

    // Final wave of level is Boss wave (Asura King)
    if (getWaveInLevel() == getWavesPerLevel()) {
        Enemy boss{};
        boss.id = 999;
        boss.x = width / 2.0f;
        boss.y = 80.0f;
        boss.radius = 48.0f + (level * 2.5f);
        boss.hp = 80 + level * 50; // Powerful Asura King
        boss.maxHp = boss.hp;
        boss.type = EnemyType::OOM_KILLER;
        boss.dashTimer = 0.0f;
        boss.attackTimer = 0.0f;
        boss.contactCooldown = 0.0f;
        pendingEnemies.push_back(boss);
    }

    int enemyCount = std::min(5 + level * 2, 20);
    for (int i = 0; i < enemyCount; ++i) {
        Enemy e{};
        e.id = i;
        e.radius = 18.0f;
        e.dashTimer = 0.0f;
        e.attackTimer = static_cast<float>(rand() % 100) / 100.0f; // Staggered attack timers
        e.contactCooldown = 0.0f;

        // ALL ENEMIES SPAWN FROM TOP
        e.x = 40.0f + static_cast<float>(rand() % static_cast<int>(std::max(1.0f, width - 80.0f)));
        e.y = -30.0f - (i * 25.0f);

        if (i % 3 == 0) {
            e.type = EnemyType::MEMORY_LEAK;
            e.hp = 3 + level;
        } else if (i % 3 == 1) {
            e.type = EnemyType::DANGLING_PTR;
            e.hp = 2 + level;
        } else {
            e.type = EnemyType::BUFFER_OVERFLOW;
            e.hp = 4 + level;
            e.radius = 22.0f;
        }
        e.maxHp = e.hp;
        pendingEnemies.push_back(e);
    }
}

void Engine::update(float dt, float touchX, float touchY, bool isMoving) {
    killEvents.clear();
    int level = getLevelNumber();

    // PLAYER ROCKET MOVES FREELY IN LOWER HALF OF SCREEN (Y >= height * 0.50f)
    if (isMoving) {
        float dx = touchX - player.x;
        float dy = touchY - player.y;
        float dist = std::hypot(dx, dy);
        if (dist > 4.0f) {
            player.x += (dx / dist) * player.speed * 1.3f;
            player.y += (dy / dist) * player.speed * 1.3f;
        }
    }

    // Keep player strictly in lower half bounds
    player.x = std::clamp(player.x, 28.0f, width - 28.0f);
    player.y = std::clamp(player.y, height * 0.50f, height - 60.0f);

    if (nextPendingEnemy < pendingEnemies.size()) {
        spawnTimer -= dt;
        if (spawnTimer <= 0.0f) {
            enemies.push_back(pendingEnemies[nextPendingEnemy++]);
            spawnTimer = 0.45f;
        }
    }

    // Update Player Projectiles (INCREASED HIT LENGTH & BEAM COVERAGE)
    for (auto it = bullets.begin(); it != bullets.end();) {
        it->x += it->vx;
        it->y += it->vy;
        it->life++;

        bool hit = false;
        for (auto& enemy : enemies) {
            float dist = std::hypot(it->x - enemy.x, it->y - enemy.y);
            if (dist < enemy.radius + 18.0f) { // Increased hit length
                enemy.hp -= std::max(1, static_cast<int>(it->damage));
                hit = true;
                break;
            }
        }

        if (hit || it->x < -20.0f || it->x > width + 20.0f || it->y < -20.0f || it->y > height + 20.0f || it->life > 180) {
            it = bullets.erase(it);
        } else {
            ++it;
        }
    }

    // Update Enemy Attack Projectiles
    const int enemyBulletDamage = 15 + (level - 1) * 8;

    for (auto it = enemyBullets.begin(); it != enemyBullets.end();) {
        it->x += it->vx;
        it->y += it->vy;
        it->life++;

        float dist = std::hypot(it->x - player.x, it->y - player.y);
        if (dist < 28.0f) { // Hit player
            if (player.shield > 0) {
                player.shield--;
            } else {
                player.health = std::max(0, player.health - enemyBulletDamage);
            }
            it = enemyBullets.erase(it);
            continue;
        }

        if (it->x < -30.0f || it->x > width + 30.0f || it->y < -30.0f || it->y > height + 30.0f || it->life > 140) {
            it = enemyBullets.erase(it);
        } else {
            ++it;
        }
    }

    // ENEMIES MARCH ALL THE WAY DOWN TILL HALF OF SCREEN (height * 0.50f)
    const float halfScreenY = height * 0.50f;

    for (auto it = enemies.begin(); it != enemies.end();) {
        if (it->hp <= 0) {
            int baseReward = it->type == EnemyType::OOM_KILLER
                ? 3000
                : (it->type == EnemyType::MEMORY_LEAK ? 200 : 100);
            int scoreReward = baseReward * level;
            player.score += scoreReward;
            killEvents.push_back({it->x, it->y, it->type, scoreReward, level});
            it = enemies.erase(it);
            continue;
        }

        // Enemies march down from top to fill top half all the way to height * 0.50f
        float targetY = std::min(halfScreenY, 90.0f + ((it->id % 6) * 55.0f));
        if (it->type == EnemyType::OOM_KILLER) {
            targetY = 150.0f;
        }

        float dy = targetY - it->y;
        if (std::abs(dy) > 2.0f) {
            it->y += (dy > 0 ? 3.2f : -3.2f) * (1.0f + level * 0.12f);
        } else {
            // Oscillate side to side along half screen line
            it->x += std::sin((it->id + it->dashTimer) * 2.2f) * 2.8f;
            it->dashTimer += dt;
        }

        // ENEMIES ATTACK AREA: Multi-Spread Fireballs & Boss 5-Way Attack!
        it->attackTimer += dt;
        float attackInterval = (it->type == EnemyType::OOM_KILLER) ? 0.9f : (2.6f - std::min(1.6f, level * 0.2f));
        if (it->attackTimer >= attackInterval && it->y > 20.0f) {
            it->attackTimer = 0.0f;
            float bulletDx = player.x - it->x;
            float bulletDy = player.y - it->y;
            float bulletDist = std::hypot(bulletDx, bulletDy);
            if (bulletDist > 1.0f) {
                float bSpeed = 7.5f + level * 0.6f;
                float baseAngle = std::atan2(bulletDy, bulletDx);

                if (it->type == EnemyType::OOM_KILLER) {
                    // Boss fires 5-way spread dark energy blasts
                    float spreadAngles[5] = { baseAngle - 0.40f, baseAngle - 0.20f, baseAngle, baseAngle + 0.20f, baseAngle + 0.40f };
                    for (int sIdx = 0; sIdx < 5; ++sIdx) {
                        EnemyBullet eb{};
                        eb.x = it->x;
                        eb.y = it->y + it->radius;
                        eb.vx = std::cos(spreadAngles[sIdx]) * bSpeed;
                        eb.vy = std::sin(spreadAngles[sIdx]) * bSpeed;
                        eb.life = 0;
                        enemyBullets.push_back(eb);
                    }
                } else if (level >= 2) {
                    // Level 2+ enemies fire 3-way spread attack
                    float spreadAngles[3] = { baseAngle - 0.25f, baseAngle, baseAngle + 0.25f };
                    for (int sIdx = 0; sIdx < 3; ++sIdx) {
                        EnemyBullet eb{};
                        eb.x = it->x;
                        eb.y = it->y + it->radius;
                        eb.vx = std::cos(spreadAngles[sIdx]) * bSpeed;
                        eb.vy = std::sin(spreadAngles[sIdx]) * bSpeed;
                        eb.life = 0;
                        enemyBullets.push_back(eb);
                    }
                } else {
                    EnemyBullet eb{};
                    eb.x = it->x;
                    eb.y = it->y + it->radius;
                    eb.vx = (bulletDx / bulletDist) * bSpeed;
                    eb.vy = (bulletDy / bulletDist) * bSpeed;
                    eb.life = 0;
                    enemyBullets.push_back(eb);
                }
            }
        }

        ++it;
    }

    // Wave Progression
    if (enemies.empty() && nextPendingEnemy >= pendingEnemies.size()) {
        if (getWaveInLevel() == getWavesPerLevel()) {
            levelCleared = true; // LEVEL COMPLETED!
        } else {
            waveNumber++;
            spawnWave();
        }
    }
}

void Engine::fireLaser(float targetX, float targetY) {
    float dx = targetX - player.x;
    float dy = targetY - player.y;
    float dist = std::hypot(dx, dy);
    if (dist < 1.0f) return;

    float speed = 20.0f; // High speed full-screen range
    Bullet b{};
    b.x = player.x;
    b.y = player.y;
    b.vx = (dx / dist) * speed;
    b.vy = (dy / dist) * speed;
    b.damage = static_cast<float>(getRocketPowerLevel());
    b.life = 0;
    bullets.push_back(b);
}

void Engine::fireSpreadLaser(float targetX, float targetY) {
    fireMultiLaser(targetX, targetY, 3);
}

void Engine::fireMultiLaser(float targetX, float targetY, int numBeams) {
    float dx = targetX - player.x;
    float dy = targetY - player.y;
    float dist = std::hypot(dx, dy);
    if (dist < 1.0f) return;

    float baseAngle = std::atan2(dy, dx);
    float speed = 20.0f; // High speed full-screen range
    float spreadArc = 0.48f;
    float startAngle = baseAngle - (spreadArc / 2.0f);
    float angleStep = (numBeams > 1) ? (spreadArc / (numBeams - 1)) : 0.0f;

    for (int i = 0; i < numBeams; ++i) {
        float angle = (numBeams > 1) ? (startAngle + i * angleStep) : baseAngle;
        Bullet b{};
        b.x = player.x;
        b.y = player.y;
        b.vx = std::cos(angle) * speed;
        b.vy = std::sin(angle) * speed;
        b.damage = static_cast<float>(getRocketPowerLevel());
        b.life = 0;
        bullets.push_back(b);
    }
}

} // namespace MemoryArena
