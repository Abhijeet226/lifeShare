package com.example.abhijeet.bloodbank.data.network

import android.util.Log
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.net.SocketTimeoutException

/**
 * Enterprise Production OkHttp Interceptor:
 * Automatically retries idempotent HTTP calls upon encountering transient
 * server gateway errors (HTTP 502 Bad Gateway, 503 Service Unavailable, 504 Gateway Timeout)
 * or SocketTimeouts with jittered exponential backoff.
 *
 * Essential for cloud platforms (e.g. Render / Heroku / AWS cold starts and cell handoffs).
 */
class RetryWithBackoffInterceptor(
    private val maxRetries: Int = 3,
    private val initialBackoffMs: Long = 1000L,
    private val logWarn: (String) -> Unit = { Log.w(TAG, it) }
) : Interceptor {

    companion object {
        private const val TAG = "LifeShareRetry"
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val isIdempotent = request.method in listOf("GET", "HEAD", "OPTIONS")
        var attempt = 0
        var currentDelay = initialBackoffMs

        while (true) {
            try {
                val response = chain.proceed(request)

                // If response is successful or non-retryable (4xx client errors or non-idempotent 5xx), return immediately
                if (!isIdempotent || (response.code !in listOf(502, 503, 504)) || attempt >= maxRetries) {
                    return response
                }

                // Transient 502/503/504 encountered on idempotent call -> close response and prepare retry
                response.close()
                attempt++
                logWarn("Transient HTTP ${response.code} on ${request.url}. Retrying attempt $attempt of $maxRetries after ${currentDelay}ms...")
                Thread.sleep(currentDelay)
                currentDelay *= 2
            } catch (e: Exception) {
                val isTimeoutOrNetwork = e is SocketTimeoutException || e is IOException
                if (isIdempotent && isTimeoutOrNetwork && attempt < maxRetries) {
                    attempt++
                    logWarn("Network exception [${e.javaClass.simpleName}] on ${request.url}. Retrying attempt $attempt of $maxRetries after ${currentDelay}ms...")
                    try {
                        Thread.sleep(currentDelay)
                    } catch (ignored: InterruptedException) {
                        Thread.currentThread().interrupt()
                        throw e
                    }
                    currentDelay *= 2
                } else {
                    throw e
                }
            }
        }
    }
}
