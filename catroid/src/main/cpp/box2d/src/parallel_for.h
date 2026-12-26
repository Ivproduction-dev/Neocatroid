// SPDX-FileCopyrightText: 2026 Erin Catto
// SPDX-License-Identifier: MIT

#pragma once

typedef struct b2World b2World;

typedef void b2ParallelForCallback( int startIndex, int endIndex, int workerIndex, void* context );

void b2ParallelFor( b2World* world, b2ParallelForCallback* callback, int itemCount, int minRange, void* context );
