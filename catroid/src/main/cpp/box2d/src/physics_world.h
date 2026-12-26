// SPDX-FileCopyrightText: 2023 Erin Catto
// SPDX-License-Identifier: MIT

#pragma once

typedef struct b2Recording b2Recording;

#include "arena_allocator.h"
#include "bitset.h"
#include "broad_phase.h"
#include "constraint_graph.h"
#include "container.h"
#include "id_pool.h"
#include "sensor.h"
#include "shape.h"
#include "solver_set.h"

#include "box2d/types.h"

b2DeclareArray( b2BodyMoveEvent );
b2DeclareArray( b2ContactBeginTouchEvent );
b2DeclareArray( b2ContactEndTouchEvent );
b2DeclareArray( b2ContactHitEvent );
b2DeclareArray( b2JointEvent );
b2DeclareArray( b2SensorBeginTouchEvent );
b2DeclareArray( b2SensorEndTouchEvent );
b2DeclareArray( b2TaskContext );

typedef struct b2TaskContext
{

	b2Array( b2SensorHit ) sensorHits;

	b2Array( uint64_t ) pairKeys;

	b2BitSet contactStateBitSet;

	b2BitSet hitEventBitSet;

	bool hasHitEvents;

	b2BitSet jointStateBitSet;

	b2BitSet enlargedSimBitSet;

	b2BitSet awakeIslandBitSet;

	float splitSleepTime;
	int splitIslandId;

	int recycledContactCount;

} b2TaskContext;

typedef struct b2World
{
	b2Stack stack;
	b2BroadPhase broadPhase;
	b2ConstraintGraph constraintGraph;

	b2IdPool bodyIdPool;

	b2Array( b2Body ) bodies;

	b2IdPool solverSetIdPool;

	b2Array( b2SolverSet ) solverSets;

	b2IdPool jointIdPool;

	b2Array( b2Joint ) joints;

	b2IdPool contactIdPool;

	b2Array( b2Contact ) contacts;

	b2IdPool islandIdPool;

	b2Array( b2Island ) islands;

	b2IdPool shapeIdPool;
	b2IdPool chainIdPool;

	b2Array( b2Shape ) shapes;

	b2Array( b2AABB ) fatAABBs;

	b2Array( b2ChainShape ) chainShapes;

	b2Array( b2Sensor ) sensors;

	b2Array( b2TaskContext ) taskContexts;
	b2Array( b2SensorTaskContext ) sensorTaskContexts;

	b2Array( b2BodyMoveEvent ) bodyMoveEvents;
	b2Array( b2SensorBeginTouchEvent ) sensorBeginEvents;
	b2Array( b2ContactBeginTouchEvent ) contactBeginEvents;

	b2Array( b2SensorEndTouchEvent ) sensorEndEvents[2];
	b2Array( b2ContactEndTouchEvent ) contactEndEvents[2];
	int endEventArrayIndex;

	b2Array( b2ContactHitEvent ) contactHitEvents;
	b2Array( b2JointEvent ) jointEvents;

	b2BitSet debugBodySet;
	b2BitSet debugJointSet;
	b2BitSet debugContactSet;
	b2BitSet debugIslandSet;

	uint64_t stepIndex;

	int splitIslandId;

	b2Vec2 gravity;
	float hitEventThreshold;
	float restitutionThreshold;
	int restitutionIterations;
	bool enableRestitutionPropagation;
	float maxLinearSpeed;
	float contactSpeed;
	float contactHertz;
	float contactDampingRatio;
	float contactRecycleDistance;

	b2FrictionCallbackFcn* frictionCallback;
	b2RestitutionCallbackFcn* restitutionCallback;

	uint16_t generation;

	b2Profile profile;

	b2Capacity maxCapacity;

	b2PreSolveCallbackFcn* preSolveFcn;
	b2PreContinuousCallbackFcn* preContinuousFcn;
	void* preSolveContext;

	b2CustomFilterCallbackFcn* customFilterFcn;
	void* customFilterContext;

	int workerCount;
	int simdWidth;
	b2EnqueueTaskCallbackFcn* enqueueTaskFcn;
	b2FinishTaskCallbackFcn* finishTaskFcn;
	void* userTaskContext;
	void* userTreeTask;

	struct b2Scheduler* scheduler;

	void* userData;

	b2Recording* recording;

	float inv_h;

	float inv_dt;

	int activeTaskCount;
	int taskCount;

	uint16_t worldId;

	bool enableSleep;
	bool locked;
	bool enableWarmStarting;
	bool enableContinuous;
	bool inUse;
} b2World;

b2World* b2GetWorldFromId( b2WorldId id );
b2World* b2GetWorld( int index );
b2World* b2GetWorldLocked( int index );

bool b2ComputeWorldBounds( b2World* world, b2AABB* bounds );

void b2ValidateConnectivity( b2World* world );
void b2ValidateSolverSets( b2World* world );
void b2ValidateContacts( b2World* world );
