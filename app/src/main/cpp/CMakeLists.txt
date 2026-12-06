cmake_minimum_required(VERSION 3.22.1)
project("blpal-native")

add_library(blpal-native SHARED
        native-lib.cpp)

find_library(log-lib log)

target_link_libraries(blpal-native ${log-lib})
