cmake_minimum_required(VERSION 3.22)
project(autosubtitle LANGUAGES C CXX)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_EXPORT_COMPILE_COMMANDS ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(WHISPER_CURL OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_CPU_KLEIDIAI OFF CACHE BOOL "" FORCE)
set(GGML_CPU_ALL_VARIANTS OFF CACHE BOOL "" FORCE)
set(GGML_AVX OFF CACHE BOOL "" FORCE)
set(GGML_AVX2 OFF CACHE BOOL "" FORCE)
set(GGML_FMA OFF CACHE BOOL "" FORCE)
set(GGML_F16C OFF CACHE BOOL "" FORCE)
include(FetchContent)
# whisper.cpp v1.8.3, pinned source and archive digest. No floating main branch.
FetchContent_Declare(whisper
    URL https://codeload.github.com/ggml-org/whisper.cpp/tar.gz/2eeeba56e9edd762b4b38467bab96c2517163158
    URL_HASH SHA256=089b898aa83b24a8321e0fd554eeb0967fb03dd687e27f6374c72d3363b5b429)
FetchContent_MakeAvailable(whisper)
# Target options are appended AFTER toolchain/config flags for BOTH C and C++.
# Overriding only CMAKE_*_FLAGS_DEBUG cache entries is insufficient: the NDK's
# normal variables can shadow those cache values. Keep normal debug symbols/asserts.
foreach(inference_target ggml-base ggml ggml-cpu whisper)
    target_compile_options(${inference_target} PRIVATE -O3)
endforeach()
add_library(caption_whisper SHARED whisper_jni.cpp)
target_compile_options(caption_whisper PRIVATE -O3)
target_link_libraries(caption_whisper PRIVATE whisper android log)
target_link_options(caption_whisper PRIVATE "-Wl,-z,max-page-size=16384")
