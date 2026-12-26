// SPDX-FileCopyrightText: 2026 Erin Catto
// SPDX-License-Identifier: MIT

#pragma once

#include "recording.h"

#include <stdint.h>

typedef struct b2World b2World;

void b2SerializeWorld( b2World* world, b2RecBuffer* buf );

uint64_t b2HashWorldStateDeep( b2World* world );
