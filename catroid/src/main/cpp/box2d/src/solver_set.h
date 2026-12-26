// SPDX-FileCopyrightText: 2023 Erin Catto
// SPDX-License-Identifier: MIT

#pragma once

#include "contact.h"
#include "container.h"
#include "island.h"
#include "joint.h"

typedef struct b2Body b2Body;
typedef struct b2World b2World;

enum b2SolverSetType
{

	b2_staticSet = 0,

	b2_disabledSet = 1,

	b2_awakeSet = 2,

	b2_firstSleepingSet = 3,
};

typedef struct b2SolverSet
{

	b2Array( b2BodySim ) bodySims;

	b2Array( b2BodyState ) bodyStates;

	b2Array( b2JointSim ) jointSims;

	b2Array( b2ContactSim ) contactSims;

	b2Array( b2IslandSim ) islandSims;

	int setIndex;
} b2SolverSet;

void b2DestroySolverSet( b2World* world, int setIndex );

void b2WakeSolverSet( b2World* world, int setIndex );
void b2TrySleepIsland( b2World* world, int islandId );

void b2MergeSolverSets( b2World* world, int setIndex1, int setIndex2 );

b2Body* b2RemoveBodySim( b2World* world, b2SolverSet* set, int localIndex );

void b2TransferBody( b2World* world, b2SolverSet* targetSet, b2SolverSet* sourceSet, b2Body* body );
void b2TransferJoint( b2World* world, b2SolverSet* targetSet, b2SolverSet* sourceSet, b2Joint* joint );

b2DeclareArray( b2SolverSet );
