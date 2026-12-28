package org.catrobat.catroid.test.content.actions

import android.app.Application
import android.content.Intent
import android.os.Handler
import android.os.FileUriExposedException
import android.os.Looper
import android.os.Message
import okhttp3.Response
import org.catrobat.catroid.TrustedDomainManager
import org.catrobat.catroid.common.Constants
import org.catrobat.catroid.content.actions.OpenUrlAction
import org.catrobat.catroid.content.actions.WebAction
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.stage.StageActivity
import org.catrobat.catroid.test.utils.Reflection.getPrivateField
import org.catrobat.catroid.test.utils.Reflection.setPrivateField
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doThrow
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.lang.ref.WeakReference
import java.util.regex.Pattern

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class OpenUrlActionCompatibilityTest {
    private val activity = mock(StageActivity::class.java)
    private val messages = mutableListOf<Message>()
    private var previousActivity: WeakReference<StageActivity>? = null
    private var previousHandler: Handler? = null
    private var previousTrust: Pattern? = null
    private var previousUserTrust: Pattern? = null

    @Before
    fun setUp() {
        previousActivity = StageActivity.activeStageActivity
        previousHandler = StageActivity.messageHandler
        previousTrust = getPrivateField(TrustedDomainManager::class.java, "trustListPattern") as Pattern?
        previousUserTrust = TrustedDomainManager.userTrustListPattern
        setPrivateField(TrustedDomainManager::class.java, "trustListPattern", Pattern.compile("(?!)"))
        TrustedDomainManager.userTrustListPattern = Pattern.compile("(?!)")
        StageActivity.activeStageActivity = WeakReference(activity)
        StageActivity.messageHandler = Handler(Looper.getMainLooper()) {
            messages.add(Message.obtain(it))
            true
        }
    }

    @After
    fun tearDown() {
        StageActivity.activeStageActivity = previousActivity
        StageActivity.messageHandler = previousHandler
        setPrivateField(TrustedDomainManager::class.java, "trustListPattern", previousTrust)
        TrustedDomainManager.userTrustListPattern = previousUserTrust
    }

    @Test
    fun applicationLinkWaitsForPermissionDialog() {
        val action = OpenUrlAction().apply { formula = Formula("sms:123") }

        assertFalse(action.act(0f))
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(StageActivity.SHOW_DIALOG, messages.single().what)
        assertSame(action, (messages.single().obj as List<*>)[1])
        verify(activity, never()).startActivity(any(Intent::class.java))
    }

    @Test
    fun grantedApplicationLinksPreserveSchemeAndDoNotNeedHttp() {
        for (link in listOf("mailto:user@catrobat.org", "sms:123", "whatsapp://send?text=hello",
            "viber://chat", "spotify:track:123")) {
            val action = OpenUrlAction().apply {
                formula = Formula(link)
                grantPermission()
            }

            assertTrue(action.act(0f))

            assertEquals(link, action.url)
        }
        val intents = ArgumentCaptor.forClass(Intent::class.java)
        verify(activity, org.mockito.Mockito.times(5)).startActivity(intents.capture())
        assertEquals("mailto:user@catrobat.org", intents.allValues.first().dataString)
    }

    @Test
    fun deniedLinkDoesNotLaunchActivity() {
        val action = OpenUrlAction().apply {
            formula = Formula("sms:123")
            denyPermission()
        }

        assertTrue(action.act(0f))

        verify(activity, never()).startActivity(any(Intent::class.java))
    }

    @Test
    fun cancelledHttpPermissionDoesNotAuthorizeAnotherApplicationLink() {
        val action = OpenUrlAction().apply {
            formula = Formula("https://catrobat.org/")
            url = "https://catrobat.org/"
            requestStatus = WebAction.RequestStatus.WAITING
            grantPermission()
        }
        action.onCancelledCall()
        action.formula = Formula("sms:123")

        assertFalse(action.act(0f))
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("sms:123", action.url)
        assertEquals(StageActivity.SHOW_DIALOG, messages.single().what)
        verify(activity, never()).startActivity(any(Intent::class.java))
    }

    @Test
    fun fileUriPlatformRejectionCompletesAction() {
        doThrow(FileUriExposedException("File URI cannot leave this process"))
            .`when`(activity).startActivity(any(Intent::class.java))
        val action = OpenUrlAction().apply {
            formula = Formula("file:///sdcard/Download/score.txt")
            grantPermission()
        }

        assertTrue(action.act(0f))

        verify(activity).startActivity(any(Intent::class.java))
    }

    @Test
    fun websiteWithoutSchemeStillGetsHttpsIncludingPort() {
        val action = OpenUrlAction().apply {
            formula = Formula("localhost:8080/path")
            denyPermission()
        }

        action.act(0f)

        assertEquals("https://localhost:8080/path", action.url)
    }

    @Test
    fun missingDialogHandlerDoesNotBypassPermission() {
        StageActivity.messageHandler = null
        val action = OpenUrlAction().apply { formula = Formula("sms:123") }

        assertTrue(action.act(0f))

        verify(activity, never()).startActivity(any(Intent::class.java))
    }

    @Test
    fun missingDialogHandlerDoesNotStartWebRequest() {
        StageActivity.messageHandler = null
        val errors = mutableListOf<String>()
        val action = object : WebAction() {
            override fun handleResponse() = Unit
            override fun handleError(error: String) { errors.add(error) }
        }.apply { formula = Formula("https://catrobat.org/") }

        assertTrue(action.act(0f))

        assertEquals(listOf(Constants.ERROR_AUTHENTICATION_REQUIRED.toString()), errors)
        assertEquals(WebAction.RequestStatus.NOT_SENT, action.requestStatus)
    }

    @Test
    fun successfulHttpResponseClosesBeforeCompletionIsPublished() {
        val action = OpenUrlAction()
        val response = mock(Response::class.java)
        doAnswer {
            assertEquals(WebAction.RequestStatus.NOT_SENT, action.requestStatus)
            null
        }.`when`(response).close()

        action.onRequestSuccess(response)

        verify(response).close()
        assertEquals(WebAction.RequestStatus.FINISHED, action.requestStatus)
    }
}
