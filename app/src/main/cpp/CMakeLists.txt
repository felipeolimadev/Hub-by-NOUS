cmake_minimum_required(VERSION 3.22.1)
project(nous_native LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# --- ONNX Runtime + MediaTek NeuroPilot plugin EP -------------------------------------------
# libonnxruntime.so comes from the com.microsoft.onnxruntime:onnxruntime-android AAR and the
# plugin EP libraries come from app/src/main/jniLibs/arm64-v8a. Neither is linked here: the JNI
# bridge dlopen()s libonnxruntime.so and registers the EP at runtime, using the vendored headers
# in onnx/include only for struct layout.
add_library(nous_onnx SHARED onnx_chat_jni.cpp)
target_compile_features(nous_onnx PRIVATE cxx_std_17)
target_compile_options(nous_onnx PRIVATE -Wall -Wextra -Werror=return-type)
target_link_options(nous_onnx PRIVATE "-Wl,-z,max-page-size=16384")
target_include_directories(nous_onnx PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/onnx/include")
target_link_libraries(nous_onnx PRIVATE c++_shared android log dl)

# --- MNN (built from a pinned Alibaba/MNN checkout when MNN_SOURCE_ROOT is provided) ---------
if(NOT DEFINED MNN_SOURCE_ROOT OR MNN_SOURCE_ROOT STREQUAL "" OR
   NOT DEFINED MNN_INSTALL_ROOT OR MNN_INSTALL_ROOT STREQUAL "")
  message(STATUS "MNN_SOURCE_ROOT/MNN_INSTALL_ROOT not set: building nous_onnx only (no nous_mnn).")
  return()
endif()

set(MNN_LIBRARY "${MNN_INSTALL_ROOT}/lib/${ANDROID_ABI}/libMNN.so")
if(NOT EXISTS "${MNN_LIBRARY}")
  set(MNN_LIBRARY "${MNN_INSTALL_ROOT}/lib/libMNN.so")
endif()
if(NOT EXISTS "${MNN_LIBRARY}")
  message(FATAL_ERROR "libMNN.so not found under ${MNN_INSTALL_ROOT}/lib")
endif()

add_library(MNN SHARED IMPORTED GLOBAL)
set_target_properties(MNN PROPERTIES IMPORTED_LOCATION "${MNN_LIBRARY}")

add_library(nous_mnn SHARED mnn_chat_jni.cpp)
target_compile_features(nous_mnn PRIVATE cxx_std_17)
target_compile_options(nous_mnn PRIVATE -Wall -Wextra -Werror=return-type)
target_link_options(nous_mnn PRIVATE "-Wl,-z,max-page-size=16384")
target_include_directories(nous_mnn PRIVATE
  "${MNN_SOURCE_ROOT}/include"
  "${MNN_SOURCE_ROOT}/source"
  "${MNN_SOURCE_ROOT}/transformers/llm/engine/include"
)
target_link_libraries(nous_mnn PRIVATE MNN c++_shared android log)
