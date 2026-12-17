package org.catrobat.catroid.utils.git

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.catrobat.catroid.BuildConfig

class AuthCallbackActivity : AppCompatActivity() {

    private val GITHUB_CLIENT_ID = BuildConfig.GITHUB_CLIENT_ID
    private val GITHUB_CLIENT_SECRET = BuildConfig.GITHUB_CLIENT_SECRET

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val uri = intent?.data
        val scheme = uri?.scheme
        val host = uri?.host
        if (!scheme.equals("neocatroid", true) || !host.equals("github-callback", true)) {
            finish()
            return
        }
        val code = uri?.getQueryParameter("code")
        if (code.isNullOrEmpty()) {
            finish()
            return
        }
        lifecycleScope.launch {
            val accessToken = exchangeCodeForToken(code)
            if (accessToken != null) {
                TokenManager.saveToken(this@AuthCallbackActivity, accessToken)
            } else {
                Log.e("AuthCallback", "Failed to get access token")
            }
            finish()
        }
    }

    private suspend fun exchangeCodeForToken(code: String): String? = withContext(Dispatchers.IO) {
        val client = OkHttpClient()
        val requestBody = FormBody.Builder()
            .add("client_id", GITHUB_CLIENT_ID)
            .add("client_secret", GITHUB_CLIENT_SECRET)
            .add("code", code)
            .build()

        val request = Request.Builder()
            .url("https://github.com/login/oauth/access_token")
            .header("Accept", "application/json")
            .post(requestBody)
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val jsonResponse = response.body?.string()
                return@withContext jsonResponse?.let { JSONObject(it).optString("access_token", null as String?) }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            return@withContext null
        }
    }
}