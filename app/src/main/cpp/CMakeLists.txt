cmake_minimum_required(VERSION 3.22.1)
project(nous_mnn LANGUAGES CXX)

if(NOT DEFINED MNN_SOURCE_ROOT OR MNN_SOURCE_ROOT STREQUAL "")
  message(FATAL_ERROR "Set MNN_SOURCE_ROOT to the pinned Alibaba/MNN 3.6.2 checkout.")
endif()
if(NOT DEFINED MNN_INSTALL_ROOT OR MNN_INSTALL_ROOT STREQUAL "")
  message(FATAL_ERROR "Set MNN_INSTALL_ROOT to the Android MNN install directory.")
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
