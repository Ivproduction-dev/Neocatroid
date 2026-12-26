// SPDX-FileCopyrightText: 2023 Erin Catto
// SPDX-License-Identifier: MIT

#pragma once

#include "container.h"
#include "core.h"

#include "box2d/collision.h"
#include "box2d/math_functions.h"
#include "box2d/types.h"

typedef struct b2Shape b2Shape;
typedef struct b2World b2World;

enum b2ContactFlags
{

	b2_contactTouchingFlag = 0x00000001,

	b2_contactHitEventFlag = 0x00000002,

	b2_contactEnableContactEvents = 0x00000004,

	b2_contactRecycleFlag = 0x00000008,

	b2_simTouchingFlag = 0x00010000,

	b2_simDisjoint = 0x00020000,

	b2_simStartedTouching = 0x00040000,

	b2_simStoppedTouching = 0x00080000,

	b2_simEnableHitEvent = 0x00100000,

	b2_simEnablePreSolveEvents = 0x00200000,

	b2_simRelativeTransformValid = 0x00400000,
};

typedef struct b2ContactEdge
{
	int bodyId;
	int prevKey;
	int nextKey;
} b2ContactEdge;

typedef struct b2Contact
{
	b2ContactEdge edges[2];

	int islandId;

	int islandIndex;

	int setIndex;

	int colorIndex;

	int localIndex;

	int shapeIdA;
	int shapeIdB;
	int contactId;

	uint32_t flags;

	uint32_t generation;
} b2Contact;

typedef struct b2ContactSim
{
	int contactId;

	b2Rot cachedRotationA;
	b2Rot cachedRotationB;
	b2Transform cachedRelativePose;

#if B2_ENABLE_VALIDATION
	int bodyIdA;
	int bodyIdB;
#endif

	int encodedBodySimA;
	int encodedBodySimB;

	uint32_t simFlags;

	int shapeIdA;
	int shapeIdB;

	float invMassA;
	float invIA;

	float invMassB;
	float invIB;

	b2Manifold manifold;

	float friction;
	float restitution;
	float rollingResistance;
	float tangentSpeed;

	b2SimplexCache cache;
} b2ContactSim;

bool b2CanCollide( b2ShapeType typeA, b2ShapeType typeB );

void b2CreateContact( b2World* world, b2Shape* shapeA, b2Shape* shapeB );
void b2DestroyContact( b2World* world, b2Contact* contact );

b2ContactSim* b2GetContactSim( b2World* world, b2Contact* contact );

bool b2UpdateContact( b2World* world, b2ContactSim* contactSim, b2Shape* shapeA, b2WorldTransform transformA, b2Vec2 centerOffsetA,
					  b2Shape* shapeB, b2WorldTransform transformB, b2Vec2 centerOffsetB );

b2DeclareArray( b2Contact );
b2DeclareArray( b2ContactSim );

static inline float b2MixFriction( float frictionA, float frictionB )
{
	return sqrtf( frictionA * frictionB );
}

static inline float b2MixRestitution( float restitutionA, float restitutionB )
{
	return b2MaxFloat( restitutionA, restitutionB );
}
