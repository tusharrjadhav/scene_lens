cmake_minimum_required(VERSION 3.22.1)
project(miragejni LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(miragejni SHARED mirage_jni.cpp)

target_include_directories(miragejni PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/include")

# 16 KB page-size alignment for Android 15+ devices.
target_link_options(miragejni PRIVATE "-Wl,-z,max-page-size=16384")

find_library(log-lib log)

set(CACTUS_STATIC_LIB "${CMAKE_CURRENT_SOURCE_DIR}/prebuilt/${ANDROID_ABI}/libcactus.a")
if(EXISTS "${CACTUS_STATIC_LIB}")
  message(STATUS "SceneLens: Linking Cactus static library for ABI ${ANDROID_ABI}")
  add_library(cactus STATIC IMPORTED)
  set_target_properties(cactus PROPERTIES IMPORTED_LOCATION "${CACTUS_STATIC_LIB}")
  target_compile_definitions(miragejni PRIVATE SCENELENS_HAS_CACTUS=1)
  target_link_libraries(miragejni PRIVATE cactus m ${log-lib})
else()
  message(STATUS "SceneLens: No prebuilt libcactus.a for ABI ${ANDROID_ABI}; building graceful fallback stub")
  target_compile_definitions(miragejni PRIVATE SCENELENS_HAS_CACTUS=0)
  target_link_libraries(miragejni PRIVATE ${log-lib})
endif()
