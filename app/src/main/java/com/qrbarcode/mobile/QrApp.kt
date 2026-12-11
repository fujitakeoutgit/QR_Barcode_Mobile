package com.qrbarcode.mobile

import android.app.Application
import android.content.Context
import com.qrbarcode.mobile.data.FoundSession
import com.qrbarcode.mobile.data.HistoryRepository
import com.qrbarcode.mobile.data.ScanRecord
import com.qrbarcode.mobile.data.SettingsRepository
import com.qrbarcode.mobile.util.OpenCvState
import com.qrbarcode.mobile.util.ScanFeedback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class QrApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        OpenCvState.init()
        container = AppContainer(this)
    }
}

/** Simple service locator holding the app-wide singletons. */
class AppContainer(context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val settings = SettingsRepository(context)
    val history = HistoryRepository(context, appScope)
    val feedback = ScanFeedback(context)
    val session = FoundSession()

    /** Records a scanned/created code, respecting the "save to history" and "keep duplicates" settings. */
    fun record(value: String, format: String, source: String): ScanRecord {
        val s = settings.state.value
        return history.add(
            value = value,
            format = format,
            source = source,
            persist = s.saveHistory,
            keepDuplicates = s.keepDuplicates,
        )
    }
}
