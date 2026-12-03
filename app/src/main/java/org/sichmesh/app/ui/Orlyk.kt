// ORLYK, the anonymous chat over the internet: contacts, adding one (an invite code or a code from someone else),
// comparing the safety numbers, and one conversation. Everything runs on the device; the app is its screen.
package org.sichmesh.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.sichmesh.app.LinkHub
import org.sichmesh.app.R
import org.sichmesh.app.data.Device
import org.sichmesh.app.data.Orlyk
import org.sichmesh.app.data.OrlykMsg
import org.sichmesh.app.data.OrlykThread
import org.sichmesh.app.data.parseOrlyk
import org.sichmesh.app.data.parseOrlykThread

@Composable
fun orlykLinkText(link: String): Pair<String, Color> = when (link) {
    "online", "online_phone" -> stringResource(R.string.orl_ok) to Sich.Flare     // the user needs to know it works, not which way
    "connecting" -> stringResource(R.string.orl_connecting) to Sich.Amber
    "off" -> stringResource(R.string.orl_off) to Sich.Dim
    "no_store" -> stringResource(R.string.orlyk_no_store) to Sich.Alarm
    else -> stringResource(R.string.orl_no_net) to Sich.Amber
}

@Composable
fun OrlykScreen(open: (Long) -> Unit) {
    LinkHub.rev.intValue
    var o by remember { mutableStateOf<Orlyk?>(null) }
    var joining by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    val rev = Device.status?.optJSONObject("orlyk")?.optLong("rev") ?: 0
    suspend fun load() { Device.call("orlyk").takeIf { it.ok }?.let { o = parseOrlyk(it.json) } }
    val pairing = o?.pair?.state.let { it == "invite_wait" || it == "invite_reply" || it == "join_wait" }
    Polling(rev, if (pairing) 1500 else 5000) { if (Device.ready) load() }
    fun post(op: String, body: JSONObject = JSONObject()) = scope.launch {
        val a = Device.call(op, body)
        if (!a.ok) snack.showSnackbar(a.error)
        load()
    }
    Scaffold(
        containerColor = Color.Transparent, contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            Column {
                val (t, c) = orlykLinkText(o?.link ?: Device.status?.optJSONObject("orlyk")?.optString("link") ?: "")
                HudHeader(stringResource(R.string.orlyk), t, c, actions = {
                    val on = o?.on ?: false
                    Switch(checked = on, onCheckedChange = { post("orlyk.set", JSONObject().put("on", it)) }, enabled = o?.ready == true,
                        colors = SwitchDefaults.colors(checkedThumbColor = Sich.Void, checkedTrackColor = Sich.Sky, checkedBorderColor = Sich.Sky,
                            uncheckedThumbColor = Sich.Trace, uncheckedTrackColor = Sich.Ground, uncheckedBorderColor = Sich.Trace))
                })
                LinkLine()
            }
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp)) {
            val x = o
            if (x == null) { item { Empty(stringResource(if (Device.ready) R.string.loading else R.string.waiting_link)) }; return@LazyColumn }
            if (!x.ready) { item { Empty(stringResource(R.string.orlyk_not_ready)) }; return@LazyColumn }
            item { PairCard(x, invite = { post("orlyk.invite") }, join = { joining = true }, cancel = { post("orlyk.cancel") }) }
            item {
                Label(stringResource(R.string.contacts_n, x.contacts.size, x.maxContacts), modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
            }
            items(x.contacts, key = { it.id }) { c ->
                Panel(Modifier.fillMaxWidth().padding(bottom = 8.dp), border = if (c.unread > 0) Sich.Sky.copy(alpha = 0.6f) else Sich.Hair,
                    onClick = { open(c.id) }, padding = PaddingValues(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Monogram(c.name.take(1).uppercase().ifEmpty { "?" }, Sich.Sky, c.unread > 0)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(c.name.ifEmpty { "#${c.id}" }, color = Sich.Flare, style = MaterialTheme.typography.titleMedium, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Text(clock(c.ts), color = Sich.Trace, style = MaterialTheme.typography.labelSmall)
                            }
                            Spacer(Modifier.height(3.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (!c.verified) { StateTag(stringResource(R.string.unverified_tag), Sich.Amber); Spacer(Modifier.width(8.dp)) }
                                Text(
                                    if (!c.verified) stringResource(R.string.not_verified) else if (c.preview.isEmpty()) stringResource(R.string.no_msgs)
                                    else (if (c.mine) stringResource(R.string.you) + ": " else "") + c.preview,
                                    color = if (!c.verified) Sich.Amber else if (c.unread > 0) Sich.Phos else Sich.Dim,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, style = MessageStyle.copy(fontSize = 14.sp), modifier = Modifier.weight(1f),
                                )
                                if (c.unread > 0) { Spacer(Modifier.width(8.dp)); CountTag(c.unread, Sich.Sky) }
                            }
                        }
                    }
                }
            }
            if (x.contacts.isEmpty()) item { Empty(stringResource(R.string.no_contacts)) }
        }
    }
    if (joining) JoinDialog(onJoin = { code -> joining = false; post("orlyk.join", JSONObject().put("code", code)) }, onDismiss = { joining = false })
}

