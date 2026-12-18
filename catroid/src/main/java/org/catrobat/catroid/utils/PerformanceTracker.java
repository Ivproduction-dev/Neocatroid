package org.catrobat.catroid.utils;

import android.util.Log;
import org.catrobat.catroid.BuildConfig;
import org.catrobat.catroid.content.Script;
import java.util.concurrent.atomic.AtomicLong;

public class PerformanceTracker {
    public static volatile boolean enabled = BuildConfig.DEBUG;

    public static final int SECTION_PRE_LOGIC = 0;
    public static final int SECTION_REBUILD_CACHES = 1;
    public static final int SECTION_BEFORE_UPDATE = 2;
    public static final int SECTION_SCENE_UPDATE = 3;
    public static final int SECTION_AFTER_UPDATE = 4;
    public static final int SECTION_TILEMAP_PREP = 5;
    public static final int SECTION_PHYSICS = 6;
    public static final int SECTION_STAGE_ACT = 7;
    public static final int SECTION_UI_ACT = 8;
    public static final int SECTION_LOOP_MISC = 9;
    public static final int SECTION_LOGIC_TAIL = 10;
    public static final int SECTION_VM_DRAW = 11;
    public static final int SECTION_THREE_D = 12;
    public static final int SECTION_PATHFINDING = 13;
    public static final int SECTION_CAMERA = 14;
    public static final int SECTION_STAGE_DRAW = 15;
    public static final int SECTION_LIGHTS = 16;
    public static final int SECTION_UI_DRAW = 17;
    public static final int SECTION_TAIL = 18;
    public static final int SECTION_COUNT = 19;

    private static final String[] SECTION_NAMES = {
            "PreLogic", "RebuildCaches", "BeforeUpdate", "SceneUpdate", "AfterUpdate",
            "TilemapPrep", "Physics", "StageAct", "UiAct", "LoopMisc", "LogicTail",
            "VmDraw", "ThreeD", "Pathfinding", "Camera", "StageDraw", "Lights",
            "UiDraw", "Tail"
    };

    private static final long[] totalSectionTime = new long[SECTION_COUNT];
    private static long totalPhysicsTime;
    private static long totalLogicTime;
    private static long totalPostLogicTime;
    private static long totalOtherTime;
    private static long totalFrameTime;
    private static long totalSwapWaitTime;
    private static long totalUnaccountedTime;
    private static long totalSteps;
    private static long totalActors;
    private static long totalSprites;
    private static long totalClones;
    private static long frames;

    public static final AtomicLong formulaEvaluations = new AtomicLong(0);
    public static long blocksExecuted;

    public static long activeThreads;
    public static long totalBlockTimeNs;

    public static int batchFlushes;
    public static long drawCalls;
    public static long culledDraws;
    public static long cropDraws;
    public static long spanDraws;
    public static long fullQuadDraws;
    public static long cropRejectEarly;
    public static long cropRejectIdentity;
    public static long cropRejectMask;
    public static long cropRejectSize;
    public static long spanRejectArea;
    public static long spanRejectNone;
    public static long spanRejectDense;
    public static long spanRejectSaving;
    public static long gridRebuilds;
    public static long dirtyLooks;
    public static long linearTouchChecks;
    public static long gridTouchChecks;

    private static long frameSequence;
    private static long lastLogTime = System.currentTimeMillis();
    private static long lastHeavyLogTime;

    public static void setEnabled(boolean value) {
        enabled = value;
        reset();
        lastLogTime = System.currentTimeMillis();
    }

    public static long currentFrameSequence() {
        return frameSequence;
    }

    public static void recordFrame(long physicsNs, long logicNs, long postLogicNs, long otherNs) {
        recordFrame(physicsNs, logicNs, postLogicNs, otherNs, 0L, 0L, 0);
    }

    public static void recordFrame(long physicsNs, long logicNs, long postLogicNs, long otherNs,
            long frameNs, long swapWaitNs, int steps) {
        frameSequence++;
        if (!enabled) {
            return;
        }
        totalPhysicsTime += physicsNs;
        totalLogicTime += logicNs;
        totalPostLogicTime += postLogicNs;
        totalOtherTime += otherNs;
        totalFrameTime += frameNs;
        totalSwapWaitTime += swapWaitNs;
        if (frameNs > 0) {
            totalUnaccountedTime += frameNs - otherNs - logicNs - postLogicNs - physicsNs;
        }
        totalSteps += steps;
        finishFrame();
    }

