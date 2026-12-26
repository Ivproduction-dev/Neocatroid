cmake_minimum_required(VERSION 3.22.1)
project(NeoBox2DTests LANGUAGES C CXX)

find_package(Java REQUIRED COMPONENTS Development)
find_package(JNI REQUIRED)
set(main "${CMAKE_CURRENT_SOURCE_DIR}/../../main")
set(bridge "${main}/java/org/catrobat/catroid/physics/v2/Box2D31Bridge.java")
set(header "${CMAKE_CURRENT_BINARY_DIR}/org_catrobat_catroid_physics_v2_Box2D31Bridge.h")
add_custom_command(OUTPUT "${header}"
    COMMAND "${Java_JAVAC_EXECUTABLE}" -h . -d . "${bridge}"
    DEPENDS "${bridge}" VERBATIM)

add_subdirectory("${main}/cpp/box2d" box2d)
add_executable(box2d_tests Box2DTest.cpp "${main}/cpp/neo2d_box2d.cpp" "${header}")
target_compile_features(box2d_tests PRIVATE cxx_std_17)
target_include_directories(box2d_tests PRIVATE ${JNI_INCLUDE_DIRS})
target_compile_options(box2d_tests PRIVATE -ffp-contract=off -include "${header}" -UNDEBUG)
target_link_libraries(box2d_tests PRIVATE box2d)

enable_testing()
add_test(NAME Box2D32 COMMAND box2d_tests)
