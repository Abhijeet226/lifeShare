package com.example.abhijeet.bloodbank.data.network

import okhttp3.Call
import okhttp3.Connection
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.TimeUnit

class RetryWithBackoffInterceptorTest {

    private class FakeChain(
        private val req: Request,
        private val handler: (attempt: Int, request: Request) -> Response
    ) : Interceptor.Chain {
        var calls = 0

        override fun request(): Request = req
        override fun proceed(request: Request): Response {
            val idx = calls
            calls += 1
            return handler(idx, request)
        }

        override fun connection(): Connection? = null
        override fun call(): Call = throw UnsupportedOperationException()
        override fun connectTimeoutMillis(): Int = 1000
        override fun withConnectTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        override fun readTimeoutMillis(): Int = 1000
        override fun withReadTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        override fun writeTimeoutMillis(): Int = 1000
        override fun withWriteTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
    }

    private fun buildResponse(request: Request, code: Int, message: String = "status $code"): Response {
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(message)
            .body("{}".toResponseBody("application/json".toMediaType()))
            .build()
    }

    @Test
    fun getRequest_retriesTransient503AndSucceeds() {
        val interceptor = RetryWithBackoffInterceptor(maxRetries = 2, initialBackoffMs = 1L, logWarn = {})
        val request = Request.Builder().url("https://example.com/api/stats/summary").get().build()
        val chain = FakeChain(request) { attempt, req ->
            if (attempt < 2) buildResponse(req, 503, "Service Unavailable") else buildResponse(req, 200, "OK")
        }

        val response = interceptor.intercept(chain)
        assertEquals(200, response.code)
        assertEquals(3, chain.calls)
    }

    @Test
    fun postRequest_doesNotRetryOn503() {
        val interceptor = RetryWithBackoffInterceptor(maxRetries = 2, initialBackoffMs = 1L, logWarn = {})
        val body = """{"name":"test"}""".toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url("https://example.com/api/emergency/create").post(body).build()
        val chain = FakeChain(request) { _, req -> buildResponse(req, 503, "Service Unavailable") }

        val response = interceptor.intercept(chain)
        assertEquals(503, response.code)
        assertEquals(1, chain.calls)
    }

    @Test
    fun getRequest_doesNotRetryOn404() {
        val interceptor = RetryWithBackoffInterceptor(maxRetries = 2, initialBackoffMs = 1L, logWarn = {})
        val request = Request.Builder().url("https://example.com/api/missing").get().build()
        val chain = FakeChain(request) { _, req -> buildResponse(req, 404, "Not Found") }

        val response = interceptor.intercept(chain)
        assertEquals(404, response.code)
        assertEquals(1, chain.calls)
    }
}
