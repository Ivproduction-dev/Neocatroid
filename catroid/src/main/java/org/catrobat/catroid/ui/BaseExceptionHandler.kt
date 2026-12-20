/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2022 The Catrobat Team
 * (<http://developer.catrobat.org/credits>)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * An additional term exception under section 7 of the GNU Affero
 * General Public License, version 3, is available at
 * http://developer.catrobat.org/license_additional_term
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.catrobat.catroid.ui

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Process
import android.preference.PreferenceManager
import android.util.Log
import kotlin.system.exitProcess
import java.io.File

private const val EXIT_CODE = 10

open class BaseExceptionHandler(context: Context) : Thread.UncaughtExceptionHandler {

    private val preferences: SharedPreferences = PreferenceManager.getDefaultSharedPreferences(context)
    private val appContext: Context = context.applicationContext

    override fun uncaughtException(thread: Thread, exception: Throwable) {
        Log.e(TAG, "uncaughtException: ", exception)

        val lastCrashFile = File(appContext.cacheDir, LAST_CRASH_LOG_FILE)
        var reportFile: File? = null
        var lastCrashWritten = false

        try {
            val minimalReport = CrashReporter.buildMinimalReport(thread, exception)
            reportFile = CrashReporter.saveReport(appContext, minimalReport)
            lastCrashWritten = writeLastCrashLog(lastCrashFile, minimalReport)
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to save minimal crash info", e)
        }

        try {
            preferences.edit()
                .putBoolean(RECOVERED_FROM_CRASH, true)
                .apply()
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to persist crash recovery flag", e)
        }

        try {
            val logcat = CrashReporter.collectLogcat()
            val report = CrashReporter.buildReport(appContext, thread, exception, logcat)
            val savedReportFile = reportFile
            if (savedReportFile != null) {
                savedReportFile.writeText(report)
            } else {
                reportFile = CrashReporter.saveReport(appContext, report)
            }
            lastCrashWritten = writeLastCrashLog(lastCrashFile, report) || lastCrashWritten
            val fileForSync = reportFile
            if (fileForSync != null) {
                try {
                    CrashReporter.sendToFirestoreSync(appContext, fileForSync, 4000)
                } catch (e: Throwable) {
                    Log.w(TAG, "sync send failed", e)
                }
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to build full crash report, keeping minimal report", e)
        }

        launchCrashActivity(reportFile ?: lastCrashFile.takeIf { lastCrashWritten })
    }

    private fun writeLastCrashLog(file: File, report: String): Boolean {
        return try {
            file.writeText(report)
            true
        } catch (e: Exception) {
            Log.e(TAG, "failed to write last_crash_log.txt", e)
            false
        }
    }

    private fun launchCrashActivity(reportFile: File?) {
        try {
            val intent = Intent(appContext, CrashActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            if (reportFile != null) {
                intent.putExtra(CrashActivity.EXTRA_REPORT_PATH, reportFile.absolutePath)
            }
            appContext.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch CrashActivity", e)
            exit()
        }
    }

    protected fun exit() {
        Process.killProcess(Process.myPid())
        exitProcess(EXIT_CODE)
    }

    companion object {
        private val TAG = BaseExceptionHandler::class.java.simpleName
        const val LAST_CRASH_LOG_FILE = "last_crash_log.txt"
    }
}