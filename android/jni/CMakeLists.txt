cmake_minimum_required(VERSION 3.22.1)
project(orbital_eos LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(EOS_SDK_DIR "${CMAKE_CURRENT_SOURCE_DIR}/eos-sdk")
set(EOS_UNPACKED_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../build/unpacked/eossdk-StaticSTDC-release")

add_library(orbital_eos SHARED
    eos_bridge.cpp
)

if(EXISTS "${EOS_SDK_DIR}/SDK/Include/eos_sdk.h")
    target_include_directories(orbital_eos PRIVATE
        "${EOS_SDK_DIR}/SDK/Include"
        "${EOS_SDK_DIR}/SDK/Include/Android"
    )
endif()

set(EOS_IMPORTED_LIB "${EOS_UNPACKED_DIR}/jni/${ANDROID_ABI}/libEOSSDK.so")

if(EXISTS "${EOS_IMPORTED_LIB}")
    add_library(EOSSDK SHARED IMPORTED)
    set_target_properties(EOSSDK PROPERTIES
        IMPORTED_LOCATION "${EOS_IMPORTED_LIB}"
    )
    target_link_libraries(orbital_eos
        EOSSDK
        log
    )
else()
    #No EOS SDK binary for this ABI (e.g. armeabi-v7a / x86): compile no-op JNI stubs
    #so the game keeps supporting those devices and EosBridge reports unavailable.
    target_compile_definitions(orbital_eos PRIVATE ORBITAL_EOS_UNAVAILABLE)
    target_link_libraries(orbital_eos log)
endif()
