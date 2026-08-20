package com.example.core.network

import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import okhttp3.OkHttpClient

object TlsHelper {
    private val unsafeTrustManager = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
        override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
    }

    private val unsafeHostnameVerifier = HostnameVerifier { _, _ -> true }

    fun configureSsl(builder: OkHttpClient.Builder, allowSelfSigned: Boolean): OkHttpClient.Builder {
        if (!allowSelfSigned) return builder

        return try {
            val sslContext = SSLContext.getInstance("TLS")
            sslContext.init(null, arrayOf<TrustManager>(unsafeTrustManager), SecureRandom())
            val sslSocketFactory: SSLSocketFactory = sslContext.socketFactory
            builder.sslSocketFactory(sslSocketFactory, unsafeTrustManager)
                .hostnameVerifier(unsafeHostnameVerifier)
        } catch (e: Exception) {
            builder
        }
    }
}
