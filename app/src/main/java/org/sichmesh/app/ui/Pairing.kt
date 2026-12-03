// Pairing with the device: what to do while Android waits for the code, and a way out when it did not work.
package org.sichmesh.app.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.sichmesh.app.LinkHub
import org.sichmesh.app.R
import org.sichmesh.app.data.Device
import org.sichmesh.app.link.DeviceLink

/** True when the pairing card takes the place of the status strip. */
fun pairingShown(): Boolean = Device.state == DeviceLink.State.PAIRING || Device.pairFailed

@Composable
fun PairingCard() {
    LinkHub.rev.intValue
    val ctx = LocalContext.current
    val failed = Device.pairFailed
    val accent = if (failed) Sich.Alarm else Sich.Amber
    Column(Modifier.fillMaxWidth().background(Sich.Ground)) {
        Hazard(height = 3.dp, color = accent.copy(alpha = 0.55f))
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dot(accent, 7); Spacer(Modifier.width(8.dp))
                Label(stringResource(if (failed) R.string.bt_pair_failed else R.string.pair_title) + " · " + Device.name, color = accent, modifier = Modifier.weight(1f))
            }
            if (failed && Device.error.isNotEmpty()) {
                Gap(6)
                Text(Device.error, color = Sich.Phos, style = MaterialTheme.typography.bodySmall)
            }
            Gap(10)
            Step(1, stringResource(R.string.pair_s1))
            Step(2, stringResource(R.string.pair_s2))
            Step(3, stringResource(R.string.pair_s3))
            Gap(12)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (failed) HudButton(stringResource(R.string.pair_again), { LinkHub.link?.pairAgain() }, Modifier.weight(1f), accent = Sich.Flare, solid = true)
                HudButton(stringResource(R.string.bt_settings), {
                    runCatching { ctx.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }, Modifier.weight(1f), accent = accent)
            }
        }
    }
}

@Composable
private fun Step(n: Int, text: String) {
    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(20.dp).background(Sich.Raised, chamfer(4.dp)), contentAlignment = Alignment.Center) {
            Text("$n", color = Sich.Flare, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.width(10.dp))
        Text(text, color = Sich.Phos, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
    }
}
