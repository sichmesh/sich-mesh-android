// LoRa chat: the conversations (the common channel and direct messages), and one conversation.
package org.sichmesh.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.sichmesh.app.LinkHub
import org.sichmesh.app.R
import org.sichmesh.app.data.ChatMsg
import org.sichmesh.app.data.ChatStatus
import org.sichmesh.app.data.ChatThread
import org.sichmesh.app.data.Chats
import org.sichmesh.app.data.Conv
import org.sichmesh.app.data.Device
import org.sichmesh.app.data.Node
import org.sichmesh.app.data.PEER_ALL
import org.sichmesh.app.data.PEER_OPEN
import org.sichmesh.app.data.parseChats
import org.sichmesh.app.data.parseNodes
import org.sichmesh.app.data.parseThread

@Composable
private fun peerTitle(peer: String, name: String) = when (peer) {
    PEER_OPEN -> stringResource(R.string.channel_open)
    PEER_ALL -> name.ifEmpty { stringResource(R.string.channel_all) }          // our network's channel: the network's name
    else -> name.ifEmpty { peer }
}

/** A square with cut corners and the first letter: the avatar of a conversation. */
@Composable
fun Monogram(text: String, color: Color, lit: Boolean = false) {
    val s = chamfer(7.dp)
    Box(Modifier.size(44.dp).clip(s).background(if (lit) Sich.Raised else Sich.Ground).border(1.dp, if (lit) color else Sich.Hair, s), contentAlignment = Alignment.Center) {
        Text(text, color = color, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

/** The same frame with an icon: a closed lock = our network's channel, an open one = the open network. */
@Composable
private fun IconMonogram(icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, lit: Boolean) {
    val s = chamfer(7.dp)
    Box(Modifier.size(44.dp).clip(s).background(if (lit) Sich.Raised else Sich.Ground).border(1.dp, if (lit) color else Sich.Hair, s), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = color, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun ConvAvatar(c: Conv, lit: Boolean) = when (c.peer) {
    PEER_ALL -> IconMonogram(HudIcons.Lock, Sich.Flare, lit)
    PEER_OPEN -> IconMonogram(HudIcons.Unlock, Sich.Dim, lit)
    else -> Monogram(c.name.take(1).uppercase().ifEmpty { "?" }, Sich.Flare, lit)
}

@Composable
fun ChatsScreen(open: (String) -> Unit) {
    LinkHub.rev.intValue
    var chats by remember { mutableStateOf<Chats?>(null) }
    var picking by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Conv?>(null) }
    val scope = rememberCoroutineScope()
    val unread = Device.status?.optJSONObject("lora")?.optInt("unread") ?: 0
    Polling(unread, 4000) { if (Device.ready) Device.call("chats").takeIf { it.ok }?.let { chats = parseChats(it.json) } }
    Scaffold(
        containerColor = Color.Transparent, contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = { Column { HudHeader(stringResource(R.string.tab_chats), loraLine(), actions = {
            HudIconButton(onClick = { picking = true }) { Icon(HudIcons.Plus, stringResource(R.string.new_chat), tint = Sich.Flare, modifier = Modifier.size(20.dp)) }
        }); LinkLine() } },
    ) { pad ->
        val list = chats?.list.orEmpty().let { l ->                          // the device's order: open network, our channel, personal
            if (l.none { it.peer == PEER_ALL }) l.toMutableList().apply { add(if (l.firstOrNull()?.peer == PEER_OPEN) 1 else 0, Conv(PEER_ALL, "", 0, 0, 0, false, 0, 0, "")) } else l
        }
        val founder = chats?.founder ?: false
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, key = { it.peer }) { c -> ConvRow(c, founder, longClick = { deleting = c }) { open(c.peer) } }
            if (chats == null) item { Empty(stringResource(if (Device.ready) R.string.loading else R.string.waiting_link)) }
        }
    }
    if (picking) NodePicker(chats?.list?.firstOrNull { it.peer == PEER_ALL }?.name.orEmpty(), onPick = { picking = false; open(it) }, onDismiss = { picking = false })
    // a long press: a personal chat is deleted, a channel's history cleared (on the device, the only place it is kept)
    deleting?.let { c ->
        val channel = c.peer == PEER_ALL || c.peer == PEER_OPEN
        AlertDialog(
            onDismissRequest = { deleting = null }, containerColor = Sich.Ground, shape = chamfer(12.dp),
            title = { Text(stringResource(if (channel) R.string.chat_clear_q else R.string.chat_delete_q), color = Sich.Flare) },
            text = { Text(peerTitle(c.peer, c.name)) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    scope.launch {
                        if (Device.call("chat.delete", JSONObject().put("peer", c.peer)).ok)
                            Device.call("chats").takeIf { it.ok }?.let { chats = parseChats(it.json) }
                    }
                }) { Text(stringResource(if (channel) R.string.chat_clear else R.string.chat_delete), color = Sich.Alarm) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun ConvRow(c: Conv, founder: Boolean, longClick: () -> Unit, click: () -> Unit) {
    val lit = c.unread > 0
    Panel(Modifier.fillMaxWidth(), border = if (lit) Sich.Trace else Sich.Hair, onClick = click, padding = PaddingValues(12.dp), onLongClick = longClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ConvAvatar(c, lit)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(peerTitle(c.peer, c.name), color = Sich.Flare, style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(clock(c.ts), color = if (lit) Sich.Phos else Sich.Trace, style = MaterialTheme.typography.labelSmall)
                }
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val pv = when {
                        c.count == 0 && c.peer == PEER_ALL -> stringResource(R.string.channel_net_sub, stringResource(if (founder) R.string.chan_created else R.string.chan_joined))
                        c.count == 0 && c.peer == PEER_OPEN -> stringResource(R.string.channel_open_sub)
                        c.count == 0 -> stringResource(R.string.no_msgs)
                        c.kind == 1 -> stringResource(R.string.voice_short, c.durMs / 1000.0)
                        else -> c.preview
                    }
                    Text((if (c.mine && c.count > 0) stringResource(R.string.you) + ": " else "") + pv,
                        color = if (lit) Sich.Phos else Sich.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MessageStyle.copy(fontSize = 14.sp), modifier = Modifier.weight(1f))
                    if (lit) { Spacer(Modifier.width(8.dp)); CountTag(c.unread) }
                }
            }
        }
    }
}

@Composable
private fun loraLine(): String {
    val l = Device.status?.optJSONObject("lora") ?: return ""
    if (!l.optBoolean("on")) return stringResource(R.string.lora_off)
    return "%.3f MHz · SF%d · %s".format(l.optDouble("freq"), l.optInt("sf"), stringResource(R.string.nodes, l.optInt("nodes")))
}

/** Choose who to write to: the common channel or a node the device has heard. */
@Composable
fun NodePicker(netName: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var nodes by remember { mutableStateOf<List<Node>?>(null) }
    LaunchedEffect(Unit) { Device.call("nodes").takeIf { it.ok }?.let { nodes = parseNodes(it.json).list.sortedBy { n -> n.age } } }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Sich.Ground, shape = chamfer(12.dp),
        title = { Text(stringResource(R.string.new_chat).uppercase(), color = Sich.Flare, style = MaterialTheme.typography.titleLarge) },
        text = {
            LazyColumn(Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    Panel(Modifier.fillMaxWidth(), fill = Sich.Void, onClick = { onPick(PEER_ALL) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(HudIcons.Lock, null, tint = Sich.Flare, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(peerTitle(PEER_ALL, netName), color = Sich.Flare, style = MaterialTheme.typography.titleMedium)
                        }
                        Text(stringResource(R.string.channel_net), color = Sich.Dim, style = MaterialTheme.typography.bodySmall)
                    }
                }
                items(nodes.orEmpty(), key = { it.id }) { n ->
                    Panel(Modifier.fillMaxWidth(), fill = Sich.Void, onClick = { onPick(n.id) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(n.name, color = Sich.Phos, style = MaterialTheme.typography.titleMedium)
                                Text("${n.id} · ${ago(n.age)}", color = Sich.Dim, style = MaterialTheme.typography.bodySmall)
                            }
                            Bars(n.rssi, signalColor(n.rssi, n.snr))
                        }
                    }
                }
                if (nodes?.isEmpty() == true) item { Text(stringResource(R.string.no_nodes), color = Sich.Dim, modifier = Modifier.padding(vertical = 12.dp)) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel).uppercase(), color = Sich.Phos, style = MaterialTheme.typography.labelLarge) } },
    )
}

