#include "MemoryArenaEngine.hpp"
#include <cstdlib>
#include <sstream>
#include <iomanip>

namespace engine {

// --- MemoryArena Implementation ---

MemoryArena::~MemoryArena() {
    if (m_buffer) {
        std::free(m_buffer);
        m_buffer = nullptr;
    }
    m_capacity = 0;
    m_offset = 0;
}

bool MemoryArena::init(size_t sizeInBytes) {
    if (m_buffer) {
        std::free(m_buffer);
    }
    m_buffer = static_cast<uint8_t*>(std::malloc(sizeInBytes));
    if (!m_buffer) {
        LOGE("Failed to allocate MemoryArena pool of %zu bytes", sizeInBytes);
        m_capacity = 0;
        m_offset = 0;
        return false;
    }
    m_capacity = sizeInBytes;
    m_offset = 0;
    LOGI("MemoryArena initialized with %zu bytes pool", sizeInBytes);
    return true;
}

void* MemoryArena::alloc(size_t size, size_t alignment) {
    if (!m_buffer || size == 0) {
        return nullptr;
    }

    uintptr_t currentAddr = reinterpret_cast<uintptr_t>(m_buffer + m_offset);
    uintptr_t alignedAddr = (currentAddr + (alignment - 1)) & ~(alignment - 1);
    size_t padding = alignedAddr - currentAddr;

    if (m_offset + padding + size > m_capacity) {
        LOGE("MemoryArena out of memory! Requested: %zu bytes (alignment: %zu), Available: %zu bytes",
             size, alignment, getAvailableMemory());
        return nullptr;
    }

    m_offset += padding + size;
    return reinterpret_cast<void*>(alignedAddr);
}

void MemoryArena::reset() {
    m_offset = 0;
}

// --- MemoryArenaEngine Implementation ---

MemoryArenaEngine::~MemoryArenaEngine() {
    shutdown();
}

bool MemoryArenaEngine::init(size_t persistentPoolSize, size_t framePoolSize) {
    LOGI("Initializing MemoryArenaEngine...");

    if (!m_persistentArena.init(persistentPoolSize)) {
        LOGE("Failed to initialize persistent arena");
        return false;
    }

    if (!m_frameArena.init(framePoolSize)) {
        LOGE("Failed to initialize frame arena");
        return false;
    }

    m_entities.clear();
    m_nextEntityId = 1;
    m_frameCount = 0;

    LOGI("MemoryArenaEngine successfully initialized.");
    return true;
}

void MemoryArenaEngine::update(float deltaTime) {
    m_frameCount++;

    // 1. Reset frame scratch arena at the start of every tick
    m_frameArena.reset();

    // 2. Example frame scratch memory allocation (e.g., temporary collision math buffer)
    size_t tempBufferSize = m_entities.size() * sizeof(float) * 2;
    if (tempBufferSize > 0) {
        void* tempScratchBuffer = m_frameArena.alloc(tempBufferSize, alignof(float));
        (void)tempScratchBuffer; // Use scratchpad buffer for frame-temporary computations
    }

    // 3. Update all game entities stored in persistent arena
    for (auto* entity : m_entities) {
        if (entity) {
            entity->update(deltaTime);
        }
    }
}

void MemoryArenaEngine::render() {
    // Engine rendering calls (OpenGL ES / Vulkan / Canvas draw data pass)
}

void MemoryArenaEngine::shutdown() {
    m_entities.clear();
    m_persistentArena.reset();
    m_frameArena.reset();
    LOGI("MemoryArenaEngine shut down.");
}

GameEntity* MemoryArenaEngine::spawnEntity(float x, float y, float vx, float vy) {
    GameEntity* entity = m_persistentArena.create<GameEntity>();
    if (entity) {
        entity->id = m_nextEntityId++;
        entity->x = x;
        entity->y = y;
        entity->vx = vx;
        entity->vy = vy;
        m_entities.push_back(entity);
        LOGI("Spawned entity #%d at (%f, %f) with velocity (%f, %f)", entity->id, x, y, vx, vy);
    } else {
        LOGE("Failed to spawn entity: Persistent arena out of memory!");
    }
    return entity;
}

std::string MemoryArenaEngine::getMemoryStats() const {
    std::ostringstream ss;
    ss << "=== Memory Arena Engine Stats ===\n"
       << "Frame: " << m_frameCount << "\n"
       << "Entities: " << m_entities.size() << "\n"
       << "Persistent Arena: " << (m_persistentArena.getUsedMemory() / 1024) << " KB / "
       << (m_persistentArena.getCapacity() / 1024) << " KB used\n"
       << "Frame Arena: " << (m_frameArena.getUsedMemory() / 1024) << " KB / "
       << (m_frameArena.getCapacity() / 1024) << " KB used\n";
    return ss.str();
}

} // namespace engine
