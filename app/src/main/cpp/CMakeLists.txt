cmake_minimum_required(VERSION 3.22.1)
project(genesis_native LANGUAGES C CXX)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
set(GGML_RPC OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_APP OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_UI OFF CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL OFF CACHE BOOL "" FORCE)
set(LLAMA_SUBPROCESS OFF CACHE BOOL "" FORCE)
if(ANDROID_ABI STREQUAL "arm64-v8a")
    # ARMv8.2 dot-product and fp16 instructions (Cortex-A55/A75 and newer; nearly all phones since 2018).
    # Without them ggml falls back to baseline ARMv8.0 kernels, which are much slower for
    # quantized models. native_chat.cpp checks the CPU at runtime before using the engine.
    set(GGML_CPU_ARM_ARCH "armv8.2-a+dotprod+fp16" CACHE STRING "" FORCE)
endif()
# Keep the Android debug APK debuggable, but do not run inference kernels at -O0.
# Directory options also apply to the pinned llama/ggml subdirectories.
add_compile_options("$<$<AND:$<CONFIG:Debug>,$<COMPILE_LANGUAGE:C,CXX>>:-O3>")
include(FetchContent)
# llama.cpp release b13719 (2026-12-25): current model architectures, memory API, Qwen3 support. Newer than b13000 because of
# the fix for a memory overflow with manipulated model files (upstream #33802) and the later checks of the loader.
# A pinned upstream release, not an independent security audit.
# The commit is also built into the engine: a file that another version has written is never read (native_chat.cpp, StartFile).
set(LLAMA_COMMIT 525dba5653262812d0a607e9ef1d81a9c74a2fee)
FetchContent_Declare(llama_cpp GIT_REPOSITORY https://github.com/ggml-org/llama.cpp.git GIT_TAG ${LLAMA_COMMIT})
FetchContent_MakeAvailable(llama_cpp)
# Update 35: llama.cpp's multimodal library (picture understanding). It lives under tools/, which is
# not built here, so only that one directory is added. Video input needs an ffmpeg program and stays off.
set(MTMD_VIDEO OFF CACHE BOOL "" FORCE)
if(NOT LLAMA_VERSION_BASE)
    set(LLAMA_VERSION_BASE 0.0.0)
    set(LLAMA_VERSION_MAJOR 0)
endif()
add_subdirectory(${llama_cpp_SOURCE_DIR}/tools/mtmd ${CMAKE_CURRENT_BINARY_DIR}/genesis-mtmd EXCLUDE_FROM_ALL)
add_library(genesis_native SHARED native_chat.cpp native_vision.cpp)
target_link_libraries(genesis_native PRIVATE llama mtmd)
target_compile_definitions(genesis_native PRIVATE GENESIS_ENGINE="${LLAMA_COMMIT}")
if(ANDROID_ABI STREQUAL "arm64-v8a")
    target_compile_definitions(genesis_native PRIVATE GENESIS_REQUIRE_DOTPROD=1)
endif()
# Update 78: her ears. Speech is understood with the same engine, so there is no second ggml for it; only the writing half of the
# hearing model is our own code on ggml. That model needs llama.cpp b13719 or newer.
target_sources(genesis_native PRIVATE native_ears.cpp)
# Update 78: her eyes for paper: pages that are only pictures become text (mtmd, like native_vision.cpp).
target_sources(genesis_native PRIVATE native_reader.cpp)

# ---------------------------------------------------------------------------------------------
# Update 31: on-device picture engine (stable-diffusion.cpp). It brings its own ggml revision, so it
# is built as a separate project and linked into its own library. Its ggml symbols stay private
# (--exclude-libs, -Bsymbolic) and never mix with the chat engine's ggml in libgenesis_native.
# Pinned upstream commit, not an independent security audit.
include(ExternalProject)
set(SD_COMMIT 25168e5e7ed004ebe3de90a877b0b1bd98217a91)
set(SD_PREFIX ${CMAKE_CURRENT_BINARY_DIR}/sdcpp)
set(SD_BUILD ${SD_PREFIX}/src/sdcpp-build)
set(SD_SOURCE ${SD_PREFIX}/src/sdcpp)
set(SD_LIBS
    ${SD_BUILD}/libstable-diffusion.a
    ${SD_BUILD}/ggml/src/libggml.a
    ${SD_BUILD}/ggml/src/libggml-cpu.a
    ${SD_BUILD}/ggml/src/libggml-base.a)
set(SD_ARGS
    -DCMAKE_BUILD_TYPE=Release
    -DCMAKE_TOOLCHAIN_FILE=${CMAKE_TOOLCHAIN_FILE}
    -DANDROID_ABI=${ANDROID_ABI}
    -DANDROID_PLATFORM=${ANDROID_PLATFORM}
    -DANDROID_STL=${ANDROID_STL}
    -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON
    -DCMAKE_POSITION_INDEPENDENT_CODE=ON
    -DBUILD_SHARED_LIBS=OFF
    -DSD_BUILD_EXAMPLES=OFF
    -DSD_BUILD_SHARED_LIBS=OFF
    -DSD_OPENSSL=OFF
    -DSD_WEBP=OFF
    -DSD_WEBM=OFF
    -DSD_BUILD_PCH=OFF
    # No debug symbols: the shipped library is stripped anyway, and symbol-laden objects of three
    # builds (test arm64 + x86_64, release arm64) filled the cloud build disk.
    "-DCMAKE_C_FLAGS=-g0"
    "-DCMAKE_CXX_FLAGS=-g0 -include ${CMAKE_CURRENT_SOURCE_DIR}/sd_android_compat.h"
    -DGGML_NATIVE=OFF
    -DGGML_OPENMP=OFF
    -DGGML_LLAMAFILE=OFF)
if(ANDROID_ABI STREQUAL "arm64-v8a")
    list(APPEND SD_ARGS -DGGML_CPU_ARM_ARCH=armv8.2-a+dotprod+fp16)
endif()
# A compiler cache given to this build (cloud builds do that) is passed on to the picture engine's own build.
if(CMAKE_CXX_COMPILER_LAUNCHER)
    list(APPEND SD_ARGS -DCMAKE_C_COMPILER_LAUNCHER=${CMAKE_C_COMPILER_LAUNCHER} -DCMAKE_CXX_COMPILER_LAUNCHER=${CMAKE_CXX_COMPILER_LAUNCHER})
endif()
ExternalProject_Add(sdcpp
    PREFIX ${SD_PREFIX}
    GIT_REPOSITORY https://github.com/leejet/stable-diffusion.cpp.git
    GIT_TAG ${SD_COMMIT}
    GIT_SUBMODULES ggml
    GIT_PROGRESS OFF
    UPDATE_DISCONNECTED ON
    CMAKE_ARGS ${SD_ARGS}
    BUILD_COMMAND ${CMAKE_COMMAND} --build <BINARY_DIR> --config Release --target stable-diffusion
    INSTALL_COMMAND ""
    BUILD_BYPRODUCTS ${SD_LIBS})
add_library(genesis_image SHARED image_engine.cpp)
add_dependencies(genesis_image sdcpp)
target_include_directories(genesis_image PRIVATE ${SD_SOURCE}/include)
find_package(Threads REQUIRED)
target_link_libraries(genesis_image PRIVATE ${SD_LIBS} Threads::Threads log m)
target_link_options(genesis_image PRIVATE "-Wl,--exclude-libs,ALL" "-Wl,-Bsymbolic")
