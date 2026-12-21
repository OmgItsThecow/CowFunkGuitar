cmake_minimum_required(VERSION 3.22.1)
project(cowfunkguitar LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_package(oboe REQUIRED CONFIG)

add_library(cowfunk_audio SHARED
    jni_bridge.cpp
    AudioEngine.cpp
    WavLoader.cpp
)

target_include_directories(cowfunk_audio PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
)

target_compile_options(cowfunk_audio PRIVATE
    -O3
    -Wall
    -Wextra
    -Wno-unused-parameter
    -fno-exceptions
    -fno-rtti
)

target_link_libraries(cowfunk_audio
    oboe::oboe
    android
    log
)
