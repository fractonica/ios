# The two native libraries, for Android (Gradle, :native) and for this machine (tools/host-native.sh), from the same
# sources:
#   frkit    the C core of the Fractonica clock (../../core) and its JNI glue (kit/)
#   frnode   the firmware's node (../../devices, fr_embed) and its JNI glue (node/)
cmake_minimum_required(VERSION 3.22)
project(fractonica_android LANGUAGES C CXX)

set(CMAKE_C_STANDARD 99)
set(CMAKE_CXX_STANDARD 23)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
if(NOT CMAKE_BUILD_TYPE OR CMAKE_BUILD_TYPE STREQUAL "Debug")
    add_compile_options(-O2)  # The core's rasters are slow without it, and a debug build of the app draws them too.
endif()

# The checkouts stand beside this one: fractonica-org/{core,devices,ios}.
get_filename_component(FRACTONICA_ORG "${CMAKE_CURRENT_LIST_DIR}/../../../../../.." ABSOLUTE)
set(FRACTONICA_CORE "${FRACTONICA_ORG}/core" CACHE PATH "The checkout of the C core")
set(FRACTONICA_DEVICES "${FRACTONICA_ORG}/devices" CACHE PATH "The checkout of the devices repository")

if(ANDROID)
    set(FR_JNI_INCLUDES "")
else()
    find_package(JNI REQUIRED)
    set(FR_JNI_INCLUDES ${JNI_INCLUDE_DIRS})
endif()

# --- frkit -----------------------------------------------------------------------------------------------------------
file(GLOB FR_CORE_SOURCES CONFIGURE_DEPENDS "${FRACTONICA_CORE}/src/*.c")
file(GLOB FR_KIT_GLUE CONFIGURE_DEPENDS "${CMAKE_CURRENT_LIST_DIR}/kit/*.cpp")
add_library(frkit SHARED ${FR_CORE_SOURCES} ${FR_KIT_GLUE})
target_include_directories(frkit PRIVATE "${FRACTONICA_CORE}/include" ${FR_JNI_INCLUDES})

# --- frnode ----------------------------------------------------------------------------------------------------------
set(FR_POSIX_TEST_HOOKS OFF CACHE BOOL "" FORCE)
include("${FRACTONICA_DEVICES}/firmware/components/fr_posix/fractonica-posix.cmake")
file(GLOB FR_EMBED_SOURCES CONFIGURE_DEPENDS "${FRACTONICA_DEVICES}/firmware/components/fr_embed/src/*.cpp")
file(GLOB FR_NODE_GLUE CONFIGURE_DEPENDS "${CMAKE_CURRENT_LIST_DIR}/node/*.cpp")
add_library(frnode SHARED ${FR_EMBED_SOURCES} ${FR_NODE_GLUE})
target_include_directories(frnode PRIVATE
    "${FRACTONICA_DEVICES}/firmware/components/fr_embed/include" ${FR_JNI_INCLUDES})
target_link_libraries(frnode PRIVATE fr_posix)

if(ANDROID)
    target_link_libraries(frkit PRIVATE log)
    target_link_libraries(frnode PRIVATE log)
    # Android 15 and later may use memory pages of 16 KB.
    target_link_options(frkit PRIVATE "-Wl,-z,max-page-size=16384")
    target_link_options(frnode PRIVATE "-Wl,-z,max-page-size=16384")
endif()
