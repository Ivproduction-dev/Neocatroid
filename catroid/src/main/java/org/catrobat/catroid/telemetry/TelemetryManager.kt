package org.catrobat.catroid.telemetry

import android.app.ActivityManager
import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import org.catrobat.catroid.BuildConfig
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

object TelemetryManager {

    private const val TAG = "TelemetryManager"
    private const val PREFS_NAME = "telemetry_prefs"
    private const val KEY_INSTALL_UUID = "telemetry_id"
    private const val COLLECTION_NAME = "telemetry"
    private const val TELEMETRY_APP_NAME = "telemetry"

    private const val FIREBASE_APPLICATION_ID = "1:910379908682:android:27ae2aa6d6fa5f2a2270b3"
    private const val FIREBASE_API_KEY = "AIzaSyCtR88-Jlj-7Vm63g6dBA7lmgp3xmmudZY"
    private const val FIREBASE_PROJECT_ID = "privacy-neocatroid"
    private const val FIREBASE_GCM_SENDER_ID = "910379908682"

    private val sessionId = UUID.randomUUID().toString()
    private var launchStartElapsedMs = 0L
    private val sentForProcess = AtomicBoolean(false)

    @JvmStatic
    fun recordLaunchStart() {
        launchStartElapsedMs = SystemClock.elapsedRealtime()
    }

    @JvmStatic
    fun onLaunchCompleted(context: Context) {
        if (!sentForProcess.compareAndSet(false, true)) {
            return
        }
        val launchDurationMs = if (launchStartElapsedMs > 0L) {
            SystemClock.elapsedRealtime() - launchStartElapsedMs
        } else {
            0L
        }
        sendTelemetry(context, launchDurationMs)
    }

    fun sessionId(): String = sessionId

