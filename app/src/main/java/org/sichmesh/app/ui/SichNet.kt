// SETTINGS > SICH NETWORK: the device's network (sich-s3 docs/sich-packet-v2.md sections 10 and 13), through the API
// of its web panel: net (read), net.invite, net.join {code}, net.cancel, net.certify {ed, role}, net.exclude {ed}.
// Nothing is kept on the phone: the device holds the keys and does every step.
package org.sichmesh.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.sichmesh.app.LinkHub
import org.sichmesh.app.R
import org.sichmesh.app.data.Device
import org.sichmesh.app.data.objects

// ---------------------------------------------------------------- what the device says
const val ROLE_NONE = 0; const val ROLE_MEMBER = 1; const val ROLE_ADMIN = 2; const val ROLE_FOUNDER = 3

data class NetMember(val id: String, val name: String, val role: Int, val fp: String, val ed: String)
data class NetJoin(
    val state: String, val inviter: Boolean, val left: Int, val code: String, val tries: Int, val why: String,
    val peer: String, val peerFp: String, val grantedRole: Int,
)
data class SichNet(
    val ready: Boolean, val name: String, val role: Int, val fp: String, val gen: Int, val excluded: Boolean,
    val members: List<NetMember>, val join: NetJoin,
)

fun parseSichNet(j: JSONObject): SichNet {
    val o = j.optJSONObject("join") ?: JSONObject()
    return SichNet(
        j.optBoolean("ready"), j.optString("name"), j.optInt("role"), j.optString("fp"), j.optInt("gen"), j.optBoolean("excluded"),
        j.optJSONArray("members").objects().map { NetMember(it.optString("id"), it.optString("name"), it.optInt("role"), it.optString("fp"), it.optString("ed")) },
        NetJoin(o.optString("state", "idle"), o.optBoolean("inviter"), o.optInt("left"), o.optString("code"), o.optInt("tries"),
            o.optString("why"), o.optString("peer"), o.optString("peerFp"), o.optInt("grantedRole")),
    )
}

/** The network as the page last saw it, and the changes (each answers with the new state). */
private class NetState {
    var n by mutableStateOf<SichNet?>(null)
    var err by mutableStateOf("")
    var busy by mutableStateOf(false)
    var loadErr by mutableStateOf("")
    private var posts = 0
    suspend fun load() {
        if (busy) return
        val p = posts
        val a = Device.call("net")
        if (p != posts || busy) return                                // a change answered meanwhile: its state is newer
        if (a.ok) { n = parseSichNet(a.json); loadErr = "" } else loadErr = a.error
    }
    suspend fun post(op: String, body: JSONObject = JSONObject()) {
        busy = true; err = ""; posts++
        val a = Device.call(op, body)
        if (a.ok) n = parseSichNet(a.json) else err = a.error
        busy = false
    }
}

@Composable
fun roleName(r: Int): String = stringResource(when (r) {
    ROLE_FOUNDER -> R.string.net_role_founder
    ROLE_ADMIN -> R.string.net_role_admin
    ROLE_MEMBER -> R.string.net_role_member
    else -> R.string.net_role_none
})
private fun roleColor(r: Int) = if (r >= ROLE_MEMBER) Sich.Flare else Sich.Amber
private fun mmss(s: Int) = "%d:%02d".format(s / 60, s % 60)

