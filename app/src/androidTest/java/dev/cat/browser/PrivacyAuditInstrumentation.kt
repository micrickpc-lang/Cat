package dev.cat.browser

import android.app.Instrumentation
import android.Manifest.permission
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.security.NetworkSecurityPolicy
import android.view.WindowManager
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.mozilla.geckoview.GeckoSession
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Host-driven checks use Gecko's USB debugger in the isolated audit application. */
class PrivacyAuditInstrumentation : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        check(targetContext.packageName == "dev.cat.browser.audit")
        checkAndroidPolicy()
        checkPreferences()
        runBlocking { BrowserPreferences(targetContext).setLanguage(AppLanguage.English) }
        val activity = startActivitySync(
            Intent(targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        lateinit var regularSession: GeckoSession
        runOnMainSync {
            check(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
            val runtime = BrowserPrivacy.runtime(targetContext)
            check(!runtime.settings.remoteDebuggingEnabled)
            runtime.settings.remoteDebuggingEnabled = true
            regularSession = GeckoSession()
            regularSession.open(runtime)
            regularSession.loadUri("https://example.net/?cat-audit-regular")
        }
        try {
            CountDownLatch(1).await(5, TimeUnit.MINUTES)
        } finally {
            runOnMainSync {
                regularSession.close()
                BrowserPrivacy.runtime(targetContext).settings.remoteDebuggingEnabled = false
            }
            finish(0, Bundle())
        }
    }

    private fun checkPreferences() = runBlocking {
        val file = File.createTempFile("cat-preferences-", ".preferences_pb", targetContext.cacheDir)
        val template = "https://example.net/?query={query}"
        try {
            val id = withPreferences(file) { store ->
                val defaults = store.state.first()
                check(defaults.appearance == Appearance.System && defaults.search.selected.id == "google")
                store.setAppearance(Appearance.Dark)
                store.setWebsiteAppearance(WebsiteAppearance.Light)
                store.setLanguage(AppLanguage.Russian)
                store.setLightweight(true)
                store.addShortcut("Audit shortcut", "https://example.net/")
                store.saveEngine(null, "Audit search", template)
                store.state.first().search.custom.single().id.also { store.selectEngine(it) }
            }
            withPreferences(file) { store ->
                val saved = store.state.first()
                check(saved.appearance == Appearance.Dark && saved.lightweight)
                check(saved.websiteAppearance == WebsiteAppearance.Light && saved.language == AppLanguage.Russian)
                check(saved.shortcuts.last() == SiteShortcut("Audit shortcut", "https://example.net/"))
                store.removeShortcut("https://example.net/")
                check(store.state.first().shortcuts == SiteShortcut.defaults)
                check(saved.search.selected == SearchEngine(id, "Audit search", template))
                store.saveEngine(id, "Edited search", template)
                check(store.state.first().search.selected.name == "Edited search")
                store.removeEngine(id)
                check(store.state.first().search == SearchConfiguration())
                store.selectEngine("brave")
                store.resetSearch()
                check(store.state.first().search == SearchConfiguration())
                check(store.state.first().appearance == Appearance.Dark)
            }
        } finally {
            file.delete()
        }
    }

    private suspend fun <T> withPreferences(file: File, check: suspend (BrowserPreferences) -> T): T {
        val job = Job()
        val data = PreferenceDataStoreFactory.create(scope = CoroutineScope(job + Dispatchers.IO)) { file }
        try {
            return check(BrowserPreferences(data))
        } finally {
            job.cancelAndJoin()
        }
    }

    private fun checkAndroidPolicy() {
        val context = targetContext
        @Suppress("DEPRECATION") // The integer overload is available on API 28.
        val pkg = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        val receiverPermission = "${context.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
        check(pkg.requestedPermissions.orEmpty().toSet() == setOf(
            permission.INTERNET,
            permission.ACCESS_NETWORK_STATE,
            permission.WAKE_LOCK,
            permission.MODIFY_AUDIO_SETTINGS,
            receiverPermission,
        ))
        check(context.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP == 0)
        check(!NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted)
    }
}
