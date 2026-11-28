package com.example.suboptimizer

import android.util.JsonReader
import android.util.JsonToken
import java.io.IOException
import java.io.Reader
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MYBOX_STORAGE_URL = "https://open-api.mybox.naver.com/v1/drive/storage"

internal class MyBoxRequestException(val error: MyBoxError) : IOException()

internal suspend fun fetchMyBoxQuota(token: String): MyBoxQuota = withContext(Dispatchers.IO) {
    val connection = URL(MYBOX_STORAGE_URL).openConnection() as HttpsURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        connection.requestMethod = "GET"
        connection.connectTimeout = 8_000
        connection.readTimeout = 8_000
        connection.setRequestProperty("Authorization", "Bearer $token")
        connection.setRequestProperty("Accept", "application/json")
        val status = connection.responseCode
        if (status != 200) throw MyBoxRequestException(myBoxHttpError(status))
        connection.inputStream.bufferedReader().use(::readMyBoxQuota)
    } finally {
        connection.disconnect()
    }
}

internal fun readMyBoxQuota(input: Reader): MyBoxQuota {
    var usedBytes: Long? = null
    var quotaBytes: Long? = null
    try {
        JsonReader(input).use { reader ->
            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "usedBytes" -> usedBytes = reader.readByteCount()
                    "quotaBytes" -> quotaBytes = reader.readByteCount()
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
            if (reader.peek() != JsonToken.END_DOCUMENT) throw MyBoxRequestException(MyBoxError.UNAVAILABLE)
        }
    } catch (_: IllegalStateException) {
        throw MyBoxRequestException(MyBoxError.UNAVAILABLE)
    }
    val used = usedBytes ?: throw MyBoxRequestException(MyBoxError.UNAVAILABLE)
    val quota = quotaBytes ?: throw MyBoxRequestException(MyBoxError.UNAVAILABLE)
    if (quota == 0L) throw MyBoxRequestException(MyBoxError.UNAVAILABLE)
    return MyBoxQuota(used, quota)
}

private fun JsonReader.readByteCount(): Long {
    if (peek() != JsonToken.NUMBER) throw MyBoxRequestException(MyBoxError.UNAVAILABLE)
    val number = nextString()
    return number.toLongOrNull()?.takeIf { it >= 0 && number.all { digit -> digit in '0'..'9' } }
        ?: throw MyBoxRequestException(MyBoxError.UNAVAILABLE)
}