    public static void recordFrameSections(long frameNs, long swapWaitNs, int steps,
            long[] sections, int actors, int sprites, int clones) {
        frameSequence++;
        if (!enabled) {
            return;
        }
        long sectionSum = 0;
        if (sections != null) {
            int count = Math.min(sections.length, SECTION_COUNT);
            for (int i = 0; i < count; i++) {
                if (sections[i] > 0) {
                    totalSectionTime[i] += sections[i];
                    sectionSum += sections[i];
                }
            }
            if (sections.length < SECTION_COUNT) {
                totalFrameTime += frameNs;
                totalSwapWaitTime += swapWaitNs;
                totalUnaccountedTime += frameNs - sectionSum;
                totalSteps += steps;
                finishFrame();
                return;
            }
            totalOtherTime += sections[SECTION_PRE_LOGIC];
            totalPhysicsTime += sections[SECTION_PHYSICS];
            totalLogicTime += sections[SECTION_REBUILD_CACHES]
                    + sections[SECTION_BEFORE_UPDATE]
                    + sections[SECTION_SCENE_UPDATE]
                    + sections[SECTION_AFTER_UPDATE]
                    + sections[SECTION_TILEMAP_PREP]
                    + sections[SECTION_STAGE_ACT]
                    + sections[SECTION_UI_ACT]
                    + sections[SECTION_LOOP_MISC]
                    + sections[SECTION_LOGIC_TAIL];
            totalPostLogicTime += sections[SECTION_VM_DRAW]
                    + sections[SECTION_THREE_D]
                    + sections[SECTION_PATHFINDING]
                    + sections[SECTION_CAMERA]
                    + sections[SECTION_STAGE_DRAW]
                    + sections[SECTION_LIGHTS]
                    + sections[SECTION_UI_DRAW]
                    + sections[SECTION_TAIL];
        }
        totalFrameTime += frameNs;
        totalSwapWaitTime += swapWaitNs;
        totalUnaccountedTime += frameNs - sectionSum;
        totalSteps += steps;
        if (actors > 0) {
            totalActors += actors;
        }
        if (sprites > 0) {
            totalSprites += sprites;
        }
        if (clones > 0) {
            totalClones += clones;
        }
        finishFrame();
    }

    private static void finishFrame() {
        frames++;
        long currentTime = System.currentTimeMillis();
        long elapsedMs = currentTime - lastLogTime;
        if (elapsedMs >= 1000) {
            printStats(elapsedMs);
            reset();
            lastLogTime = currentTime;
        }
    }

