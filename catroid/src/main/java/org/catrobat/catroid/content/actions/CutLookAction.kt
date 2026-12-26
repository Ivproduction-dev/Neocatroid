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

import android.widget.Toast
import android.content.Context
import com.badlogic.gdx.scenes.scene2d.actions.TemporalAction
import android.app.Activity
import android.graphics.Bitmap
import org.catrobat.catroid.stage.StageActivity
import org.catrobat.catroid.stage.StageActivity.IntentListener
import android.util.Log
import com.badlogic.gdx.math.Vector2
import org.catrobat.catroid.CatroidApplication
import org.catrobat.catroid.R
import org.catrobat.catroid.common.LookData

import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.utils.ErrorLog
import org.catrobat.catroid.utils.GlobalShaderManager
import java.io.File
import java.io.FileOutputStream
import java.util.ArrayList

class CutLookAction() : TemporalAction() {
    var scope: Scope? = null
    var x1: Formula? = null
    var y1: Formula? = null
    var x2: Formula? = null
    var y2: Formula? = null

    override fun update(percent: Float) {
        val x1_i: Int = x1?.interpretInteger(scope) ?: 0
        val y1_i: Int = y1?.interpretInteger(scope) ?: 0
        val x2_i: Int = x2?.interpretInteger(scope) ?: 0
        val y2_i: Int = y2?.interpretInteger(scope) ?: 0
        val look = scope?.sprite?.look?.lookData ?: return
        if (look.file == null) return
        val cropX = minOf(x1_i, x2_i)
        val cropY = minOf(y1_i, y2_i)
        val right = maxOf(x1_i, x2_i)
        val bottom = maxOf(y1_i, y2_i)
        if (cropX < 0 || cropY < 0 || right == cropX || bottom == cropY) return
        val size = look.measure
        if (right > size[0] || bottom > size[1]) return

        try {
            val original = look.decodeBitmap() ?: return
            val tempFile = try {
                val cropped = Bitmap.createBitmap(original, cropX, cropY, right - cropX, bottom - cropY)
                try {
                    val file = File.createTempFile("cropped_look_", ".png", CatroidApplication.getAppContext()?.cacheDir)
                    FileOutputStream(file).use { out ->
                        if (!cropped.compress(Bitmap.CompressFormat.PNG, 100, out)) return
                    }
                    file
                } finally {
                    if (cropped !== original) cropped.recycle()
                }
            } finally {
                original.recycle()
            }
            setLook(createlook(tempFile))
        } catch (e: Exception) {
            ErrorLog.log(e.message)
        }
    }

    fun createlook(file: File): LookData {
        LookData(file.name, file).apply {
            collisionInformation.calculate()
            return this
        }
    }

    fun setLook(look: LookData) {
        look?.apply {
            updateLookListIndex()
            scope?.sprite?.look?.lookData = this
            collisionInformation?.collisionPolygonCalculationThread?.join()
            isWebRequest = false
        }
    }

    private fun updateLookListIndex() {
        val currentLook = scope?.sprite?.look
        if (!(currentLook != null && currentLook.lookListIndexBeforeLookRequest > -1)) {
            scope?.sprite?.look?.lookListIndexBeforeLookRequest =
                scope?.sprite?.lookList?.indexOf(scope?.sprite?.look?.lookData) ?: -1
        }
    }
}