@Composable
private fun PairCard(o: Orlyk, invite: () -> Unit, join: () -> Unit, cancel: () -> Unit) {
    val p = o.pair
    SectionCard(stringResource(R.string.add_contact), accent = Sich.Sky) {
        when (p.state) {
            "invite_wait", "invite_reply" -> {
                Text(stringResource(R.string.invite_show), color = Sich.Phos)
                Spacer(Modifier.height(10.dp))
                if (p.qr.isNotEmpty()) Qr(p.qr, Modifier.fillMaxWidth(0.62f).align(Alignment.CenterHorizontally))
                Spacer(Modifier.height(10.dp))
                val shown = if ('-' in p.code) p.code else p.code.chunked(4).joinToString(" ")     // the device sends it with its dashes
                Text(shown, color = Sich.Flare, fontFamily = Mono, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                val ctx = LocalContext.current
                var copied by remember(p.code) { mutableStateOf(false) }
                val sendText = stringResource(R.string.code_send_text, shown, p.left / 60, p.left % 60)
                val sendTitle = stringResource(R.string.code_send)
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HudButton(stringResource(if (copied) R.string.code_copied else R.string.code_copy), {
                        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("SICH ORLYK", shown))
                        copied = true
                    }, Modifier.weight(1f), accent = Sich.Sky, leading = { Icon(HudIcons.Copy, null, tint = Sich.Sky, modifier = Modifier.size(18.dp)) })
                    HudButton(sendTitle, {
                        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, sendText)
                        ctx.startActivity(Intent.createChooser(i, sendTitle))
                    }, Modifier.weight(1f), accent = Sich.Sky, leading = { Icon(HudIcons.Share, null, tint = Sich.Sky, modifier = Modifier.size(18.dp)) })
                }
                Text(stringResource(if (p.state == "invite_reply") R.string.invite_reply else R.string.invite_wait, p.left / 60, p.left % 60),
                    color = Sich.Amber, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                TextButton(onClick = cancel, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.cancel)) }
            }
            "join_wait" -> {
                Text(stringResource(R.string.join_wait, p.left / 60, p.left % 60), color = Sich.Amber)
                TextButton(onClick = cancel, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.cancel)) }
            }
            else -> {
                if (p.state == "done") Text(stringResource(R.string.pair_done), color = Sich.Flare)
                if (p.state == "failed") Text(stringResource(R.string.pair_failed), color = Sich.Alarm)
                if (p.state == "done" || p.state == "failed") Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HudButton(stringResource(R.string.invite), invite, Modifier.weight(1f), accent = Sich.Sky, solid = true)
                    HudButton(stringResource(R.string.join), join, Modifier.weight(1f), accent = Sich.Sky)
                }
            }
        }
    }
}

/** The invite as a QR code: the rows of modules the device sends ("0101..."), drawn square, black on white. */
@Composable
private fun Qr(rows: List<String>, modifier: Modifier) {
    val n = rows.size
    Canvas(modifier.aspectRatio(1f).background(Color.White).padding(10.dp)) {
        val cell = size.minDimension / n
        rows.forEachIndexed { y, row -> row.forEachIndexed { x, ch -> if (ch == '1') drawRect(Color.Black, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f)) } }
    }
}

