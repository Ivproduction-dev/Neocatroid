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

package org.catrobat.catroid.content.actions

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.FileUriExposedException
import android.util.Log
import okhttp3.Response
import org.catrobat.catroid.stage.StageActivity

class OpenUrlAction : WebAction() {
    var response: String? = null

    override fun normalizeUrl(interpreted: String): String {
        val hostWithPort = Regex("(?i)^(?:localhost|[^/?#:]+\\.[^/?#:]+):\\d+(?:[/?#].*)?$")
        return if (Uri.parse(interpreted).scheme != null && !hostWithPort.matches(interpreted)) {
            interpreted
        } else super.normalizeUrl(interpreted)
    }

    override fun sendWebRequest(): Boolean {
        val scheme = Uri.parse(url).scheme
        return if (scheme.equals("http", ignoreCase = true) || scheme.equals("https", ignoreCase = true)) {
            super.sendWebRequest()
        } else {
            requestStatus = RequestStatus.FINISHED
            true
        }
    }

    private fun openUrl() {
        val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        try {
            StageActivity.activeStageActivity?.get()?.startActivity(browserIntent)
        } catch (exception: ActivityNotFoundException) {
            Log.w(javaClass.simpleName, "No application can open this URL", exception)
        } catch (exception: SecurityException) {
            Log.w(javaClass.simpleName, "Opening this URL was denied", exception)
        } catch (exception: FileUriExposedException) {
            Log.w(javaClass.simpleName, "File URI cannot be opened outside this application", exception)
        }
    }

    override fun handleResponse() {
        openUrl()
    }

    override fun onRequestSuccess(httpResponse: Response) {
        httpResponse.close()
        super.onRequestSuccess(httpResponse)
    }

    override fun handleError(error: String) {
    }
}
