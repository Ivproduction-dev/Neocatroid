cmake_minimum_required(VERSION 3.22.1)
project(box2d VERSION 3.2.0 LANGUAGES C)

add_library(box2d STATIC
    src/aabb.c
    src/arena_allocator.c
    src/bitset.c
    src/body.c
    src/broad_phase.c
    src/constraint_graph.c
    src/contact.c
    src/contact_solver.c
    src/contact_solver_w4.c
    src/contact_solver_w8.c
    src/core.c
    src/distance.c
    src/distance_joint.c
    src/dynamic_tree.c
    src/geometry.c
    src/hull.c
    src/id_pool.c
    src/island.c
    src/joint.c
    src/manifold.c
    src/math_functions.c
    src/motor_joint.c
    src/mover.c
    src/mover_joint.c
    src/parallel_for.c
    src/physics_world.c
    src/pogo_joint.c
    src/prismatic_joint.c
    src/recording.c
    src/replay.c
    src/revolute_joint.c
    src/scheduler.c
    src/sensor.c
    src/shape.c
    src/simd.c
    src/snapshot.c
    src/solver.c
    src/solver_set.c
    src/table.c
    src/timer.c
    src/types.c
    src/weld_joint.c
    src/wheel_joint.c
)
set_target_properties(box2d PROPERTIES
    C_STANDARD 17 C_STANDARD_REQUIRED ON C_EXTENSIONS ON
    POSITION_INDEPENDENT_CODE ON C_VISIBILITY_PRESET hidden)
target_include_directories(box2d PUBLIC include PRIVATE src)
target_compile_options(box2d PRIVATE -O3 -ffp-contract=off)
target_link_libraries(box2d PUBLIC m)
