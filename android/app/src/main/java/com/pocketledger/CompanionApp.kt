package com.pocketledger

import android.app.Application
import com.pocketledger.data.WidgetBridge
import com.pocketledger.notify.AlarmCenter
import com.pocketledger.widget.updateAllWidgets

/** After every save, whoever made it (screen, widget or notification): refresh widgets and alarms. */
class CompanionApp : Application() {
    override fun onCreate() {
        super.onCreate()
        WidgetBridge.refresher = { ctx -> updateAllWidgets(ctx); AlarmCenter.sync(ctx) }
    }
}
