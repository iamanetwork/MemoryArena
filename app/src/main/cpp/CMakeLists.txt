cmake_minimum_required(VERSION 3.22.1)
project("memoryarena")

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(
    memoryarena
    SHARED
    native-lib.cpp
    MemoryArenaEngine.cpp
    Engine.cpp
)

find_library(
    log-lib
    log
)

target_link_libraries(
    memoryarena
    ${log-lib}
)

target_link_options(memoryarena PRIVATE "-Wl,-z,max-page-size=16384")
