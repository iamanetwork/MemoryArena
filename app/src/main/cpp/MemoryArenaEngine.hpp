#ifndef MEMORY_ARENA_ENGINE_HPP
#define MEMORY_ARENA_ENGINE_HPP

#include <cstddef>
#include <cstdint>
#include <vector>
#include <string>
#include <new>
#include <utility>
#include <android/log.h>

#define LOG_TAG "MemoryArenaEngine"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace engine {

/**
 * High-performance Linear / Bump Memory Arena Allocator.
 * Pre-allocates a contiguous block of memory up front to eliminate system allocation overhead
 * and fragmentation during game loops.
 */
class MemoryArena {
public:
    MemoryArena() = default;
    ~MemoryArena();

    // Disable copy constructors to prevent double frees
    MemoryArena(const MemoryArena&) = delete;
    MemoryArena& operator=(const MemoryArena&) = delete;

    // Allocate pool memory
    bool init(size_t sizeInBytes);

    // Allocate memory with alignment support
    void* alloc(size_t size, size_t alignment = alignof(std::max_align_t));

    // Helper template for constructing objects directly in arena memory
    template<typename T, typename... Args>
    T* create(Args&&... args) {
        void* ptr = alloc(sizeof(T), alignof(T));
        if (!ptr) return nullptr;
        return new (ptr) T(std::forward<Args>(args)...);
    }

    // Reset allocation offset to zero (instant O(1) bulk deallocation)
    void reset();

    // Stats
    size_t getCapacity() const { return m_capacity; }
    size_t getUsedMemory() const { return m_offset; }
    size_t getAvailableMemory() const { return m_capacity - m_offset; }

private:
    uint8_t* m_buffer = nullptr;
    size_t m_capacity = 0;
    size_t m_offset = 0;
};

/**
 * Example Game Entity struct residing in Arena Memory.
 */
struct GameEntity {
    int id;
    float x, y;
    float vx, vy;

    void update(float dt) {
        x += vx * dt;
        y += vy * dt;
    }
};

/**
 * Memory Arena Game Engine class.
 * Manages dual memory arenas (Persistent Arena & Scratch/Frame Arena).
 */
class MemoryArenaEngine {
public:
    MemoryArenaEngine() = default;
    ~MemoryArenaEngine();

    bool init(size_t persistentPoolSize = 10 * 1024 * 1024,  // 10 MB default
              size_t framePoolSize = 2 * 1024 * 1024);         // 2 MB default

    void update(float deltaTime);
    void render();
    void shutdown();

    // Spawn entity inside Persistent Arena
    GameEntity* spawnEntity(float x, float y, float vx, float vy);

    // Get current engine & memory stats
    std::string getMemoryStats() const;

private:
    MemoryArena m_persistentArena; // Long-lived game state & entity pool
    MemoryArena m_frameArena;      // Frame-scoped scratchpad memory (reset every tick)

    std::vector<GameEntity*> m_entities;
    int m_nextEntityId = 1;
    uint32_t m_frameCount = 0;
};

} // namespace engine

#endif // MEMORY_ARENA_ENGINE_HPP
