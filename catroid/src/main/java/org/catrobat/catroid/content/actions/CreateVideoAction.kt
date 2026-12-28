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

import android.util.Log
import com.badlogic.gdx.scenes.scene2d.Action
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.formulaeditor.InterpretationException
import org.catrobat.catroid.stage.StageActivity
import java.io.File

class CreateVideoAction() : Action() {
    var scope: Scope? = null
    var name: Formula? = null
    var file: Formula? = null
    var posX: Formula? = null
    var posY: Formula? = null
    var width: Formula? = null
    var height: Formula? = null
    var loop: Formula? = null
    var controls: Formula? = null
    var layer: Formula? = null
    var keyColor: Formula? = null
    var keyTolerance: Formula? = null

    private var started = false
    @Volatile private var finished = false
    @Volatile private var generation = 0

    override fun act(delta: Float): Boolean {
        if (!started) {
            started = true
            try {
                runCreate(generation)
            } catch (exception: InterpretationException) {
                Log.e("VideoPlayerAction", "Could not interpret video parameters", exception)
                finished = true
            }
        }
        return finished
    }

    override fun restart() {
        super.restart()
        generation++
        started = false
        finished = false
    }

    override fun reset() {
        super.reset()
        generation++
        started = false
        finished = false
    }

    private fun runCreate(gen: Int) {
        if (scope == null) {
            Log.d("VideoPlayerAction", "scope is null")
            finished = true
            return
        }
        val activity: StageActivity? = StageActivity.activeStageActivity.get();
        if (activity == null) {
            Log.d("VideoPlayerAction", "activity is null")
            finished = true
            return
        }

        val nameT = name?.interpretString(scope) ?: ""
        val fileT = file?.interpretString(scope) ?: ""
        val loopT = loop?.interpretBoolean(scope) ?: false
        val controlsT = controls?.interpretBoolean(scope) ?: false
        val layerT = layer?.interpretInteger(scope) ?: 2
        val posXT = posX?.interpretInteger(scope) ?: 0
        val posYT = posY?.interpretInteger(scope) ?: 0
        val widthT = width?.interpretInteger(scope) ?: 0
        val heightT = height?.interpretInteger(scope) ?: 0
        val keyColorT = keyColor?.interpretInteger(scope) ?: 0x00FF00
        val keyToleranceT = keyTolerance?.interpretDouble(scope)?.toFloat() ?: 0f

        val projFile: File? = scope?.project?.getFile(fileT)
        if (projFile == null) {
            Log.d("VideoPlayerAction", "project file is null")
            finished = true
            return
        }

        activity.runOnUiThread {
            try {
                activity.createVideoPlayer(
                    nameT,
                    projFile.absolutePath,
                    posXT, posYT, widthT, heightT,
                    controlsT, loopT, true, layerT, keyColorT, keyToleranceT
                )
            } finally {
                if (gen == generation) finished = true
            }
        }
    }
}
