cmake_minimum_required(VERSION 3.22.1)
project("kev_rime_jni")

set(JNILIBS_ABI_DIR "${CMAKE_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}")

if(EXISTS "${JNILIBS_ABI_DIR}/librime.so")
    set(RIME_PREBUILT_LIB "${JNILIBS_ABI_DIR}/librime.so")
elseif(EXISTS "${JNILIBS_ABI_DIR}/librime_jni.so")
    set(RIME_PREBUILT_LIB "${JNILIBS_ABI_DIR}/librime_jni.so")
else()
    message(FATAL_ERROR "Prebuilt librime.so or librime_jni.so not found in ${JNILIBS_ABI_DIR}. Run scripts/fetch_rime_deps.ps1 first.")
endif()

add_library(rime_prebuilt SHARED IMPORTED)
set_target_properties(rime_prebuilt PROPERTIES
    IMPORTED_LOCATION "${RIME_PREBUILT_LIB}"
)

add_library(kev_rime_jni SHARED native-lib.cpp)

target_include_directories(kev_rime_jni PRIVATE "${CMAKE_SOURCE_DIR}/include")

find_library(log-lib log)

target_link_libraries(kev_rime_jni
    rime_prebuilt
    ${log-lib}
)
