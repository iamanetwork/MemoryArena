#include <jni.h>
#include <string>
#include <memory>
#include <vector>
#include "Engine.hpp"
#include "MemoryArenaEngine.hpp"

static std::unique_ptr<MemoryArena::Engine> g_engine = nullptr;

extern "C" JNIEXPORT void JNICALL
Java_com_example_memoryarena_GameEngine_init(
        JNIEnv* env,
        jobject /* this */,
        jfloat width,
        jfloat height) {
    g_engine = std::make_unique<MemoryArena::Engine>(width, height);
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_memoryarena_GameEngine_update(
        JNIEnv* env,
        jobject /* this */,
        jfloat dt,
        jfloat touchX,
        jfloat touchY,
        jboolean isMoving) {
    if (g_engine) {
        g_engine->update(dt, touchX, touchY, isMoving);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_memoryarena_GameEngine_fire(
        JNIEnv* env,
        jobject /* this */,
        jfloat targetX,
        jfloat targetY) {
    if (g_engine) {
        g_engine->fireLaser(targetX, targetY);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_memoryarena_GameEngine_fireSpreadLaser(
        JNIEnv* env,
        jobject /* this */,
        jfloat targetX,
        jfloat targetY) {
    if (g_engine) {
        g_engine->fireSpreadLaser(targetX, targetY);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_memoryarena_GameEngine_fireMultiLaser(
        JNIEnv* env,
        jobject /* this */,
        jfloat targetX,
        jfloat targetY,
        jint numBeams) {
    if (g_engine) {
        g_engine->fireMultiLaser(targetX, targetY, numBeams);
    }
}

extern "C" JNIEXPORT jintArray JNICALL
Java_com_example_memoryarena_GameEngine_getHudStats(
        JNIEnv* env,
        jobject /* this */) {
    jintArray result = env->NewIntArray(10);
    if (!g_engine) return result;

    const auto& p = g_engine->getPlayer();
    jint stats[10] = {
        p.health,
        p.shield,
        p.score,
        0,
        0,
        static_cast<jint>(g_engine->getLevelNumber()),
        static_cast<jint>(g_engine->getWaveNumber()),
        static_cast<jint>(g_engine->getWaveInLevel()),
        static_cast<jint>(g_engine->getWavesPerLevel()),
        static_cast<jint>(g_engine->getRocketPowerLevel())
    };
    env->SetIntArrayRegion(result, 0, 10, stats);
    return result;
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_example_memoryarena_GameEngine_getPlayerPos(
        JNIEnv* env,
        jobject /* this */) {
    jfloatArray result = env->NewFloatArray(2);
    if (!g_engine) return result;

    const auto& p = g_engine->getPlayer();
    jfloat pos[2] = { p.x, p.y };
    env->SetFloatArrayRegion(result, 0, 2, pos);
    return result;
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_example_memoryarena_GameEngine_getEnemiesData(
        JNIEnv* env,
        jobject /* this */) {
    if (!g_engine) return env->NewFloatArray(0);

    const auto& enemies = g_engine->getEnemies();
    jsize count = static_cast<jsize>(enemies.size());
    jfloatArray result = env->NewFloatArray(count * 6);
    if (count == 0) return result;

    std::vector<jfloat> data;
    data.reserve(count * 6);
    for (const auto& e : enemies) {
        data.push_back(e.x);
        data.push_back(e.y);
        data.push_back(e.radius);
        data.push_back(static_cast<jfloat>(e.type));
        data.push_back(static_cast<jfloat>(e.hp));
        data.push_back(static_cast<jfloat>(e.maxHp));
    }
    env->SetFloatArrayRegion(result, 0, count * 6, data.data());
    return result;
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_example_memoryarena_GameEngine_getKilledEnemiesData(
        JNIEnv* env,
        jobject /* this */) {
    if (!g_engine) return env->NewFloatArray(0);

    const auto& events = g_engine->getKillEvents();
    jsize count = static_cast<jsize>(events.size());
    jfloatArray result = env->NewFloatArray(count * 5);
    if (count == 0) return result;

    std::vector<jfloat> data;
    data.reserve(count * 5);
    for (const auto& ke : events) {
        data.push_back(ke.x);
        data.push_back(ke.y);
        data.push_back(static_cast<jfloat>(ke.type));
        data.push_back(static_cast<jfloat>(ke.scoreReward));
        data.push_back(static_cast<jfloat>(ke.rewardLevel));
    }
    env->SetFloatArrayRegion(result, 0, count * 5, data.data());
    return result;
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_example_memoryarena_GameEngine_getBulletsData(
        JNIEnv* env,
        jobject /* this */) {
    if (!g_engine) return env->NewFloatArray(0);

    const auto& bullets = g_engine->getBullets();
    jsize count = static_cast<jsize>(bullets.size());
    jfloatArray result = env->NewFloatArray(count * 2);
    if (count == 0) return result;

    std::vector<jfloat> data;
    data.reserve(count * 2);
    for (const auto& b : bullets) {
        data.push_back(b.x);
        data.push_back(b.y);
    }
    env->SetFloatArrayRegion(result, 0, count * 2, data.data());
    return result;
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_example_memoryarena_GameEngine_getEnemyBulletsData(
        JNIEnv* env,
        jobject /* this */) {
    if (!g_engine) return env->NewFloatArray(0);

    const auto& eBullets = g_engine->getEnemyBullets();
    jsize count = static_cast<jsize>(eBullets.size());
    jfloatArray result = env->NewFloatArray(count * 2);
    if (count == 0) return result;

    std::vector<jfloat> data;
    data.reserve(count * 2);
    for (const auto& eb : eBullets) {
        data.push_back(eb.x);
        data.push_back(eb.y);
    }
    env->SetFloatArrayRegion(result, 0, count * 2, data.data());
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_memoryarena_GameEngine_resetGame(
        JNIEnv* env,
        jobject /* this */) {
    if (g_engine) {
        g_engine->reset();
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_memoryarena_GameEngine_startSpecificLevel(
        JNIEnv* env,
        jobject /* this */,
        jint level) {
    if (g_engine) {
        g_engine->startSpecificLevel(level);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_memoryarena_GameEngine_revivePlayer(
        JNIEnv* env,
        jobject /* this */) {
    if (g_engine) {
        g_engine->revivePlayer();
    }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_example_memoryarena_GameEngine_isGameOver(
        JNIEnv* env,
        jobject /* this */) {
    if (!g_engine) return JNI_FALSE;
    return g_engine->getPlayer().health <= 0 ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_example_memoryarena_GameEngine_isLevelCleared(
        JNIEnv* env,
        jobject /* this */) {
    if (!g_engine) return JNI_FALSE;
    return g_engine->isLevelCleared() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_memoryarena_GameEngine_addShield(
        JNIEnv* env,
        jobject /* this */,
        jint amount) {
    if (g_engine) {
        g_engine->addShield(amount);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_memoryarena_GameEngine_addScore(
        JNIEnv* env,
        jobject /* this */,
        jint points) {
    if (g_engine) {
        g_engine->addScore(points);
    }
}
