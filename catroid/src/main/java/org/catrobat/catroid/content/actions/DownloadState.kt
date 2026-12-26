/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2024 The Catrobat Team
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

package org.catrobat.catroid.content.actions

import kotlinx.coroutines.Job

object DownloadState {
    @Volatile
    var lastStatusCode: Int = 0
    @Volatile
    var progress: Int = -1

    private val downloads = linkedSetOf<Job>()

    @Synchronized
    internal fun track(job: Job) {
        downloads.add(job)
        progress = 0
        job.invokeOnCompletion {
            synchronized(this) {
                downloads.remove(job)
                if (downloads.isEmpty()) progress = -1
            }
        }
    }

    @Synchronized
    internal fun report(job: Job, status: Int, percent: Int) {
        if (!job.isActive || downloads.lastOrNull() !== job) return
        lastStatusCode = status
        progress = percent
    }

    internal fun cancel() {
        val active = synchronized(this) { downloads.toList() }
        active.forEach { it.cancel() }
    }
}
