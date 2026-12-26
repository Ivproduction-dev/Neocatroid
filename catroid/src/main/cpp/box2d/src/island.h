// SPDX-FileCopyrightText: 2023 Erin Catto
// SPDX-License-Identifier: MIT

#pragma once

#include "container.h"

#include <stdbool.h>
#include <stdint.h>

typedef struct b2Contact b2Contact;
typedef struct b2Joint b2Joint;
typedef struct b2World b2World;

typedef struct b2ContactLink
{
	int contactId;
	int bodyIdA;
	int bodyIdB;
} b2ContactLink;

b2DeclareArray( b2ContactLink );

typedef struct b2JointLink
{
	int jointId;
	int bodyIdA;
	int bodyIdB;
} b2JointLink;

b2DeclareArray( b2JointLink );

typedef struct b2Island
{

	int setIndex;

	int localIndex;

	int islandId;

	int constraintRemoveCount;

	b2Array( int ) bodies;

	b2Array( b2ContactLink ) contacts;
	b2Array( b2JointLink ) joints;

} b2Island;

b2DeclareArray( b2Island );

typedef struct b2IslandSim
{
	int islandId;
} b2IslandSim;

b2DeclareArray( b2IslandSim );

b2Island* b2CreateIsland( b2World* world, int setIndex );
void b2DestroyIsland( b2World* world, int islandId );

void b2LinkContact( b2World* world, b2Contact* contact );

void b2UnlinkContact( b2World* world, b2Contact* contact );

void b2LinkJoint( b2World* world, b2Joint* joint );

void b2UnlinkJoint( b2World* world, b2Joint* joint );

void b2SplitIsland( b2World* world, int baseId );
void b2SplitIslandTask( void* context );

void b2ValidateIsland( b2World* world, int islandId );
