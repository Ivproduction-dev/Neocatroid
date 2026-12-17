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
    private static long frames;

    public static final AtomicLong formulaEvaluations = new AtomicLong(0);
    public static long blocksExecuted;

    public static long activeThreads;
    public static long totalBlockTimeNs;

    public static int batchFlushes;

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
        frameSequence++;
        if (!enabled) {
            return;
        }
        totalPhysicsTime += physicsNs;
        totalLogicTime += logicNs;
        totalPostLogicTime += postLogicNs;
        totalOtherTime += otherNs;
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
        double avgBlock = (totalBlockTimeNs / (double) f) / 1_000_000.0;
        long avgThreads = activeThreads / f;
        double perSecond = 1000.0 / elapsedMs;

        StringBuilder builder = new StringBuilder(192);
        builder.append("FPS: ");
        appendFixed(builder, f * perSecond, 10L);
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
        frames = 0;
        formulaEvaluations.set(0);
        blocksExecuted = 0;
        activeThreads = 0;
        totalBlockTimeNs = 0;
        batchFlushes = 0;
    }
}
