package org.tunetap

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import dagger.hilt.android.HiltAndroidApp
import okhttp3.OkHttpClient
import org.tunetap.service.SessionWatcher
import javax.inject.Inject

@HiltAndroidApp
class TuneTapApp : Application(), SingletonImageLoader.Factory {

    @Inject lateinit var http: OkHttpClient
    @Inject lateinit var watcher: SessionWatcher

    override fun onCreate() {
        super.onCreate()
        watcher.start()
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { http })) }
            .build()
}
