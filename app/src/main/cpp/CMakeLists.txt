cmake_minimum_required(VERSION 3.22.1)
project(apriltag_jni C)

# AprilTag 3 (BSD 2-Clause, see apriltag/LICENSE.md), vendored at the commit in apriltag/VERSION.
file(GLOB APRILTAG_SOURCES
    ${CMAKE_CURRENT_SOURCE_DIR}/apriltag/*.c
    ${CMAKE_CURRENT_SOURCE_DIR}/apriltag/common/*.c)

add_library(apriltag_jni SHARED apriltag_jni.c ${APRILTAG_SOURCES})

target_include_directories(apriltag_jni PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/apriltag)
set_target_properties(apriltag_jni PROPERTIES C_STANDARD 99 C_EXTENSIONS ON)
target_compile_definitions(apriltag_jni PRIVATE NDEBUG)
target_compile_options(apriltag_jni PRIVATE -O3 -Wno-unused-parameter -Wno-sign-compare -Wno-unused-function)
# 16 KB page alignment for newer Android devices.
target_link_options(apriltag_jni PRIVATE "-Wl,-z,max-page-size=16384")
target_link_libraries(apriltag_jni m)
