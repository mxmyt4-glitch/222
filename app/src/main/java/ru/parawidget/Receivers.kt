package ru.parawidget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class RefreshAlarm : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ScheduleWidget.updateAll(context)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AlarmPlan.scheduleNext(context)
        ScheduleWidget.updateAll(context)
    }
}
