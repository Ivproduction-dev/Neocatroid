package org.catrobat.catroid.paintroid.tools.effects

import androidx.annotation.Keep

@Keep
internal object NativeFilters {
    val available by lazy {
        try {
            System.loadLibrary("paint_filters")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    external fun blur(enter: IntArray, leave: IntArray, sums: IntArray, output: IntArray,
                      stride: Int, offset: Int, width: Int, radius: Int, startY: Int, rows: Int, height: Int)

    external fun previewBlur(pixels: IntArray, integral: IntArray, width: Int, height: Int, radius: Int, rebuild: Boolean)

    external fun filter(pixels: IntArray, start: Int, width: Int, height: Int, top: Int, rows: Int,
                        parameters: IntArray, tone: IntArray, shifts: IntArray, scratch: IntArray)
}
