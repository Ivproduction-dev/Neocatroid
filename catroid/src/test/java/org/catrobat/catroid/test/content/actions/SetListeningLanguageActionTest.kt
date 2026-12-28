package org.catrobat.catroid.test.content.actions

import android.content.Context
import org.catrobat.catroid.content.actions.SetListeningLanguageAction
import org.catrobat.catroid.formulaeditor.SensorHandler
import org.catrobat.catroid.stage.SpeechRecognitionHolderFactory
import org.catrobat.catroid.stage.SpeechRecognitionHolderInterface
import org.catrobat.catroid.utils.MobileServiceAvailability
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`

class SetListeningLanguageActionTest {
    private val recognizer = mock(SpeechRecognitionHolderInterface::class.java)
    private var previousLanguage: String? = null

    @Before
    fun setUp() {
        previousLanguage = SensorHandler.getListeningLanguageSensor()
        val availability = mock(MobileServiceAvailability::class.java)
        val context = mock(Context::class.java)
        `when`(availability.isGmsAvailable(context)).thenReturn(true)
        val factory = SpeechRecognitionHolderFactory(recognizer, recognizer, availability)
        factory.isRecognitionAvailable(context)
        startKoin { modules(module { single { factory } }) }
    }

    @After
    fun tearDown() {
        SensorHandler.setListeningLanguageSensor(previousLanguage)
        stopKoin()
    }

    @Test
    fun missingLanguageCompletesWithoutChangingRecognizer() {
        val action = SetListeningLanguageAction()

        assertTrue(action.act(0f))

        verifyNoInteractions(recognizer)
        assertEquals(previousLanguage, SensorHandler.getListeningLanguageSensor())
    }

    @Test
    fun restartingActionAppliesLanguageAgain() {
        val action = SetListeningLanguageAction()
        action.listeningLanguageTag = "en-US"
        action.act(0f)
        SensorHandler.setListeningLanguageSensor("de-DE")
        action.restart()

        assertTrue(action.act(0f))

        assertEquals("en-US", SensorHandler.getListeningLanguageSensor())
        verify(recognizer, times(2)).forceSetLanguage()
    }

    @Test
    fun blankLanguageCompletesWithoutChangingRecognizer() {
        val action = SetListeningLanguageAction()
        action.listeningLanguageTag = " "

        assertTrue(action.act(0f))

        verifyNoInteractions(recognizer)
    }
}
