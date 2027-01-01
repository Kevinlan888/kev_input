cmake_minimum_required(VERSION 3.22.1)
project("kev_rime_jni")

add_library(kev_rime_jni SHARED native-lib.cpp)
find_library(log-lib log)
target_link_libraries(kev_rime_jni ${log-lib})
