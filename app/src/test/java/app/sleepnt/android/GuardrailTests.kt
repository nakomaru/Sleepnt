package app.sleepnt.android

import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.sleepnt.ui.AppIcon
import app.sleepnt.ui.IconSwitcher
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Constraints that must never regress: they're what keep the app installable from F-Droid and trustworthy. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class GuardrailTests {
    private val ctx get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Test fun `the app asks for no network permission at all`() {
        val perms = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toList()
        assertFalse("INTERNET must never be requested: $perms", "android.permission.INTERNET" in perms)
        assertFalse("android.permission.ACCESS_NETWORK_STATE" in perms)
    }

    @Test fun `the permissions an alarm app genuinely needs are declared`() {
        val perms = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toSet()
        for (p in listOf("USE_EXACT_ALARM", "POST_NOTIFICATIONS", "USE_FULL_SCREEN_INTENT", "RECEIVE_BOOT_COMPLETED", "FOREGROUND_SERVICE", "FOREGROUND_SERVICE_MEDIA_PLAYBACK", "WAKE_LOCK", "VIBRATE")) {
            assertTrue("missing $p", "android.permission.$p" in perms)
        }
    }

    @Test fun `no proprietary Google libraries are on the classpath`() {
        for (c in listOf(
            "com.google.android.gms.common.GoogleApiAvailability", "com.google.mlkit.vision.barcode.BarcodeScanning",
            "com.google.firebase.FirebaseApp", "com.google.android.play.core.appupdate.AppUpdateManager",
        )) assertTrue("$c should not be present (F-Droid rejects it)", runCatching { Class.forName(c) }.isFailure)
    }

    @Test fun `every launcher icon has its drawables and an alias that can be switched to`() {
        for (icon in AppIcon.values()) {
            for (res in listOf(icon.background, icon.foreground, icon.mono)) {
                assertNotNull("${icon.name} drawable $res must load", androidx.core.content.ContextCompat.getDrawable(ctx, res))
            }
        }
        assertEquals(AppIcon.CLOCK, IconSwitcher.current(ctx))
        for (icon in AppIcon.values()) { IconSwitcher.set(ctx, icon); assertEquals(icon, IconSwitcher.current(ctx)) }
        IconSwitcher.set(ctx, AppIcon.CLOCK)
        val enabled = AppIcon.values().count {
            ctx.packageManager.getComponentEnabledSetting(android.content.ComponentName(ctx.packageName, ctx.packageName + it.alias)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        }
        assertEquals("exactly one launcher entry is enabled", 1, enabled)
    }

    @Test fun `the launcher has exactly one entry out of the box`() {
        val intent = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER).setPackage(ctx.packageName)
        assertEquals(1, ctx.packageManager.queryIntentActivities(intent, 0).size)
    }
}
