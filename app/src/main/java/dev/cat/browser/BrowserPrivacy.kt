package dev.cat.browser

import android.content.Context
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSessionSettings
import java.io.File

internal object BrowserPrivacy {
    private var runtime: GeckoRuntime? = null

    // Called on the main thread. GeckoView supports one runtime per process.
    fun runtime(context: Context): GeckoRuntime {
        runtime?.let { return it }

        val app = context.applicationContext
        val config = File(app.cacheDir, "gecko-prefs.yaml")
        app.assets.open(config.name).use { input ->
            config.outputStream().use { output -> input.copyTo(output) }
        }

        val cookiePolicy = ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS
        val contentBlocking = ContentBlocking.Settings.Builder()
            .antiTracking(ContentBlocking.AntiTracking.STRICT)
            .enhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.STRICT)
            .strictSocialTrackingProtection(true)
            .cookieBehavior(cookiePolicy)
            .cookieBehaviorPrivateMode(cookiePolicy)
            .emailTrackerBlockingPrivateMode(true)
            .queryParameterStrippingPrivateBrowsingEnabled(true)
            .bounceTrackingProtectionMode(
                ContentBlocking.BounceTrackingProtectionMode.BOUNCE_TRACKING_PROTECTION_MODE_ENABLED,
            )
            .safeBrowsing(ContentBlocking.SafeBrowsing.DEFAULT)
            .safeBrowsingRealTimeEnabled(false)
            .build()

        val settings = GeckoRuntimeSettings.Builder()
            .configFilePath(config.absolutePath)
            .fissionEnabled(true)
            .isolatedProcessEnabled(true)
            .contentBlocking(contentBlocking)
            .allowInsecureConnections(GeckoRuntimeSettings.HTTPS_ONLY)
            .setLnaEnabled(true)
            .setLnaBlocking(true)
            .setLnaBlockTrackers(true)
            .globalPrivacyControlEnabled(true)
            .trustedRecursiveResolverMode(GeckoRuntimeSettings.TRR_MODE_DISABLED)
            .loginAutofillEnabled(false)
            .remoteDebuggingEnabled(false)
            .debugLogging(false)
            .aboutConfigEnabled(false)
            .extensionsWebAPIEnabled(false)
            .build()
            .setWebContentIsolationStrategy(GeckoRuntimeSettings.STRATEGY_ISOLATE_EVERYTHING)
            .setFingerprintingProtectionPrivateBrowsing(true)
            .setDohAutoselectEnabled(false)

        return GeckoRuntime.create(app, settings).also { runtime = it }
    }

    fun sessionSettings(): GeckoSessionSettings = GeckoSessionSettings.Builder()
        .usePrivateMode(true)
        .useTrackingProtection(true)
        .build()
}
