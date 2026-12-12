package dev.cat.browser

import android.app.Instrumentation
import android.Manifest.permission
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.security.NetworkSecurityPolicy
import android.view.WindowManager
import org.mozilla.geckoview.GeckoSession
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
