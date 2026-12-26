package org.catrobat.catroid.ui.animation

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.TimeInterpolator
import android.graphics.PointF
import android.util.Property
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import java.util.WeakHashMap
import kotlin.math.min

class DeckShuffleAnimator(private val container: ViewGroup) {

    private var generation = 0
    private var motion = EditorMotion.from(container.context)
    private var running: AnimatorSet? = null
    private val savedAlphas = WeakHashMap<View, Float>()

    fun animateOut(anchor: PointF, onFinished: () -> Unit) {
        cancel()
        motion = EditorMotion.from(container.context)
        val cards = attachedCards()
        if (cards.isEmpty() || motion == EditorMotion.OFF) {
            onFinished()
            return
        }
        val token = generation
        val stackX = container.width / 2f
        val stackY = container.height * 0.42f
        val gatherInterpolator = DecelerateInterpolator(1.6f)
        val flyInterpolator = AccelerateInterpolator(1.8f)

        val cardSets = cards.mapIndexed { index, card ->
            val floorAlpha = card.alpha
            savedAlphas[card] = floorAlpha
            val cardX = card.left + card.width / 2f
            val cardY = card.top + card.height / 2f
            val stackDx = stackX - cardX
            val stackDy = stackY - cardY
            val flyDx = anchor.x - cardX
            val flyDy = anchor.y - cardY
            val stackRotation = ((index % 3) - 1) * 4.5f

            val gather = AnimatorSet().apply {
                playTogether(
                    property(card, View.TRANSLATION_X, 0f, stackDx, GATHER_MS, gatherInterpolator),
                    property(card, View.TRANSLATION_Y, 0f, stackDy, GATHER_MS, gatherInterpolator),
                    property(card, View.ROTATION, 0f, stackRotation, GATHER_MS, gatherInterpolator),
                    property(card, View.SCALE_X, 1f, STACK_SCALE, GATHER_MS, gatherInterpolator),
                    property(card, View.SCALE_Y, 1f, STACK_SCALE, GATHER_MS, gatherInterpolator)
                )
            }
            val fly = AnimatorSet().apply {
                playTogether(
                    property(card, View.TRANSLATION_X, stackDx, flyDx, FLY_MS, flyInterpolator),
                    property(card, View.TRANSLATION_Y, stackDy, flyDy, FLY_MS, flyInterpolator),
                    property(card, View.ROTATION, stackRotation, stackRotation + 34f, FLY_MS, flyInterpolator),
                    property(card, View.SCALE_X, STACK_SCALE, FLY_SCALE, FLY_MS, flyInterpolator),
                    property(card, View.SCALE_Y, STACK_SCALE, FLY_SCALE, FLY_MS, flyInterpolator),
                    property(card, View.ALPHA, floorAlpha, 0f, FLY_MS, flyInterpolator)
                )
            }
            AnimatorSet().apply {
                startDelay = motion.duration(min(index, 5) * 16L)
                play(gather).before(fly)
            }
        }

        val all = AnimatorSet().apply {
            playTogether(*cardSets.toTypedArray())
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (token != generation) return
                    running = null
                    container.visibility = View.INVISIBLE
                    cards.forEach { resetCard(it) }
                    onFinished()
                }
            })
        }
        running = all
        all.start()
    }

    fun animateIn(anchor: PointF, onFinished: () -> Unit) {
        cancel()
        motion = EditorMotion.from(container.context)
        container.visibility = View.VISIBLE
        val cards = attachedCards()
        if (cards.isEmpty() || motion == EditorMotion.OFF) {
            onFinished()
            return
        }
        val token = generation
        val count = cards.size
        val enterInterpolator = OvershootInterpolator(1.08f)

        val cardSets = cards.mapIndexed { index, card ->
            val targetAlpha = card.alpha
            savedAlphas[card] = targetAlpha
            val cardX = card.left + card.width / 2f
            val cardY = card.top + card.height / 2f
            val startDx = anchor.x - cardX
            val startDy = anchor.y - cardY
            val spread = if (count <= 1) 0f else (index / (count - 1f)) * 2f - 1f
            val startRotation = spread * 18f
            card.translationX = startDx
            card.translationY = startDy
            card.rotation = startRotation
            card.scaleX = FAN_SCALE
            card.scaleY = FAN_SCALE
            card.alpha = 0f

            AnimatorSet().apply {
                startDelay = motion.duration(min(index, 6) * 20L)
                playTogether(
                    property(card, View.TRANSLATION_X, startDx, 0f, ENTER_MS, enterInterpolator),
                    property(card, View.TRANSLATION_Y, startDy, 0f, ENTER_MS, enterInterpolator),
                    property(card, View.ROTATION, startRotation, 0f, ENTER_MS, enterInterpolator),
                    property(card, View.SCALE_X, FAN_SCALE, 1f, ENTER_MS, enterInterpolator),
                    property(card, View.SCALE_Y, FAN_SCALE, 1f, ENTER_MS, enterInterpolator),
                    property(card, View.ALPHA, 0f, targetAlpha, ENTER_MS, enterInterpolator)
                )
            }
        }

        val all = AnimatorSet().apply {
            playTogether(*cardSets.toTypedArray())
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (token != generation) return
                    running = null
                    cards.forEach { resetCard(it) }
                    onFinished()
                }
            })
        }
        running = all
        all.start()
    }

    fun cancel() {
        generation++
        running?.cancel()
        running = null
        container.visibility = View.VISIBLE
        savedAlphas.keys.toList().forEach { resetCard(it) }
    }

    private fun property(
        card: View,
        name: Property<View, Float>,
        from: Float,
        to: Float,
        durationMs: Long,
        interpolation: TimeInterpolator
    ): ObjectAnimator = ObjectAnimator.ofFloat(card, name, from, to).apply {
        duration = motion.duration(durationMs)
        interpolator = interpolation
    }

    private fun attachedCards(): List<View> =
        (0 until container.childCount).map { container.getChildAt(it) }

    private fun resetCard(card: View) {
        val alpha = savedAlphas.remove(card) ?: return
        card.translationX = 0f
        card.translationY = 0f
        card.rotation = 0f
        card.scaleX = 1f
        card.scaleY = 1f
        card.alpha = alpha
    }

    companion object {
        private const val GATHER_MS = 150L
        private const val FLY_MS = 150L
        private const val ENTER_MS = 250L
        private const val STACK_SCALE = 0.74f
        private const val FLY_SCALE = 0.14f
        private const val FAN_SCALE = 0.38f
    }
}
