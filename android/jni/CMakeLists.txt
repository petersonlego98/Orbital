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

#Passed by android/build.gradle. Being a configure argument, it also changes AGP's
#configuration key, so provisioning the SDK forces a fresh configure instead of
#reusing a cache that was configured as the stub.
option(ORBITAL_EOS_SDK "The EOS SDK AAR is provisioned" OFF)
set(ORBITAL_EOS_AAR "" CACHE FILEPATH "Path to eossdk-StaticSTDC-release.aar")

set(EOS_IMPORTED_LIB "${EOS_UNPACKED_DIR}/jni/${ANDROID_ABI}/libEOSSDK.so")

#The Gradle unzip normally runs first; if this configure ran before it, extract the ABI's
#library straight from the AAR so the result never depends on task ordering. The AAR only ships
#64-bit libraries, and ARCHIVE_EXTRACT fails on a pattern it cannot find.
if(ORBITAL_EOS_SDK AND NOT EXISTS "${EOS_IMPORTED_LIB}" AND EXISTS "${ORBITAL_EOS_AAR}" AND ANDROID_ABI MATCHES "64")
    set(EOS_FALLBACK_DIR "${CMAKE_CURRENT_BINARY_DIR}/eossdk")
    file(ARCHIVE_EXTRACT INPUT "${ORBITAL_EOS_AAR}" DESTINATION "${EOS_FALLBACK_DIR}"
        PATTERNS "jni/${ANDROID_ABI}/libEOSSDK.so")
    if(EXISTS "${EOS_FALLBACK_DIR}/jni/${ANDROID_ABI}/libEOSSDK.so")
        set(EOS_IMPORTED_LIB "${EOS_FALLBACK_DIR}/jni/${ANDROID_ABI}/libEOSSDK.so")
    endif()
endif()

if(ORBITAL_EOS_SDK AND NOT EXISTS "${EOS_IMPORTED_LIB}" AND ANDROID_ABI MATCHES "64")
    message(FATAL_ERROR "EOS SDK is provisioned but ${EOS_IMPORTED_LIB} is missing for ${ANDROID_ABI}; "
        "refusing to build the no-op bridge for a 64-bit ABI.")
endif()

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
    if(ANDROID_ABI MATCHES "64")
        message(WARNING "EOS SDK not provisioned: building the no-op EOS bridge for ${ANDROID_ABI}.")
    else()
        message(STATUS "No EOS SDK binary for ${ANDROID_ABI}: building the no-op EOS bridge.")
    endif()
    target_compile_definitions(orbital_eos PRIVATE ORBITAL_EOS_UNAVAILABLE)
    target_link_libraries(orbital_eos log)
endif()
