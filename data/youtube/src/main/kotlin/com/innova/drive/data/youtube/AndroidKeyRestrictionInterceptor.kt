package com.innova.drive.data.youtube

import android.content.Context
import android.content.pm.PackageManager
import java.security.MessageDigest
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Adds `X-Android-Package` and `X-Android-Cert` (SHA-1 of the APK signing certificate) to Google API requests.
 * Google requires these headers when the user restricts their API key to "Android apps" in Cloud Console;
 * without them such a key is rejected. Both values are public app identity, not secrets.
 */
class AndroidKeyRestrictionInterceptor(private val packageName: String, certSha1Provider: () -> String?) : Interceptor {

    private val certSha1: String? by lazy { runCatching(certSha1Provider).getOrNull() }

    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        if (!req.url.host.endsWith("googleapis.com")) return chain.proceed(req)
        val builder = req.newBuilder().header("X-Android-Package", packageName)
        certSha1?.let { builder.header("X-Android-Cert", it) }
        return chain.proceed(builder.build())
    }

    companion object {
        fun forContext(context: Context): AndroidKeyRestrictionInterceptor =
            AndroidKeyRestrictionInterceptor(context.packageName) { signingCertSha1(context) }

        @Suppress("DEPRECATION")
        private fun signingCertSha1(context: Context): String? {
            val pm = context.packageManager
            val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            val signing = info.signingInfo ?: return null
            val signers = if (signing.hasMultipleSigners()) signing.apkContentsSigners else signing.signingCertificateHistory
            val cert = signers?.firstOrNull()?.toByteArray() ?: return null
            return MessageDigest.getInstance("SHA-1").digest(cert).joinToString("") { "%02X".format(it) }
        }
    }
}
