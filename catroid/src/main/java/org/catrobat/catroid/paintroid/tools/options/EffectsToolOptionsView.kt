package org.catrobat.catroid.paintroid.tools.options

import android.graphics.Bitmap
import org.catrobat.catroid.paintroid.tools.effects.EffectsState

interface EffectsToolOptionsView {
    fun setCallback(callback: Callback)
    fun setSource(bitmap: Bitmap)
    fun refresh(rebuildControls: Boolean)

    interface Callback {
        val state: EffectsState
        val comparing: Boolean
        fun update(next: EffectsState, rebuildControls: Boolean = true)
        fun showOriginal(show: Boolean)
        fun setAdjusting(adjusting: Boolean)
    }
}
