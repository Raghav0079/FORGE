cmake_minimum_required(VERSION 3.20)
project(forge_core LANGUAGES CXX)

include(CTest)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

if (WIN32)
    add_definitions(-D_WIN32_WINNT=0x0601)
endif()

add_executable(forge_core
    src/main.cpp
    src/task_queue.cpp
    src/worker_manager.cpp
    src/socket_server.cpp
)

target_include_directories(forge_core PRIVATE include)

if (WIN32)
    target_link_libraries(forge_core PRIVATE ws2_32)
else()
    find_package(Threads REQUIRED)
    target_link_libraries(forge_core PRIVATE Threads::Threads)
endif()

if (BUILD_TESTING)
    add_executable(forge_core_scheduler_tests
        tests/scheduler_test.cpp
        src/task_queue.cpp
        src/worker_manager.cpp
    )
    target_include_directories(forge_core_scheduler_tests PRIVATE include)
    if (NOT WIN32)
        target_link_libraries(forge_core_scheduler_tests PRIVATE Threads::Threads)
    endif()
    add_test(NAME forge_core_scheduler_tests COMMAND forge_core_scheduler_tests)
endif()

