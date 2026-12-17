package org.catrobat.catroid.content.actions

import com.badlogic.gdx.scenes.scene2d.actions.TemporalAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.formulaeditor.UserVariable
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

class GetFromPastebinAction() : TemporalAction() {
    var scope: Scope? = null
    var url: Formula? = null
    var variable: UserVariable? = null

    override fun update(percent: Float) {
        val link = url?.interpretString(scope) ?: return
        val target = variable ?: return
        ioScope.launch {
            target.value = fetch(link)
        }
    }

    private fun fetch(link: String): String {
        return try {
            val parsed = URL(link)
            if (parsed.protocol != "http" && parsed.protocol != "https") {
                return "ERROR"
            }
            val connection = parsed.openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "GET"
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                val code = connection.responseCode
                if (code !in 200..299) {
                    return "ERROR"
                }
                connection.inputStream.use { input ->
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) {
                            break
                        }
                        if (output.size() + read > MAX_BODY_BYTES) {
                            return "ERROR"
                        }
                        output.write(buffer, 0, read)
                    }
                    output.toString(Charsets.UTF_8.name())
                }
            } finally {
                connection.disconnect()
            }
        } catch (e: Exception) {
            "ERROR"
        }
    }

    companion object {
        private const val TIMEOUT_MS = 10000
        private const val MAX_BODY_BYTES = 1024 * 1024
        private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
