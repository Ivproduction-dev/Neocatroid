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

add_library(paint_filters SHARED "${main}/cpp/paint_filters.cpp")
target_compile_features(paint_filters PRIVATE cxx_std_17)
target_compile_options(paint_filters PRIVATE -ffp-contract=off)
target_include_directories(paint_filters PRIVATE ${JNI_INCLUDE_DIRS})
add_custom_target(paint_filters_test ALL
    COMMAND "${Java_JAVAC_EXECUTABLE}" -d . "${CMAKE_CURRENT_SOURCE_DIR}/NativeFilters.java"
    DEPENDS paint_filters VERBATIM)
add_test(NAME PaintFilters COMMAND "${Java_JAVA_EXECUTABLE}" -ea -cp .
    org.catrobat.catroid.paintroid.tools.effects.NativeFilters "$<TARGET_FILE:paint_filters>")

add_library(raptor_lod SHARED "${main}/cpp/mesh_lod_generator.cpp")
set_target_properties(raptor_lod PROPERTIES OUTPUT_NAME catroid)
target_compile_features(raptor_lod PRIVATE cxx_std_17)
target_include_directories(raptor_lod PRIVATE ${JNI_INCLUDE_DIRS})
add_custom_target(raptor_lod_test ALL
    COMMAND "${Java_JAVAC_EXECUTABLE}" -d .
        "${main}/java/org/catrobat/catroid/raptor/lod/NativeLODGenerator.java"
        "${CMAKE_CURRENT_SOURCE_DIR}/NativeLodTest.java"
    DEPENDS raptor_lod VERBATIM)
add_test(NAME RaptorLOD COMMAND "${Java_JAVA_EXECUTABLE}" -ea
    "-Djava.library.path=$<TARGET_FILE_DIR:raptor_lod>" -cp . org.catrobat.catroid.raptor.lod.NativeLodTest)
