package org.catrobat.catroid.paintroid.colorpicker

import android.os.Build
import java.io.Serializable

const val COLOR_HISTORY_SIZE = 4

class ColorHistory : Serializable {
    private val colorHistory: ArrayList<Int> = arrayListOf()

    val colors: ArrayList<Int>
        get() = colorHistory

    fun addColor(color: Int) {
        if (colorHistory.lastOrNull() != color) {
            colorHistory.add(color)
        }

        if (colorHistory.size > COLOR_HISTORY_SIZE) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                colorHistory.removeFirst()
            } else {
                colorHistory.removeAt(0)
            }
        }
    }
}