@Composable
private fun JoinDialog(onJoin: (String) -> Unit, onDismiss: () -> Unit) {
    var code by remember { mutableStateOf("") }
    val clean = code.filter { it.isLetterOrDigit() }.uppercase()
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Sich.Ground, shape = chamfer(12.dp),
        title = { Text(stringResource(R.string.join), color = Sich.Flare) },
        text = {
            Column {
                Text(stringResource(R.string.join_how), color = Sich.Phos)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(code, { code = it.take(16) }, singleLine = true, placeholder = { Text("XXXX XXXX XXXX") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    supportingText = { Text("${clean.length} / 12") }, isError = clean.isNotEmpty() && clean.length != 12)
            }
        },
        confirmButton = { TextButton(onClick = { onJoin(clean) }, enabled = clean.length == 12) { Text(stringResource(R.string.join_go)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// ---------------------------------------------------------------- one contact
@Composable
fun OrlykThreadScreen(id: Long, back: () -> Unit) {
    LinkHub.rev.intValue
    var t by remember { mutableStateOf<OrlykThread?>(null) }
    var renaming by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val rev = Device.status?.optJSONObject("orlyk")?.optLong("rev") ?: 0
    suspend fun load() {
        val a = Device.call("orlyk.msgs", "id=$id")
        if (a.ok) {
            val n = parseOrlykThread(a.json); t = n
            Device.call("orlyk.read", JSONObject().put("id", id))
        } else if (a.status == 400) back()                    // removed (here or on the device)
    }
    Polling(rev, 4000) { if (Device.ready) load() }
    LaunchedEffect(t?.msgs?.size) { if ((t?.msgs?.size ?: 0) > 0) listState.animateScrollToItem(0) }
    fun post(op: String, body: JSONObject, after: () -> Unit = {}) = scope.launch {
        val a = Device.call(op, body.put("id", id))
        if (!a.ok) snack.showSnackbar(a.error) else { after(); load() }
    }
    val x = t
    Scaffold(
        containerColor = Color.Transparent, contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            Column {
                HudHeader(x?.name?.ifEmpty { "#$id" } ?: "…",
                    if (x == null) null else if (!x.verified) stringResource(R.string.not_verified) else if (x.heard > 0) stringResource(R.string.heard_at, clock(x.heard)) else stringResource(R.string.verified),
                    if (x?.verified == false) Sich.Amber else Sich.Dim, back = back, actions = {
                        HudIconButton(onClick = { renaming = true }, enabled = x != null) { Icon(HudIcons.Edit, stringResource(R.string.rename), tint = Sich.Phos, modifier = Modifier.size(18.dp)) }
                        HudIconButton(onClick = { removing = true }, enabled = x != null) { Icon(HudIcons.Trash, stringResource(R.string.remove), tint = Sich.Phos, modifier = Modifier.size(18.dp)) }
                    })
                LinkLine()
            }
        },
        bottomBar = {
            if (x?.verified == true) Box(Modifier.navigationBarsPadding().imePadding()) {
                Composer(x.maxBytes, Device.ready, stringResource(R.string.message_hint)) { text -> post("orlyk.send", JSONObject().put("text", text)) }
            }
        },
    ) { pad ->
        if (x != null && !x.verified) Verify(x, Modifier.padding(pad)) { name -> post("orlyk.verify", JSONObject().put("name", name)) }
        else LazyColumn(Modifier.fillMaxSize().padding(pad), state = listState, reverseLayout = true, contentPadding = PaddingValues(12.dp)) {
            items(x?.msgs.orEmpty().reversed()) { m -> OrlykBubble(m) }
            if (x != null && x.msgs.isEmpty()) item { Empty(stringResource(R.string.no_msgs_yet)) }
        }
    }
    if (renaming && x != null) NameDialog(stringResource(R.string.rename), x.name, onOk = { renaming = false; post("orlyk.rename", JSONObject().put("name", it)) }, onDismiss = { renaming = false })
    if (removing && x != null) AlertDialog(
        onDismissRequest = { removing = false }, containerColor = Sich.Ground, shape = chamfer(12.dp),
        title = { Text(stringResource(R.string.remove_q, x.name), color = Sich.Flare) },
        text = { Text(stringResource(R.string.remove_note)) },
        confirmButton = { TextButton(onClick = { removing = false; post("orlyk.remove", JSONObject()) { back() } }) { Text(stringResource(R.string.remove), color = Sich.Alarm) } },
        dismissButton = { TextButton(onClick = { removing = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Before the first message: both people compare the safety numbers (on the phone or in person), then give a name. */
@Composable
private fun Verify(t: OrlykThread, modifier: Modifier, onOk: (String) -> Unit) {
    var name by remember(t.id) { mutableStateOf(t.name) }
    Column(modifier.fillMaxSize().padding(20.dp)) {
        Label(stringResource(R.string.verify_title), color = Sich.Sky)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.verify_how), color = Sich.Phos)
        Spacer(Modifier.height(20.dp))
        Box(Modifier.fillMaxWidth().brackets(Sich.Trace, 14.dp).padding(vertical = 22.dp), contentAlignment = Alignment.Center) {
            Text(t.sas, fontFamily = Mono, fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Sich.Sky, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(20.dp))
        OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.contact_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            isError = name.toByteArray().size > 23, supportingText = { Text("${name.toByteArray().size} / 23") })
        Spacer(Modifier.height(12.dp))
        HudButton(stringResource(R.string.verify_ok), { onOk(name.trim()) }, Modifier.fillMaxWidth().height(52.dp),
            enabled = name.isNotBlank() && name.toByteArray().size <= 23, accent = Sich.Sky, solid = true,
            leading = { Icon(HudIcons.Check, null, tint = Sich.Void, modifier = Modifier.size(20.dp)) })
        Spacer(Modifier.height(10.dp))
        Text(stringResource(R.string.verify_warn), color = Sich.Dim, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun OrlykBubble(m: OrlykMsg) {
    Bubble(m.mine, accent = Sich.Sky) {
        Text(m.text, style = MessageStyle, color = if (m.mine) Sich.Sky else Sich.Phos)
        Spacer(Modifier.height(4.dp))
        Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(clock(m.ts), color = Sich.Trace, style = MaterialTheme.typography.labelSmall)
            if (m.mine) {
                val (s, c) = when (m.st) { 0 -> "◷" to Sich.Amber; 1 -> "✓" to Sich.Dim; 2 -> "✓✓" to Sich.Sky; 3 -> "✕" to Sich.Alarm; else -> "" to Sich.Dim }
                Text(s, color = c, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onOk: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial) }
    val ok = name.isNotBlank() && name.toByteArray().size <= 23
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Sich.Ground, shape = chamfer(12.dp),
        title = { Text(title, color = Sich.Flare) },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, isError = !ok, supportingText = { Text("${name.toByteArray().size} / 23") }) },
        confirmButton = { TextButton(onClick = { onOk(name.trim()) }, enabled = ok) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