    fun installId(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_INSTALL_UUID, null)
        if (!existing.isNullOrEmpty()) {
            return existing
        }
        val newUuid = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_INSTALL_UUID, newUuid).apply()
        return newUuid
    }

    internal fun deviceName(): String {
        val manufacturer = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        val combined = listOf(manufacturer, model).filter { it.isNotEmpty() }.joinToString(" ")
        return combined.ifBlank { model.ifBlank { "unknown" } }.replace('/', '_')
    }

    internal fun deviceKey(context: Context): String {
        val safe = deviceName()
            .replace(Regex("[^\\p{L}\\p{N} ._-]"), "_")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(48)
            .ifBlank { "device" }
        return "$safe-${installId(context).take(8)}"
    }

    internal fun cpuName(): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manufacturer = Build.SOC_MANUFACTURER.orEmpty()
            val model = Build.SOC_MODEL.orEmpty()
            listOf(manufacturer, model)
                .filter { it.isNotBlank() }
                .joinToString(" ")
        } else {
            Build.HARDWARE.orEmpty()
        }
    }

    internal fun screenResolution(context: Context): String {
        @Suppress("DEPRECATION")
        return try {
            val metrics = DisplayMetrics()
            val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bounds = windowManager.maximumWindowMetrics.bounds
                "${bounds.width()}x${bounds.height()}"
            } else {
                windowManager.defaultDisplay.getRealMetrics(metrics)
                "${metrics.widthPixels}x${metrics.heightPixels}"
            }
        } catch (e: Exception) {
            ""
        }
    }

    internal fun isoTime(timeMs: Long): String {
        return SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US).format(Date(timeMs))
    }

    internal fun dateKeyOf(timeMs: Long): String {
        return LocalDate.ofInstant(java.time.Instant.ofEpochMilli(timeMs), ZoneId.systemDefault()).toString()
    }

    internal fun buildDeviceFields(context: Context): LinkedHashMap<String, Any> {
        val now = System.currentTimeMillis()
        val gpuInfo = gpuInfo()
        val displayMetrics = safeDisplayMetrics(context)
        return linkedMapOf(
            "install_id" to installId(context),
            "session_id" to sessionId,
            "timestamp_ms" to now,
            "time_iso" to isoTime(now),
            "date" to dateKeyOf(now),
            "timezone" to TimeZone.getDefault().id,
            "locale" to Locale.getDefault().toLanguageTag(),
            "device_name" to deviceName(),
            "device_model" to Build.MODEL.orEmpty(),
            "manufacturer" to Build.MANUFACTURER.orEmpty(),
            "brand" to Build.BRAND.orEmpty(),
            "device" to Build.DEVICE.orEmpty(),
            "board" to Build.BOARD.orEmpty(),
            "hardware" to Build.HARDWARE.orEmpty(),
            "android_version" to Build.VERSION.RELEASE,
            "sdk_int" to Build.VERSION.SDK_INT,
            "cpu" to cpuName(),
            "abi" to Build.SUPPORTED_ABIS.joinToString(","),
            "screen" to screenResolution(context),
            "app_version" to BuildConfig.VERSION_NAME,
            "version_code" to BuildConfig.VERSION_CODE,
            "package_name" to BuildConfig.APPLICATION_ID,
            "flavor" to BuildConfig.FLAVOR,
            "build_type" to BuildConfig.BUILD_TYPE,
            "ram_total_mb" to safeLong { ramTotalMb(context) },
            "gpu_renderer" to gpuInfo.first,
            "gpu_vendor" to gpuInfo.second,
            "screen_density_dpi" to safeInt { displayMetrics?.densityDpi ?: -1 },
            "screen_density" to safeDouble { displayMetrics?.density?.toDouble() ?: -1.0 },
            "gms_available" to safeBoolean { isGmsAvailable(context) },
            "storage_free_mb" to safeLong { storageFreeMb() },
            "refresh_rate_hz" to safeDouble { refreshRateHz(context) }
        )
    }

    private fun safeLong(fallback: Long = -1L, block: () -> Long): Long {
        return try {
            block().takeIf { it >= 0L } ?: fallback
        } catch (t: Throwable) {
            fallback
        }
    }

    private fun safeInt(fallback: Int = -1, block: () -> Int): Int {
        return try {
            block().takeIf { it >= 0 } ?: fallback
        } catch (t: Throwable) {
            fallback
        }
    }

    private fun safeDouble(fallback: Double = -1.0, block: () -> Double): Double {
        return try {
            block().takeIf { it.isFinite() && it >= 0.0 } ?: fallback
        } catch (t: Throwable) {
            fallback
        }
    }

    private fun safeBoolean(block: () -> Boolean): Boolean {
        return try {
            block()
        } catch (t: Throwable) {
            false
        }
    }

    private fun safeString(block: () -> String?): String {
        return try {
            block()?.trim()?.takeIf { it.isNotEmpty() } ?: "unknown"
        } catch (t: Throwable) {
            "unknown"
        }
    }

    private fun safeDisplayMetrics(context: Context): DisplayMetrics? {
        return try {
            context.resources.displayMetrics
        } catch (t: Throwable) {
            null
        }
    }

    private fun ramTotalMb(context: Context): Long {
        return try {
            val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return -1L
            val memoryInfo = ActivityManager.MemoryInfo()
            activityManager.getMemoryInfo(memoryInfo)
            if (memoryInfo.totalMem <= 0L) -1L else memoryInfo.totalMem / (1024L * 1024L)
        } catch (t: Throwable) {
            -1L
        }
    }

    private fun isGmsAvailable(context: Context): Boolean {
        return try {
            GoogleApiAvailability.getInstance()
                .isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
        } catch (t: Throwable) {
            false
        }
    }

    private fun storageFreeMb(): Long {
        return try {
            val statFs = StatFs(Environment.getDataDirectory().absolutePath)
            statFs.availableBytes / (1024L * 1024L)
        } catch (t: Throwable) {
            -1L
        }
    }

    private fun refreshRateHz(context: Context): Double {
        return try {
            val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                ?: return -1.0
            @Suppress("DEPRECATION")
            val rate = windowManager.defaultDisplay.refreshRate
            if (rate.isFinite() && rate > 0f) rate.toDouble() else -1.0
        } catch (t: Throwable) {
            -1.0
        }
    }

    private fun gpuInfo(): Pair<String, String> {
        var display: EGLDisplay? = null
        var surface: EGLSurface? = null
        var context: EGLContext? = null
        var initialized = false
        var renderer = "unknown"
        var vendor = "unknown"
        try {
            val eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (eglDisplay == EGL14.EGL_NO_DISPLAY) {
                return Pair("unknown", "unknown")
            }
            display = eglDisplay
            val version = IntArray(2)
            if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) {
                return Pair("unknown", "unknown")
            }
            initialized = true
            EGL14.eglBindAPI(EGL14.EGL_OPENGL_ES_API)
            val configAttribs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            if (!EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0) ||
                numConfigs[0] <= 0
            ) {
                return Pair("unknown", "unknown")
            }
            val config = configs[0] ?: return Pair("unknown", "unknown")
            val surfaceAttribs = intArrayOf(
                EGL14.EGL_WIDTH, 1,
                EGL14.EGL_HEIGHT, 1,
                EGL14.EGL_NONE
            )
            surface = EGL14.eglCreatePbufferSurface(eglDisplay, config, surfaceAttribs, 0)
            if (surface == null || surface == EGL14.EGL_NO_SURFACE) {
                surface = null
                return Pair("unknown", "unknown")
            }
            val contextAttribs = intArrayOf(
                EGL14.EGL_CONTEXT_CLIENT_VERSION, 2,
                EGL14.EGL_NONE
            )
            context = EGL14.eglCreateContext(
                eglDisplay,
                config,
                EGL14.EGL_NO_CONTEXT,
                contextAttribs,
                0
            )
            if (context == null || context == EGL14.EGL_NO_CONTEXT) {
                context = null
                return Pair("unknown", "unknown")
            }
            if (!EGL14.eglMakeCurrent(eglDisplay, surface, surface, context)) {
                return Pair("unknown", "unknown")
            }
            renderer = safeString { GLES20.glGetString(GLES20.GL_RENDERER) }
            vendor = safeString { GLES20.glGetString(GLES20.GL_VENDOR) }
            return Pair(renderer, vendor)
        } catch (t: Throwable) {
            return Pair(renderer, vendor)
        } finally {
            if (initialized) {
                try {
                    val eglDisplay = display
                    if (eglDisplay != null && eglDisplay != EGL14.EGL_NO_DISPLAY) {
                        EGL14.eglMakeCurrent(
                            eglDisplay,
                            EGL14.EGL_NO_SURFACE,
                            EGL14.EGL_NO_SURFACE,
                            EGL14.EGL_NO_CONTEXT
                        )
                        context?.let { EGL14.eglDestroyContext(eglDisplay, it) }
                        surface?.let { EGL14.eglDestroySurface(eglDisplay, it) }
                        EGL14.eglTerminate(eglDisplay)
                    }
                } catch (t: Throwable) {
                }
            }
        }
    }

    private fun sendTelemetry(context: Context, launchDurationMs: Long) {
        try {
            val firestore = getTelemetryFirestore(context) ?: return
            val deviceKey = deviceKey(context)
            val date = dateKeyOf(System.currentTimeMillis())
            val data = buildDeviceFields(context)
            data["launch_duration"] = launchDurationMs
            data["last_seen"] = date
            firestore.collection(COLLECTION_NAME)
                .document(date)
                .collection(deviceKey)
                .document(sessionId)
                .set(data, SetOptions.merge())
                .addOnCompleteListener { task ->
                    if (!task.isSuccessful) {
                        Log.w(TAG, "telemetry send failed", task.exception)
                    }
                }
        } catch (e: Exception) {
            Log.w(TAG, "telemetry send failed", e)
        }
    }

    internal fun getTelemetryFirestore(context: Context): FirebaseFirestore? {
        return try {
            val app = getTelemetryApp(context) ?: return null
            FirebaseFirestore.getInstance(app)
        } catch (e: Exception) {
            Log.w(TAG, "telemetry firestore unavailable", e)
            null
        }
    }

    internal fun getTelemetryApp(context: Context): FirebaseApp? {
        return try {
            FirebaseApp.getApps(context).firstOrNull { it.name == TELEMETRY_APP_NAME }?.let { return it }
            val options = FirebaseOptions.Builder()
                .setApplicationId(FIREBASE_APPLICATION_ID)
                .setApiKey(FIREBASE_API_KEY)
                .setProjectId(FIREBASE_PROJECT_ID)
                .setGcmSenderId(FIREBASE_GCM_SENDER_ID)
                .build()
            FirebaseApp.initializeApp(context, options, TELEMETRY_APP_NAME)
        } catch (e: Exception) {
            Log.w(TAG, "telemetry firebase app init failed", e)
            null
        }
    }
}
