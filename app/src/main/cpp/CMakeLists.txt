cmake_minimum_required(VERSION 3.22.1)
project(phantom_native LANGUAGES C CXX)
include(FetchContent)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

option(PHANTOM_WITH_LLAMA "Fetch and build llama.cpp" ON)
option(PHANTOM_WITH_WHISPER "Fetch and build whisper.cpp" ON)
set(FETCHCONTENT_BASE_DIR "${CMAKE_CURRENT_LIST_DIR}/../../../../external/_deps" CACHE PATH "" FORCE)
set(BUILD_SHARED_LIBS ON CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
# The llamafile SGEMM backend is not supported by Android NDK targets.
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
set(GGML_VULKAN OFF CACHE BOOL "" FORCE)
set(GGML_CUDA OFF CACHE BOOL "" FORCE)
set(GGML_METAL OFF CACHE BOOL "" FORCE)
set(GGML_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(GGML_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(WHISPER_NO_COREML ON CACHE BOOL "" FORCE)
set(WHISPER_NO_METAL ON CACHE BOOL "" FORCE)

if(ANDROID_ABI STREQUAL "armeabi-v7a")
    add_compile_options(-mfpu=neon)
endif()

if(PHANTOM_WITH_LLAMA)
    FetchContent_Declare(llama_cpp
        GIT_REPOSITORY https://github.com/ggml-org/llama.cpp.git
        GIT_TAG 9c003a97ab34a69cc49243f9b02014038205ffae
        GIT_SHALLOW FALSE)
    FetchContent_MakeAvailable(llama_cpp)
endif()
# Keep the Whisper source pinned to a known JNI-compatible revision. A floating master fallback
# is deliberately avoided: upstream API drift can break native builds without warning.
if(PHANTOM_WITH_WHISPER)
    FetchContent_Declare(whisper_cpp
        GIT_REPOSITORY https://github.com/ggml-org/whisper.cpp.git
        GIT_TAG 868e55578ea5f69550c046da22aefe11dc6e04c0
        GIT_SHALLOW FALSE)
    FetchContent_MakeAvailable(whisper_cpp)
endif()

add_library(phantom_native SHARED phantom_native.cpp)
find_library(log-lib log)
target_link_libraries(phantom_native PRIVATE ${log-lib})
if(TARGET llama)
    target_link_libraries(phantom_native PRIVATE llama)
    target_compile_definitions(phantom_native PRIVATE PHANTOM_LLAMA_AVAILABLE=1)
endif()
if(TARGET whisper)
    target_link_libraries(phantom_native PRIVATE whisper)
    target_compile_definitions(phantom_native PRIVATE PHANTOM_WHISPER_AVAILABLE=1)
endif()
