package com.feesystem.guard

import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object ApiClient {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var cachedBase: String = ""

    @Volatile
    private var cachedApi: GuardApi? = null

    fun api(baseUrl: String): GuardApi {
        val normalized = normalizeBase(baseUrl)
        val cur = cachedApi
        if (cur != null && cachedBase == normalized) {
            return cur
        }
        synchronized(this) {
            val again = cachedApi
            if (again != null && cachedBase == normalized) {
                return again
            }
            val retrofit = Retrofit.Builder()
                .baseUrl(normalized)
                .client(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
            val api = retrofit.create(GuardApi::class.java)
            cachedBase = normalized
            cachedApi = api
            return api
        }
    }

    /** يضيف http:// إذا لم تكن مكتوبة، ويضمن الشرطة المائلة في النهاية. */
    fun normalizeBase(input: String): String {
        var u = input.trim()
        if (!u.startsWith("http://", true) && !u.startsWith("https://", true)) {
            u = "http://$u"
        }
        if (!u.endsWith("/")) {
            u = "$u/"
        }
        return u
    }
}
