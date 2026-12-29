package net.vonforst.evmap

import android.content.Context
import android.os.Build
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.maplibre.android.MapLibre
import org.maplibre.android.module.http.HttpRequestUtil
import timber.log.Timber

fun addDebugInterceptors(context: Context) {
    if (Build.FINGERPRINT == "robolectric") return

    Timber.plant(Timber.DebugTree())

    // TEST BUILD ONLY: no Jawg Maps API key available, load map styles from OpenFreeMap instead
    // MapLibre has to be initialized before its HTTP client can be replaced
    MapLibre.getInstance(context)
    HttpRequestUtil.setOkHttpClient(OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        if (request.url.host.endsWith("jawg.io")) {
            val style = if ("8dadeeaf" in request.url.encodedPath) "dark" else "liberty"
            chain.proceed(
                request.newBuilder()
                    .url("https://tiles.openfreemap.org/styles/$style".toHttpUrl()).build()
            )
        } else {
            chain.proceed(request)
        }
    }.build())
}

fun OkHttpClient.Builder.addDebugInterceptors(): OkHttpClient.Builder {
    return this
}
