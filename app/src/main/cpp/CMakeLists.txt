cmake_minimum_required(VERSION 3.22.1)
project("blpal-native")

add_library(blpal-native SHARED
        native-lib.cpp)

find_library(log-lib log)

# 性能优化第5轮：面向老设备(4GB/10年前CPU)的原生计算指令与死代码消除。
# -O3：批量像素/复利积分热点向量化；-ffast-math：允许浮点重排（亮度统计可容忍）；
# -fvisibility=hidden：隐藏非导出符号，减小 .so 体积并加快动态链接重定位。
target_compile_options(blpal-native PRIVATE
        -O3
        -ffast-math
        -fvisibility=hidden
        -ffunction-sections
        -fdata-sections)

target_link_options(blpal-native PRIVATE
        -Wl,--gc-sections)

target_link_libraries(blpal-native ${log-lib})
