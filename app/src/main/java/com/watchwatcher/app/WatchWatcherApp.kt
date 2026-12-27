package com.watchwatcher.app

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.watchwatcher.app.di.AppContainer
import com.watchwatcher.app.ui.common.SmoothFrameClock
import com.watchwatcher.app.widget.WidgetData
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

class WatchWatcherApp : Application(), SingletonImageLoader.Factory {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // Screen changes play in full even when building the new screen takes a while.
        SmoothFrameClock.install()
        container = AppContainer(this)
        container.notifier.createChannels()
        container.appScope.launch { container.catalog.ensureSeeded() }
        container.appScope.launch { container.documents.removeOrphans() }
        container.appScope.launch { container.news.removeExcluded() }
        container.appScope.launch {
            // Reschedule background checks whenever their intervals change.
            container.settings.settings
                .distinctUntilChangedBy { it.priceCheckIntervalHours to it.newsCheckIntervalHours }
                .collect { container.scheduler.schedule(it) }
        }
        container.push.start(container.appScope)
        WidgetData.keepUpdated(this, container)
        WidgetData.publishPreviews(this, container)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            // Pictures have a store of their own on the phone. In the shared one for web answers they were
            // written twice, and pushed the watch database and shop answers out.
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { container.http.client.newBuilder().cache(null).build() })) }
            .crossfade(true)
            .build()
}