/** One page of SICH NETWORK: the title, the link's strip, the content once the device answered. Live: polled every second. */
@Composable
private fun NetPage(title: Int, live: Boolean, content: @Composable (NetState, (String, JSONObject) -> Unit) -> Unit) {
    val s = remember { NetState() }
    val scope = rememberCoroutineScope()
    LinkHub.rev.intValue
    val active = live && s.n?.join?.state.let { it == "wait" || it == "link" }      // every second only while something happens
    Polling(Device.ready to active, if (active) 1000 else 5000) { if (Device.ready) s.load() }
    Scaffold(
        containerColor = Color.Transparent, contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = { Column { HudHeader(stringResource(title), stringResource(R.string.net_part)); LinkLine() } },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp)) {
            val n = s.n
            when {
                !Device.ready -> Empty(stringResource(R.string.waiting_link))
                n == null -> Empty(s.loadErr.ifEmpty { stringResource(R.string.loading) })
                !n.ready -> Empty(stringResource(R.string.net_no_keys))
                else -> {
                    content(s) { op, body -> scope.launch { s.post(op, body) } }
                    if (s.err.isNotEmpty()) Text(s.err, color = Sich.Alarm, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                }
            }
            Spacer(Modifier.height(48.dp))                                // room above the drum button
        }
    }
}

/** The fingerprint people read to each other (16 hex digits). */
@Composable
private fun Fingerprint(fp: String, big: Boolean = false) =
    Text(fp, color = Sich.Phos, fontFamily = Mono, fontSize = if (big) 18.sp else 14.sp, fontWeight = if (big) FontWeight.Bold else FontWeight.Normal, softWrap = false,
        textAlign = if (big) TextAlign.Center else TextAlign.Start, modifier = if (big) Modifier.fillMaxWidth() else Modifier)

// ---------------------------------------------------------------- NETWORK: who we are in it
@Composable
fun NetInfoScreen() = NetPage(R.string.net_info, live = false) { s, _ ->
    val n = s.n!!
    SectionCard(stringResource(R.string.net_info)) {
        KeyValue(stringResource(R.string.net_name), n.name)
        KeyValue(stringResource(R.string.net_role), if (n.excluded) stringResource(R.string.net_excluded) else roleName(n.role),
            if (n.excluded) Sich.Alarm else roleColor(n.role))
        KeyValue(stringResource(R.string.net_members_n), "${n.members.size}")
    }
    SectionCard(stringResource(R.string.net_my_fp)) { Fingerprint(n.fp, big = true) }
}

// ---------------------------------------------------------------- INVITE: the code for a new device
@Composable
fun NetInviteScreen() = NetPage(R.string.net_invite, live = true) { s, post ->
    val n = s.n!!; val j = n.join
    val mine = j.inviter
    SectionCard(stringResource(R.string.net_invite), accent = Sich.Sky) {
        when {
            mine && j.state == "wait" -> {
                val shown = j.code.chunked(4).joinToString(" ")
                Text(shown, color = Sich.Flare, fontFamily = Mono, fontSize = 34.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Text(mmss(j.left), color = Sich.Amber, textAlign = TextAlign.Center, fontSize = 18.sp, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                Text(stringResource(R.string.net_tries, j.tries), color = Sich.Dim, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                val ctx = LocalContext.current
                var copied by remember(j.code) { mutableStateOf(false) }
                val sendTitle = stringResource(R.string.code_send)
                val sendText = stringResource(R.string.net_code_text, shown, j.left / 60, j.left % 60)
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HudButton(stringResource(if (copied) R.string.code_copied else R.string.code_copy), {
                        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("SICH", j.code))
                        copied = true
                    }, Modifier.weight(1f), accent = Sich.Sky, leading = { Icon(HudIcons.Copy, null, tint = Sich.Sky, modifier = Modifier.size(18.dp)) })
                    HudButton(sendTitle, {
                        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, sendText), sendTitle))
                    }, Modifier.weight(1f), accent = Sich.Sky, leading = { Icon(HudIcons.Share, null, tint = Sich.Sky, modifier = Modifier.size(18.dp)) })
                }
                TextButton(onClick = { post("net.cancel", JSONObject()) }, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.cancel)) }
            }
            mine && j.state == "link" -> {
                Text(stringResource(R.string.net_handing), color = Sich.Amber)
                if (j.peer.isNotEmpty()) Text(j.peer, color = Sich.Flare, style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { post("net.cancel", JSONObject()) }, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.cancel)) }
            }
            mine && j.state == "done" -> {
                Text(stringResource(R.string.net_joined), color = Sich.Flare)
                Text(j.peer, color = Sich.Flare, style = MaterialTheme.typography.titleLarge)
                Fingerprint(j.peerFp)
                Text(roleName(j.grantedRole), color = roleColor(j.grantedRole))
                Gap(8)
                HudButton(stringResource(R.string.net_ok), { post("net.cancel", JSONObject()) }, Modifier.fillMaxWidth())
            }
            else -> {
                if (mine && j.state == "failed") { Text(whyText(j.why), color = Sich.Alarm); Gap(8) }
                if (!mine && (j.state == "wait" || j.state == "link")) { Text(stringResource(R.string.net_busy_join), color = Sich.Amber); Gap(8) }
                if (n.role >= ROLE_MEMBER && !n.excluded)
                    HudButton(stringResource(R.string.net_invite_go), { post("net.invite", JSONObject()) }, Modifier.fillMaxWidth(),
                        enabled = !s.busy && !(j.state == "wait" || j.state == "link"), accent = Sich.Sky, solid = true)
                else Text(roleName(n.role), color = Sich.Amber)
            }
        }
    }
}

