package dev.cat.browser

import android.app.Instrumentation
import android.content.Intent
import android.os.Bundle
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
        startActivitySync(Intent(targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        lateinit var regularSession: GeckoSession
        runOnMainSync {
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
}
