/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2022 The Catrobat Team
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
package org.catrobat.catroid.test.web

import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.catrobat.catroid.common.Constants.ERROR_BAD_REQUEST
import org.catrobat.catroid.web.WebConnection
import org.catrobat.catroid.web.WebConnection.WebRequestListener
import org.junit.Before
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyString
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.powermock.api.mockito.PowerMockito.doNothing
import org.powermock.api.mockito.PowerMockito.doReturn
import org.powermock.api.mockito.PowerMockito.mock

@RunWith(JUnit4::class)
class WebConnectionTest {
    private lateinit var listener: WebRequestListener
    private lateinit var okHttpClient: OkHttpClient

    companion object {
        private const val BASE_URL_TEST_HTTPS = "https://catroid-test.catrob.at/pocketcode/"
    }

    @Before
    fun setUp() {
        listener = mock(WebRequestListener::class.java)
        okHttpClient = mock(OkHttpClient::class.java)
        doNothing().`when`(listener).onRequestError(anyString())
    }

    @Test
    fun testSendRequestWithIncompleteURL() {
        WebConnection(mock(OkHttpClient::class.java), listener, "https/").sendWebRequest()
        verify(listener, times(1)).onRequestError(ERROR_BAD_REQUEST.toString())
    }

    @Test
    fun testSendRequestWithMalformedUrl() {
        WebConnection(okHttpClient, listener, "test").sendWebRequest()
        verify(listener, times(1)).onRequestError(ERROR_BAD_REQUEST.toString())
    }

    @Test
    fun testSendRequest() {
        val call = mock(Call::class.java)
        doReturn(call).`when`(okHttpClient).newCall(any(Request::class.java))

        WebConnection(okHttpClient, listener, BASE_URL_TEST_HTTPS).sendWebRequest()
        verify(call, times(1)).enqueue(any())
    }

    @Test
    fun unsuccessfulResponseClosesBeforePublishingTheError() {
        val call = mock(Call::class.java)
        val response = mock(Response::class.java)
        val callback = ArgumentCaptor.forClass(Callback::class.java)
        var closed = false
        doReturn(call).`when`(okHttpClient).newCall(any(Request::class.java))
        doReturn(false).`when`(response).isSuccessful
        doReturn(404).`when`(response).code
        doAnswer { closed = true; null }.`when`(response).close()
        doAnswer { assertTrue(closed); null }.`when`(listener).onRequestError("404")
        WebConnection(okHttpClient, listener, BASE_URL_TEST_HTTPS).sendWebRequest()
        verify(call).enqueue(callback.capture())

        callback.value.onResponse(call, response)

        verify(response).close()
        verify(listener).onRequestError("404")
    }
}