@Composable
private fun whyText(w: String) = stringResource(when (w) {
    "code" -> R.string.net_why_code
    "tries" -> R.string.net_why_tries
    "timeout" -> R.string.net_why_timeout
    "cancel" -> R.string.net_why_cancel
    else -> R.string.net_why_bad
})

// ---------------------------------------------------------------- JOIN: the inviter's 8 digits
@Composable
fun NetJoinScreen() = NetPage(R.string.net_join, live = true) { s, post ->
    val n = s.n!!; val j = n.join
    var code by remember { mutableStateOf("") }
    var sure by remember { mutableStateOf(false) }
    val digits = code.filter { it in '0'..'9' }.take(8)
    SectionCard(stringResource(R.string.net_join), accent = Sich.Sky) {
        when {
            !j.inviter && j.state == "wait" -> {
                Text(stringResource(R.string.net_looking), color = Sich.Amber)
                Text(mmss(j.left), color = Sich.Dim)
                TextButton(onClick = { post("net.cancel", JSONObject()) }, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.cancel)) }
            }
            !j.inviter && j.state == "link" -> {
                Text(stringResource(R.string.net_receiving), color = Sich.Amber)
                TextButton(onClick = { post("net.cancel", JSONObject()) }, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.cancel)) }
            }
            !j.inviter && j.state == "done" -> {
                Text(stringResource(R.string.net_in), color = Sich.Flare)
                Text(n.name, color = Sich.Flare, style = MaterialTheme.typography.titleLarge)
                Text(roleName(n.role), color = roleColor(n.role))
                Gap(8)
                HudButton(stringResource(R.string.net_ok), { post("net.cancel", JSONObject()) }, Modifier.fillMaxWidth())
            }
            else -> {
                if (!j.inviter && j.state == "failed") { Text(whyText(j.why), color = Sich.Alarm); Gap(8) }
                if (j.inviter && (j.state == "wait" || j.state == "link")) { Text(stringResource(R.string.net_busy_invite), color = Sich.Amber); Gap(8) }
                OutlinedTextField(
                    value = code, onValueChange = { code = it.filter { c -> c in '0'..'9' || c == ' ' }.take(9) }, singleLine = true,
                    placeholder = { Text("1234 5678") }, enabled = !s.busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    supportingText = { Text("${digits.length} / 8", color = Sich.Dim, fontSize = 11.sp) },
                    textStyle = MaterialTheme.typography.titleLarge.copy(fontFamily = Mono),
                    shape = chamfer(8.dp), modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Sich.Sky, unfocusedBorderColor = Sich.Trace, focusedTextColor = Sich.Flare, unfocusedTextColor = Sich.Phos, cursorColor = Sich.Flare),
                )
                Gap(8)
                HudButton(stringResource(R.string.net_join_go), { sure = true }, Modifier.fillMaxWidth(),
                    enabled = !s.busy && digits.length == 8 && !(j.state == "wait" || j.state == "link"), accent = Sich.Sky, solid = true)
            }
        }
    }
    if (sure) AlertDialog(
        onDismissRequest = { sure = false }, containerColor = Sich.Ground, shape = chamfer(12.dp),
        title = { Text(stringResource(R.string.net_leave_q), color = Sich.Flare) },
        text = { Text(n.name, color = Sich.Phos) },
        confirmButton = { TextButton(onClick = { sure = false; post("net.join", JSONObject().put("code", digits)); code = "" }) { Text(stringResource(R.string.net_join_go)) } },
        dismissButton = { TextButton(onClick = { sure = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

// ---------------------------------------------------------------- MEMBERS: certify, make admin, exclude
private enum class Act { CONFIRM, ADMIN, EXCLUDE }

@Composable
fun NetMembersScreen() = NetPage(R.string.net_members, live = false) { s, post ->
    val n = s.n!!
    var pick by remember { mutableStateOf<Pair<NetMember, Act>?>(null) }
    if (n.members.isEmpty()) Empty(stringResource(R.string.net_nobody))
    for (m in n.members.sortedWith(compareByDescending<NetMember> { it.role }.thenBy { it.name })) {
        val dup = n.members.count { it.name == m.name } > 1
        Panel(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text((if (dup) "! " else "") + m.name, color = if (dup) Sich.Amber else Sich.Flare, style = MaterialTheme.typography.titleMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                StateTag(roleName(m.role), roleColor(m.role))
            }
            Fingerprint(m.fp)
            val acts = buildList {
                if (m.role == ROLE_NONE && n.role >= ROLE_ADMIN) add(Act.CONFIRM)
                if (m.role == ROLE_MEMBER && n.role == ROLE_FOUNDER) add(Act.ADMIN)
                if (m.role != ROLE_FOUNDER && n.role == ROLE_FOUNDER) add(Act.EXCLUDE)
            }
            if (acts.isNotEmpty()) {
                Gap(8)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (a in acts) HudButton(actName(a), { pick = m to a }, Modifier.weight(1f), enabled = !s.busy,
                        accent = if (a == Act.EXCLUDE) Sich.Alarm else Sich.Flare)
                }
            }
        }
    }
    pick?.let { (m, a) ->
        AlertDialog(
            onDismissRequest = { pick = null }, containerColor = Sich.Ground, shape = chamfer(12.dp),
            title = { Text(if (a == Act.EXCLUDE) stringResource(R.string.net_exclude_q) else stringResource(R.string.net_same_fp), color = if (a == Act.EXCLUDE) Sich.Alarm else Sich.Flare) },
            text = { Column { Text(m.name, color = Sich.Flare, style = MaterialTheme.typography.titleMedium); Gap(6); Fingerprint(m.fp, big = true) } },
            confirmButton = {
                TextButton(onClick = {
                    pick = null
                    when (a) {
                        Act.CONFIRM -> post("net.certify", JSONObject().put("ed", m.ed).put("role", ROLE_MEMBER))
                        Act.ADMIN -> post("net.certify", JSONObject().put("ed", m.ed).put("role", ROLE_ADMIN))
                        Act.EXCLUDE -> post("net.exclude", JSONObject().put("ed", m.ed))
                    }
                }) { Text(actName(a), color = if (a == Act.EXCLUDE) Sich.Alarm else Sich.Flare) }
            },
            dismissButton = { TextButton(onClick = { pick = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun actName(a: Act) = stringResource(when (a) { Act.CONFIRM -> R.string.net_confirm; Act.ADMIN -> R.string.net_make_admin; Act.EXCLUDE -> R.string.net_exclude })
