cmake_minimum_required(VERSION 3.22.1)
project("sublivo_audio" LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(
    sublivo_audio
    SHARED
    audio_processor.cpp
)

find_library(log-lib log)

target_link_libraries(
    sublivo_audio
    ${log-lib}
)
