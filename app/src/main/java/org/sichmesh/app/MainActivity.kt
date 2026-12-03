// SICH Mesh: the phone app for SICH devices. One activity, the screens in Jetpack Compose (ui/), the link to the
// device in a foreground service (LinkService) so it lives on with the screen off.
package org.sichmesh.app

import android.os.Build
import android.os.Bundle
import android.graphics.Color
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import org.sichmesh.app.data.AppLock
import org.sichmesh.app.ui.SichApp

// a FragmentActivity: the fingerprint / face prompt (androidx.biometric) needs one
class MainActivity : FragmentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        org.sichmesh.app.data.UiPrefs.load(this)
        AppLock.load(this)
        if (state == null) AppLock.lockNow()               // opened anew (the link service may have kept the process): ask again
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)   // no picture of the chats in the recent apps
        // the app is always dark (the device's look): light icons on the bars whatever the phone's theme
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        setContent { SichApp() }
    }

    override fun onStart() { super.onStart(); LinkHub.appVisible = true; AppLock.back() }
    override fun onStop() { LinkHub.appVisible = false; AppLock.away(); super.onStop() }
    override fun onDestroy() { if (isFinishing) AppLock.lockNow(); super.onDestroy() }
}