// ---------------------------------------------------------------- one conversation
@Composable
fun ThreadScreen(peer: String, back: () -> Unit) {
    LinkHub.rev.intValue
    var thread by remember { mutableStateOf<ChatThread?>(null) }
    var older by remember { mutableStateOf<List<ChatMsg>>(emptyList()) }
    var rev by remember { mutableStateOf(-1L) }
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    suspend fun reload() {
        val a = Device.call("chat", "peer=$peer")
        if (!a.ok) return
        val t = parseThread(a.json)
        if (t.rev != rev || thread == null) {
            thread = t; rev = t.rev
            if (t.msgs.any { !it.mine }) Device.call("chat.read", JSONObject().put("peer", peer))
        }
    }
    // the conversation's revision changes with every new message or status: poll the light "chats" list for it
    Polling(peer, 2500) {
        if (!Device.ready) return@Polling
        val c = Device.call("chats")
        val r = if (c.ok) c.json.optLong("rev") else -2
        if (r != rev) reload()
    }
    val all = older + thread?.msgs.orEmpty()
    LaunchedEffect(all.size) { if (all.isNotEmpty()) listState.animateScrollToItem(0) }
    val sendFail = stringResource(R.string.send_failed)
    Scaffold(
        containerColor = Color.Transparent, contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            Column {
                val t = thread
                val sub = when {
                    peer == PEER_ALL -> stringResource(R.string.channel_net)
                    peer == PEER_OPEN -> stringResource(R.string.channel_open_sub)
                    t?.heardAgo != null -> stringResource(R.string.heard_rssi, ago(t.heardAgo), t.rssi ?: 0)
                    else -> peer
                }
                HudHeader(peerTitle(peer, t?.name ?: ""), sub, back = back)
                LinkLine()
            }
        },
        bottomBar = {
            if (peer != PEER_OPEN) Box(Modifier.navigationBarsPadding().imePadding()) {               // the open network: receive only
                Composer(thread?.maxBytes ?: 200, Device.ready, stringResource(R.string.message_hint)) { text ->
                    scope.launch {
                        val a = Device.call("chat.send", JSONObject().put("peer", peer).put("text", text))
                        if (a.ok) reload() else snack.showSnackbar("$sendFail: ${a.error}")
                    }
                }
            }
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad), state = listState, reverseLayout = true,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        ) {
            items(all.reversed(), key = { "${it.index}-${it.id}" }) { m -> ChatBubble(m, peer == PEER_ALL || peer == PEER_OPEN) }
            val t = thread
            if (t != null && t.start > 0 && older.isEmpty()) item {
                TextButton(onClick = {
                    scope.launch {
                        val a = Device.call("chat", "peer=$peer&before=${t.start}")
                        if (a.ok) older = parseThread(a.json).msgs
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.older).uppercase(), color = Sich.Phos, style = MaterialTheme.typography.labelLarge) }
            }
            if (t != null && all.isEmpty()) item { Empty(stringResource(R.string.no_msgs_yet)) }
        }
    }
}

