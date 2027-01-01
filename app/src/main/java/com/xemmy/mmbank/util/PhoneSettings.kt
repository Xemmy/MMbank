package com.xemmy.mmbank.util

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.xemmy.mmbank.service.BankNotificationListener

/**
 * Opens a page of the phone's own settings. Phone makers leave some of these pages out or move
 * them, and asking for one that isn't there closes the app: each [Goal] therefore lists its pages
 * from the most exact to the phone's plain Settings, and the first one that opens is used.
 */
object PhoneSettings {

    enum class Goal {
        /** The switch that lets MMbank read notifications. */
        NOTIFICATION_ACCESS,

        /** MMbank's own page: permissions, and "Allow restricted settings" in its ⋮ menu. */
        THIS_APP,

        /** Whether MMbank may show notifications. */
        OWN_NOTIFICATIONS,

        /** Keep running in the background. */
        BATTERY,
    }

    /** What a settings page needs to be told which app it is about. */
    enum class About { NOTHING, PACKAGE_LINK, PACKAGE_EXTRA, LISTENER }

    data class Page(val action: String, val about: About = About.NOTHING)

    /** The pages for [goal] on a phone with Android [sdk], best first; the last one is on every phone. */
    fun pages(goal: Goal, sdk: Int): List<Page> = when (goal) {
        Goal.NOTIFICATION_ACCESS -> listOfNotNull(
            // Straight to MMbank's switch; before Android 11 there is only the list of all apps.
            Page(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS, About.LISTENER).takeIf { sdk >= Build.VERSION_CODES.R },
            Page(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
        )
        Goal.THIS_APP -> listOf(
            Page(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, About.PACKAGE_LINK),
            Page(Settings.ACTION_APPLICATION_SETTINGS),
        )
        Goal.OWN_NOTIFICATIONS -> listOf(
            Page(Settings.ACTION_APP_NOTIFICATION_SETTINGS, About.PACKAGE_EXTRA),
            Page(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, About.PACKAGE_LINK),
        )
        Goal.BATTERY -> listOf(
            Page(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, About.PACKAGE_LINK),
            Page(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        )
    } + Page(Settings.ACTION_SETTINGS)

    /** The first of [pages] that [opens], or null when none does. */
    fun openFirst(pages: List<Page>, opens: (Page) -> Boolean): Page? = pages.firstOrNull(opens)

    fun open(context: Context, goal: Goal) {
        openFirst(pages(goal, Build.VERSION.SDK_INT)) { page ->
            try {
                context.startActivity(intentFor(context, page))
                true
            } catch (e: ActivityNotFoundException) {
                false
            } catch (e: SecurityException) {
                // Some makers have the page but don't let other apps open it.
                false
            }
        }
    }

    private fun intentFor(context: Context, page: Page): Intent = Intent(page.action).apply {
        when (page.about) {
            About.NOTHING -> Unit
            About.PACKAGE_LINK -> data = Uri.fromParts("package", context.packageName, null)
            About.PACKAGE_EXTRA -> putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            About.LISTENER -> putExtra(
                Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                ComponentName(context, BankNotificationListener::class.java).flattenToString(),
            )
        }
    }
}
