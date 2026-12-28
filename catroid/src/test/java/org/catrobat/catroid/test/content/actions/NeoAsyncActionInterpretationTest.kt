/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2026 The Catrobat Team
 *
 * Licensed under the GNU Affero General Public License, version 3.
 */
package org.catrobat.catroid.test.content.actions

import android.app.Application
import com.badlogic.gdx.scenes.scene2d.Action
import com.badlogic.gdx.scenes.scene2d.actions.SequenceAction
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.content.actions.CreateVideoAction
import org.catrobat.catroid.content.actions.CreateSwitchAction
import org.catrobat.catroid.content.actions.QueryBaseAction
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.formulaeditor.UserVariable
import org.catrobat.catroid.stage.StageActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.spy
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyZeroInteractions
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.ref.WeakReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class NeoAsyncActionInterpretationTest {
    private val activity = mock(StageActivity::class.java)
    private val project = mock(Project::class.java)
    private val scope = Scope(project, Sprite("sprite"), null)
    private var previousActivity: WeakReference<StageActivity>? = null

    @Before
    fun setUp() {
        previousActivity = StageActivity.activeStageActivity
        StageActivity.activeStageActivity = WeakReference(activity)
    }

    @After
    fun tearDown() {
        StageActivity.activeStageActivity = previousActivity
    }

    @Test
    fun emptyQueryLimitFinishesWithoutEvaluatingOrDispatchingTheQuery() {
        val result = UserVariable("result", "previous result")
        val trailingParameter = mock(Formula::class.java)
        val action = QueryBaseAction().apply {
            scope = this@NeoAsyncActionInterpretationTest.scope
            base = Formula("")
            limit = Formula("")
            equalTo = trailingParameter
            variable = result
        }

        assertSequenceContinues(action)

        assertEquals("", result.value)
        verifyZeroInteractions(trailingParameter)
    }

    @Test
    fun invalidQueryLimitCanFinishAgainAfterRestartAndReset() {
        val invalidLimit = spy(Formula("not a limit"))
        val action = QueryBaseAction().apply {
            scope = this@NeoAsyncActionInterpretationTest.scope
            base = Formula("")
            limit = invalidLimit
        }

        assertTrue(action.act(0f))
        assertTrue(action.act(0f))
        action.restart()
        assertTrue(action.act(0f))
        action.reset()
        action.scope = scope
        action.base = Formula("")
        action.limit = invalidLimit
        assertTrue(action.act(0f))

        verify(invalidLimit, times(3)).interpretDouble(scope)
    }

    @Test
    fun emptyVideoPositionFinishesBeforeResolvingTheFileOrSchedulingUiWork() {
        val invalidPosition = spy(Formula(""))
        val action = videoAction().apply { posX = invalidPosition }

        assertSequenceContinues(action)

        verify(invalidPosition).interpretInteger(scope)
        verify(project, never()).getFile(anyString())
        verifyZeroInteractions(activity)
    }

    @Test
    fun emptyVideoToleranceFinishesBeforeResolvingTheFileOrSchedulingUiWork() {
        val invalidTolerance = spy(Formula(""))
        val action = videoAction().apply { keyTolerance = invalidTolerance }

        assertSequenceContinues(action)

        verify(invalidTolerance).interpretDouble(scope)
        verify(project, never()).getFile(anyString())
        verifyZeroInteractions(activity)
    }

    @Test
    fun invalidVideoParameterCanFinishAgainAfterRestartAndReset() {
        val invalidTolerance = spy(Formula(""))
        val action = videoAction().apply { keyTolerance = invalidTolerance }

        assertTrue(action.act(0f))
        assertTrue(action.act(0f))
        action.restart()
        assertTrue(action.act(0f))
        action.reset()
        assertTrue(action.act(0f))

        verify(invalidTolerance, times(3)).interpretDouble(scope)
        verifyZeroInteractions(activity)
    }

    @Test
    fun emptySwitchPositionFinishesWithoutSchedulingUiWork() {
        val action = CreateSwitchAction().apply {
            scope = this@NeoAsyncActionInterpretationTest.scope
            viewId = Formula("switch")
            x = Formula("")
        }

        assertSequenceContinues(action)

        verifyZeroInteractions(activity)
    }

    @Test
    fun invalidSwitchSizeFinishesAgainAfterRestart() {
        val action = CreateSwitchAction().apply {
            scope = this@NeoAsyncActionInterpretationTest.scope
            viewId = Formula("switch")
            width = Formula("wide")
        }

        assertTrue(action.act(0f))
        action.restart()
        assertSequenceContinues(action)

        verifyZeroInteractions(activity)
    }

    private fun videoAction() = CreateVideoAction().apply {
        scope = this@NeoAsyncActionInterpretationTest.scope
        name = Formula("video")
        file = Formula("clip.mp4")
    }

    private fun assertSequenceContinues(action: Action) {
        var continued = false
        val sequence = SequenceAction().apply {
            addAction(action)
            addAction(object : Action() {
                override fun act(delta: Float): Boolean {
                    continued = true
                    return true
                }
            })
        }

        sequence.act(0f)

        assertTrue(sequence.act(0f))
        assertTrue(continued)
        assertTrue(action.act(0f))
    }
}
