package com.material.reminder.data

import android.accounts.AbstractAccountAuthenticator
import android.accounts.Account
import android.accounts.AccountAuthenticatorResponse
import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.IBinder

/**
 * Declares ownership of the `com.material.reminder.calendar` account type. CalendarProvider
 * only accepts calendar rows belonging to an account the calling app owns, and owning a
 * type requires declaring an authenticator for it. This stub is never invoked: the account
 * is created silently, there is no sign-in and no sync — its only job is to give the app a
 * calendar on devices that have none. On phones with a real calendar account the events go
 * to that default calendar instead and sync through it normally.
 */
class CalendarAuthenticatorService : Service() {

    private class Stub(context: CalendarAuthenticatorService) : AbstractAccountAuthenticator(context) {
        override fun editProperties(response: AccountAuthenticatorResponse?, accountType: String?): Bundle? = null
        override fun addAccount(
            response: AccountAuthenticatorResponse?,
            accountType: String?,
            authTokenType: String?,
            requiredFeatures: Array<out String>?,
            options: Bundle?,
        ): Bundle? = null
        override fun confirmCredentials(
            response: AccountAuthenticatorResponse?,
            account: Account?,
            options: Bundle?,
        ): Bundle? = null
        override fun getAuthToken(
            response: AccountAuthenticatorResponse?,
            account: Account?,
            authTokenType: String?,
            options: Bundle?,
        ): Bundle? = null
        override fun getAuthTokenLabel(authTokenType: String?): String? = null
        override fun updateCredentials(
            response: AccountAuthenticatorResponse?,
            account: Account?,
            authTokenType: String?,
            options: Bundle?,
        ): Bundle? = null
        override fun hasFeatures(
            response: AccountAuthenticatorResponse?,
            account: Account?,
            features: Array<out String>?,
        ): Bundle? = null
    }

    private val authenticator = Stub(this)

    override fun onBind(intent: Intent?): IBinder = authenticator.iBinder
}
