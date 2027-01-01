package dev.nitika.readstreak

import android.app.Application
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import dev.nitika.readstreak.notifications.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class ReadStreakApp : Application() {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(this)
        ReminderScheduler.schedule(this)
    }
}