package org.catrobat.catroid.utils;

import android.util.Log;
import org.catrobat.catroid.BuildConfig;
import org.catrobat.catroid.content.Script;
import java.util.concurrent.atomic.AtomicLong;

public class PerformanceTracker {
    public static volatile boolean enabled = BuildConfig.DEBUG;

    private static long totalPhysicsTime;
    private static long totalLogicTime;
    private static long totalPostLogicTime;
    private static long totalOtherTime;
    private static long totalFrameTime;
    private static long totalSwapWaitTime;
    private static long totalSteps;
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
        totalSteps += steps;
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

        double avgPhysics = (totalPhysicsTime / (double) f) / 1_000_000.0;
        double avgLogic = (totalLogicTime / (double) f) / 1_000_000.0;
        double avgPostLogic = (totalPostLogicTime / (double) f) / 1_000_000.0;
        double avgOther = (totalOtherTime / (double) f) / 1_000_000.0;
        double avgFrame = (totalFrameTime / (double) f) / 1_000_000.0;
        double avgSwapWait = (totalSwapWaitTime / (double) f) / 1_000_000.0;
        double avgSteps = totalSteps / (double) f;
        double avgDirty = dirtyLooks / (double) f;
        double avgBlock = (totalBlockTimeNs / (double) f) / 1_000_000.0;
        long avgThreads = activeThreads / f;
        double perSecond = 1000.0 / elapsedMs;

        StringBuilder builder = new StringBuilder(384);
        builder.append("FPS: ");
        appendFixed(builder, f * perSecond, 10L);
        builder.append(" | Frame: ");
        appendFixed(builder, avgFrame, 100L);
        builder.append("ms | SwapWait: ");
        appendFixed(builder, avgSwapWait, 100L);
        builder.append("ms | StepsAvg: ");
        appendFixed(builder, avgSteps, 100L);
        builder.append(" | ThreadsAvg: ").append(avgThreads);
        builder.append(" | Logic: ");
        appendFixed(builder, avgLogic, 100L);
        builder.append("ms (TopSeqEst: ");
        appendFixed(builder, avgBlock, 100L);
        builder.append("ms) | PostLogic: ");
        appendFixed(builder, avgPostLogic, 100L);
        builder.append("ms | Other: ");
        appendFixed(builder, avgOther, 100L);
        builder.append("ms | Physics: ");
        appendFixed(builder, avgPhysics, 100L);
        builder.append("ms | Formulas/s: ").append(Math.round(formulaEvaluations.get() * perSecond));
        builder.append(" | SeqActsEst/s: ").append(Math.round(blocksExecuted * perSecond));
        builder.append(" | BatchFlushes/s: ").append(Math.round(batchFlushes * perSecond));
        builder.append(" | Draw/s: ").append(Math.round(drawCalls * perSecond));
        builder.append(" | Culled/s: ").append(Math.round(culledDraws * perSecond));
        builder.append(" | Crop/s: ").append(Math.round(cropDraws * perSecond));
        builder.append(" | Spans/s: ").append(Math.round(spanDraws * perSecond));
        builder.append(" | FullQuad/s: ").append(Math.round(fullQuadDraws * perSecond));
        builder.append(" | GridRebuilds/s: ").append(Math.round(gridRebuilds * perSecond));
        builder.append(" | DirtyAvg: ");
        appendFixed(builder, avgDirty, 10L);
        builder.append(" | TouchLinear/s: ").append(Math.round(linearTouchChecks * perSecond));
        builder.append(" | TouchGrid/s: ").append(Math.round(gridTouchChecks * perSecond));
        Log.i("CAT_PROFILER", builder.toString());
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
        totalPhysicsTime = 0;
        totalLogicTime = 0;
        totalPostLogicTime = 0;
        totalOtherTime = 0;
        totalFrameTime = 0;
        totalSwapWaitTime = 0;
        totalSteps = 0;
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
        gridRebuilds = 0;
        dirtyLooks = 0;
        linearTouchChecks = 0;
        gridTouchChecks = 0;
    }
}
