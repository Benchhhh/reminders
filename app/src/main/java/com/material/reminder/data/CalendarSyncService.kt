package com.material.reminder.data

import android.accounts.Account
import android.app.Service
import android.content.AbstractThreadedSyncAdapter
import android.content.ContentProviderClient
import android.content.Context
import android.content.Intent
import android.content.SyncResult
import android.os.Bundle
import android.os.IBinder

/**
 * Registration-only sync adapter: its sole purpose is to satisfy the sync-adapter check
 * CalendarProvider applies before it lets an app create a calendar row under its own
 * local account (fallback for devices without any calendar). The sync body is empty —
 * the local calendar never syncs with anything.
 */
class CalendarSyncService : Service() {

    override fun onBind(intent: Intent?): IBinder = Holder.adapter(this).syncAdapterBinder

    private class Stub(context: Context) : AbstractThreadedSyncAdapter(context, true) {
        override fun onPerformSync(
            account: Account?,
            extras: Bundle?,
            authority: String?,
            provider: ContentProviderClient?,
            syncResult: SyncResult?,
        ) = Unit
    }

    private object Holder {
        @Volatile
        private var instance: Stub? = null

        fun adapter(context: Context): Stub =
            instance ?: synchronized(this) {
                instance ?: Stub(context.applicationContext).also { instance = it }
            }
    }
}
