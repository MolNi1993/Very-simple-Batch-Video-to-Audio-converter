cmake_minimum_required(VERSION 3.18.1)
project(androidlame C)

add_library(androidlame SHARED
        AndroidLame.c
        libmp3lame/VbrTag.c
        libmp3lame/bitstream.c
        libmp3lame/encoder.c
        libmp3lame/fft.c
        libmp3lame/gain_analysis.c
        libmp3lame/id3tag.c
        libmp3lame/lame.c
        libmp3lame/newmdct.c
        libmp3lame/presets.c
        libmp3lame/psymodel.c
        libmp3lame/quantize.c
        libmp3lame/quantize_pvt.c
        libmp3lame/reservoir.c
        libmp3lame/set_get.c
        libmp3lame/tables.c
        libmp3lame/takehiro.c
        libmp3lame/util.c
        libmp3lame/vbrquantize.c
        libmp3lame/version.c)

target_compile_definitions(androidlame PRIVATE STDC_HEADERS)
target_compile_options(androidlame PRIVATE
        -O2
        -ffile-prefix-map=${CMAKE_CURRENT_SOURCE_DIR}=.
        -Wno-implicit-function-declaration
        -Wno-implicit-int
        -Wno-pointer-sign
        -Wno-shift-negative-value)
target_include_directories(androidlame PRIVATE
        ${CMAKE_CURRENT_SOURCE_DIR}
        ${CMAKE_CURRENT_SOURCE_DIR}/libmp3lame)

find_library(log-lib log)
target_link_libraries(androidlame ${log-lib})

# 16-KB-Seitenausrichtung für Geräte mit Android 15 und neuer
target_link_options(androidlame PRIVATE "-Wl,-z,max-page-size=16384")
