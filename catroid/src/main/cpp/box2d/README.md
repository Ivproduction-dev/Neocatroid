# Box2D 3.2.0

NeoCatroid vendors the library sources and headers from [v3.2.0](https://github.com/erincatto/box2d/tree/178495ba35695aefe9c321e569d2277f06db3b90) under the [MIT license](LICENSE). The local CMake target builds the single-precision library. Upstream tools, examples and non-license comments are omitted.

Selected changes to Erin Catto’s [contact recycling](https://box2d.org/posts/2026/10/contact-recycling/):

- [#1129](https://github.com/erincatto/box2d/commit/dd8bd3fb525f0f33f1079f8ca3c5770783c44a53): `src/physics_world.c` checks time of impact before reusing a non-touching contact. `src/contact.c` and `b2Shape_EnablePreSolveEvents` in `src/shape.c` keep pre-solve callbacks active for new and existing contacts.
- [#1137](https://github.com/erincatto/box2d/commit/21e7c0bd138b7bdd4e6ac62a3c6dcfa73de51bc0): `src/shape.c` invalidates cached contacts on friction, restitution, user material, surface material and hit event changes.