@Composable
private fun ChatBubble(m: ChatMsg, showSender: Boolean) {
    val scope = rememberCoroutineScope()
    Bubble(m.mine) {
        if (showSender && !m.mine) Text(m.from, color = Sich.Dim, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(bottom = 2.dp))
        if (m.voice) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.voice_long, m.durMs / 1000.0), style = MessageStyle, color = if (m.mine) Sich.Flare else Sich.Phos, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(8.dp))
                if (m.mine || m.done >= m.pkts) {
                    if (Device.has("voice")) HudIconButton(onClick = { scope.launch { Device.call("voice.play", JSONObject().put("id", m.id)) } }) {   // no speaker: nothing to press
                        Icon(HudIcons.Play, stringResource(R.string.play_on_device), tint = Sich.Flare, modifier = Modifier.size(18.dp))
                    }
                } else Text("${m.done}/${m.pkts}", color = Sich.Dim, style = MaterialTheme.typography.labelSmall)
            }
        } else Text(m.text, style = MessageStyle, color = if (m.mine) Sich.Flare else Sich.Phos)
        Spacer(Modifier.height(4.dp))
        Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!m.mine && m.rssi != null) Text(
                "${m.rssi} dBm" + (m.snr?.let { " · %.1f".format(it) } ?: "") + (m.hops?.let { if (it > 0) " · ${stringResource(R.string.hops, it)}" else "" } ?: ""),
                color = Sich.Trace, style = MaterialTheme.typography.labelSmall,
            )
            Text(clock(m.ts), color = Sich.Trace, style = MaterialTheme.typography.labelSmall)
            if (m.mine) LoraTicks(m.st)
        }
    }
}

@Composable
private fun LoraTicks(st: Int) {
    val (t, c) = when (st) {
        ChatStatus.QUEUED, ChatStatus.SENDING -> "◷" to Sich.Amber
        ChatStatus.SENT -> "✓" to Sich.Dim
        ChatStatus.DELIVERED -> "✓✓" to Sich.Flare
        ChatStatus.FAILED -> "✕" to Sich.Alarm
        else -> "" to Sich.Dim
    }
    Text(t, color = c, fontSize = 12.sp, fontWeight = FontWeight.Bold)
}