    public static void logHeavyScript(Script script, long durationNs) {
        if (!enabled) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastHeavyLogTime < 1000) {
            return;
        }
        lastHeavyLogTime = now;
        String scriptName = (script != null) ? script.getClass().getSimpleName() : "Unknown Script";
        StringBuilder builder = new StringBuilder(96);
        builder.append("HEAVY SCRIPT DETECTED: ").append(scriptName).append(" took ");
        appendFixed(builder, durationNs / 1_000_000.0, 100L);
        builder.append(" ms in a single frame!");
        Log.w("CAT_PROFILER_HEAVY", builder.toString());
    }

    private static void printStats(long elapsedMs) {
        long f = frames;
        if (f == 0) return;

        double avgBlock = (totalBlockTimeNs / (double) f) / 1_000_000.0;
        long avgThreads = activeThreads / f;
        double perSecond = 1000.0 / elapsedMs;
        long quads = cropDraws + spanDraws + fullQuadDraws;

        StringBuilder builder = new StringBuilder(1024);
        builder.append("FPS: ");
        appendFixed(builder, f * perSecond, 10L);
        appendMs(builder, "Frame", totalFrameTime, f);
        appendMs(builder, "Period", totalFrameTime + totalSwapWaitTime, f);
        appendMs(builder, "SwapWait", totalSwapWaitTime, f);
        appendMs(builder, "Unaccounted", totalUnaccountedTime, f);
        builder.append(" | StepsAvg: ");
        appendFixed(builder, totalSteps / (double) f, 100L);
        builder.append(" | ActorsAvg: ");
        appendFixed(builder, totalActors / (double) f, 10L);
        builder.append(" | SpritesAvg: ");
        appendFixed(builder, totalSprites / (double) f, 10L);
        builder.append(" | ClonesAvg: ");
        appendFixed(builder, totalClones / (double) f, 10L);
        builder.append(" | ThreadsAvg: ").append(avgThreads);
        appendMs(builder, "Logic", totalLogicTime, f);
        builder.append(" (TopSeqEst: ");
        appendFixed(builder, avgBlock, 100L);
        builder.append("ms)");
        appendMs(builder, "PostLogic", totalPostLogicTime, f);
        for (int i = 0; i < SECTION_COUNT; i++) {
            appendMs(builder, SECTION_NAMES[i], totalSectionTime[i], f);
        }
        builder.append(" | Formulas/s: ").append(Math.round(formulaEvaluations.get() * perSecond));
        builder.append(" | SeqActsEst/s: ").append(Math.round(blocksExecuted * perSecond));
        builder.append(" | BatchFlushes/s: ").append(Math.round(batchFlushes * perSecond));
        builder.append(" | Draw/s: ").append(Math.round(drawCalls * perSecond));
        builder.append(" | Culled/s: ").append(Math.round(culledDraws * perSecond));
        builder.append(" | Crop/s: ").append(Math.round(cropDraws * perSecond));
        builder.append(" | Spans/s: ").append(Math.round(spanDraws * perSecond));
        builder.append(" | FullQuad/s: ").append(Math.round(fullQuadDraws * perSecond));
        builder.append(" | QuadsEst/s: ").append(Math.round(quads * perSecond));
        builder.append(" | VertsEst/s: ").append(Math.round(quads * 4 * perSecond));
        builder.append(" | GridRebuilds/s: ").append(Math.round(gridRebuilds * perSecond));
        builder.append(" | DirtyAvg: ");
        appendFixed(builder, dirtyLooks / (double) f, 10L);
        builder.append(" | TouchLinear/s: ").append(Math.round(linearTouchChecks * perSecond));
        builder.append(" | TouchGrid/s: ").append(Math.round(gridTouchChecks * perSecond));
        builder.append(" | RejEarly/s: ").append(Math.round(cropRejectEarly * perSecond));
        builder.append(" | RejIdent/s: ").append(Math.round(cropRejectIdentity * perSecond));
        builder.append(" | RejMask/s: ").append(Math.round(cropRejectMask * perSecond));
        builder.append(" | RejSize/s: ").append(Math.round(cropRejectSize * perSecond));
        builder.append(" | SpanRejArea/s: ").append(Math.round(spanRejectArea * perSecond));
        builder.append(" | SpanRejNone/s: ").append(Math.round(spanRejectNone * perSecond));
        builder.append(" | SpanRejDense/s: ").append(Math.round(spanRejectDense * perSecond));
        builder.append(" | SpanRejSave/s: ").append(Math.round(spanRejectSaving * perSecond));
        Log.i("CAT_PROFILER", builder.toString());
    }

    private static void appendMs(StringBuilder builder, String label, long totalNs, long f) {
        builder.append(" | ").append(label).append(": ");
        appendFixed(builder, (totalNs / (double) f) / 1_000_000.0, 100L);
        builder.append("ms");
    }

    private static void appendFixed(StringBuilder builder, double value, long scale) {
        long scaled = Math.round(value * scale);
        if (scaled < 0) {
            builder.append('-');
            scaled = -scaled;
        }
        builder.append(scaled / scale).append('.');
        long fraction = scaled % scale;
        if (scale == 100L && fraction < 10L) {
            builder.append('0');
        }
        builder.append(fraction);
    }

    private static void reset() {
        for (int i = 0; i < SECTION_COUNT; i++) {
            totalSectionTime[i] = 0;
        }
        totalPhysicsTime = 0;
        totalLogicTime = 0;
        totalPostLogicTime = 0;
        totalOtherTime = 0;
        totalFrameTime = 0;
        totalSwapWaitTime = 0;
        totalUnaccountedTime = 0;
        totalSteps = 0;
        totalActors = 0;
        totalSprites = 0;
        totalClones = 0;
        frames = 0;
        formulaEvaluations.set(0);
        blocksExecuted = 0;
        activeThreads = 0;
        totalBlockTimeNs = 0;
        batchFlushes = 0;
        drawCalls = 0;
        culledDraws = 0;
        cropDraws = 0;
        spanDraws = 0;
        fullQuadDraws = 0;
        cropRejectEarly = 0;
        cropRejectIdentity = 0;
        cropRejectMask = 0;
        cropRejectSize = 0;
        spanRejectArea = 0;
        spanRejectNone = 0;
        spanRejectDense = 0;
        spanRejectSaving = 0;
        gridRebuilds = 0;
        dirtyLooks = 0;
        linearTouchChecks = 0;
        gridTouchChecks = 0;
    }
}
