cmake_minimum_required(VERSION 3.22.1)
project(kryon_bridge LANGUAGES C)

set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)

add_library(kryon_bridge SHARED
    kryon_bridge.c
)

find_library(log-lib log)
find_library(android-lib android)
find_library(egl-lib EGL)
find_library(gles2-lib GLESv2)

target_link_libraries(kryon_bridge
    ${log-lib}
    ${android-lib}
    ${egl-lib}
    ${gles2-lib}
    dl
)
