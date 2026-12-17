package com.fauxx.we.pledge.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.fauxx.R
import com.fauxx.we.pledge.PledgeRow
import com.fauxx.we.pledge.Pledges
import java.text.DateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

/** The We tab's "Count me in when enough join" section. */
@Composable
fun PledgeSection(vm: PledgeViewModel = hiltViewModel()) {
    val rows by vm.rows.collectAsState()
    val now by vm.now.collectAsState()
    val busy by vm.busy.collectAsState()
    val settings by vm.settings.collectAsState()
    val problems by vm.createProblems.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(vm) {
        vm.messages.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AddCard(adding = PledgeViewModel.ADDING in busy, onAdd = vm::add)
        StartCard(
            creating = PledgeViewModel.CREATING in busy,
            problems = problems,
            relayCount = settings.relays.size,
            onClear = vm::clearProblems,
            onCreate = vm::create,
        )
        rows.forEach { row -> CampaignCard(row, now, row.campaign.id in busy, vm) }
        RelayCard(settings, vm)
    }
}

// ---------------------------------------------------------------- add by code

@Composable
private fun AddCard(adding: Boolean, onAdd: (String, () -> Unit) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("A pledge here only counts once enough people make it. Nobody acts until the number is reached, and each phone counts for itself from the relays.")
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Paste a campaign code or pledge codes") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = { onAdd(text) { text = "" } }, enabled = text.isNotBlank() && !adding) {
                Text(if (adding) "Adding…" else "Add")
            }
        }
    }
}

// ---------------------------------------------------------------- start a campaign

@Composable
private fun StartCard(
    creating: Boolean,
    problems: List<String>,
    relayCount: Int,
    onClear: () -> Unit,
    onCreate: (Pledges.Template, String, String, String, Int, Long, Long, Boolean, () -> Unit) -> Unit,
) {
    val context = LocalContext.current
    var open by rememberSaveable { mutableStateOf(false) }
    var templateId by rememberSaveable { mutableStateOf(Pledges.Template.BOYCOTT.id) }
    var target by rememberSaveable { mutableStateOf("") }
    var title by rememberSaveable { mutableStateOf("") }
    var titleEdited by rememberSaveable { mutableStateOf(false) }
    var action by rememberSaveable { mutableStateOf("") }
    var actionEdited by rememberSaveable { mutableStateOf(false) }
    var needed by rememberSaveable { mutableStateOf("100") }
    var gather by rememberSaveable { mutableStateOf("14") }
    var after by rememberSaveable { mutableStateOf("3") }
    var tokens by rememberSaveable { mutableStateOf(false) }
    val template = Pledges.Template.of(templateId) ?: Pledges.Template.BOYCOTT

    fun refill() {
        val name = target.trim().ifEmpty { "…" }
        if (!titleEdited) title = template.title(name)
        if (!actionEdited) action = template.action(name)
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!open) {
                OutlinedButton(onClick = { open = true; refill() }) { Text("Start a campaign") }
                return@Column
            }
            Text("Start a campaign", fontWeight = FontWeight.SemiBold)
            Pledges.Template.entries.forEach { t ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = t == template, onClick = {
                        templateId = t.id
                        val name = target.trim().ifEmpty { "…" }
                        if (!titleEdited) title = t.title(name)
                        if (!actionEdited) action = t.action(name)
                    })
                    Text(t.label + if (t.risky) " (read the risks)" else "")
                }
            }
            Text(template.note, style = MaterialTheme.typography.bodySmall)
            template.source?.let { url -> TextButton(onClick = { context.open(url) }) { Text("Source") } }
            OutlinedTextField(
                value = target,
                onValueChange = { target = it.take(Pledges.LIMIT_TARGET); refill() },
                label = { Text("Aimed at (a company, bank or landlord)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(Pledges.LIMIT_TITLE); titleEdited = true },
                label = { Text("Title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = action,
                onValueChange = { action = it.take(Pledges.LIMIT_ACTION); actionEdited = true },
                label = { Text("What everyone does") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            NumberField(needed, { needed = it }, "How many have to join")
            NumberField(gather, { gather = it }, "Days to gather pledges")
            NumberField(after, { after = it }, "Start, days after the last day (0 = that day)")
            val dates = campaignDates(gather.toIntOrNull(), after.toIntOrNull())
            dates?.let { (reachBy, startOn) ->
                Text("Counting ends ${fmtDate(reachBy)}. If enough join, it starts ${fmtDate(startOn)}.",
                    style = MaterialTheme.typography.bodySmall)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = tokens, onCheckedChange = { tokens = it })
                Text("One pledge per member. For a group whose members know each other: you hand each member a token.")
            }
            if (relayCount < Pledges.MIN_RELAYS) {
                Text("Only $relayCount relays are set. With fewer than ${Pledges.MIN_RELAYS}, one relay going down changes the count more.",
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            problems.forEach { Text(it, color = MaterialTheme.colorScheme.error) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val n = needed.toIntOrNull() ?: 0
                        val (reachBy, startOn) = dates ?: (0L to 0L)
                        onCreate(template, title, target, action, n, reachBy, startOn, tokens) {
                            open = false
                            target = ""; titleEdited = false; actionEdited = false; tokens = false
                        }
                    },
                    enabled = !creating && dates != null,
                ) { Text(if (creating) "Starting…" else "Start it") }
                TextButton(onClick = { open = false; onClear() }) { Text("Cancel") }
            }
        }
    }
}

@Composable
private fun NumberField(value: String, onChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter { it.isDigit() }.take(7)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Last second to count, and the start day's first second, in this phone's time zone. */
private fun campaignDates(gather: Int?, after: Int?): Pair<Long, Long>? {
    if (gather == null || after == null || gather !in 1..365 || after !in 0..365) return null
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val reachBy = today.plusDays(gather.toLong() + 1).atStartOfDay(zone).toEpochSecond() - 1
    val startOn = today.plusDays(gather.toLong() + after).atStartOfDay(zone).toEpochSecond()
    return reachBy to startOn
}

// ---------------------------------------------------------------- one campaign

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun CampaignCard(row: PledgeRow, now: Long, busy: Boolean, vm: PledgeViewModel) {
    val context = LocalContext.current
    val c = row.campaign
    val s = row.stored
    val id = c.id
    val phase = row.phase(now)
    val threshold = maxOf(c.needed, s.myNumber ?: 0)
    var joining by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(c.title, fontWeight = FontWeight.SemiBold)
            Text("${c.template.label} · ${c.target}" + if (s.mine == true) " · started on this phone" else "",
                style = MaterialTheme.typography.bodySmall)
            Text(c.action)

            val t = row.tally
            Text(
                when {
                    t == null -> "Not counted yet"
                    c.tokens -> "${t.counted} of ${c.needed} joined"
                    else -> "About ${t.counted} of ${c.needed} joined"
                },
                style = MaterialTheme.typography.titleMedium,
            )
            val details = buildList {
                s.checkedAt?.let { add("Counted ${fmtTime(it)}, ${s.answered ?: 0} of ${s.asked ?: 0} relays answered") }
                if (t != null && t.withdrawn > 0) add("${t.withdrawn} taken back")
                if (t != null && t.rejected > 0) add("${t.rejected} left out")
                if (!c.tokens) add("anyone can add pledges, so this count can run high")
            }
            if (details.isNotEmpty()) Text(details.joinToString(". ") + ".", style = MaterialTheme.typography.bodySmall)

            Text(
                when (phase) {
                    Pledges.Phase.GATHERING -> "Counting until ${fmtDate(c.reachBy)}. If it reaches $threshold, it starts ${fmtDate(c.startOn)}."
                    Pledges.Phase.REACHED -> "Enough joined. It starts ${fmtDate(c.startOn)}."
                    Pledges.Phase.GO -> "Started ${fmtDate(c.startOn)}. ${t?.didIt ?: 0} say they did it."
                    Pledges.Phase.AFTER -> "Ran from ${fmtDate(c.startOn)}. ${t?.didIt ?: 0} said they did it."
                    Pledges.Phase.NOT_REACHED -> "It didn't reach $threshold by ${fmtDate(c.reachBy)}. Nobody has to act."
                },
            )
            if (row.pledged) {
                Text("You're in. ${s.pledgeRelays ?: 0} relays took your pledge." + if (s.didIt == true) " You said you did it." else "",
                    fontWeight = FontWeight.SemiBold)
            }
            s.myNumber?.let { Text("Your own number: you act only once $it have joined.", style = MaterialTheme.typography.bodySmall) }

            if (c.tokens) TokenBlock(row, busy, vm)

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val open = phase == Pledges.Phase.GATHERING && now <= c.reachBy
                if (!row.pledged && open) {
                    Button(onClick = { joining = true }, enabled = !busy && (!c.tokens || row.hasToken || row.organizer)) {
                        Text("Count me in")
                    }
                }
                if (row.pledged && open) {
                    OutlinedButton(onClick = { vm.takeBack(id) }, enabled = !busy) { Text("Take back") }
                }
                if (row.pledged && (phase == Pledges.Phase.GO || phase == Pledges.Phase.AFTER) && s.didIt != true) {
                    Button(onClick = { vm.didIt(id) }, enabled = !busy) { Text("I did it") }
                }
                OutlinedButton(onClick = { vm.refresh(id) }, enabled = !busy) { Text(if (busy) "Working…" else "Count now") }
                if (row.pledged && (s.pledgeRelays ?: 0) < 3) {
                    TextButton(onClick = { vm.resend(id) }, enabled = !busy) { Text("Send again") }
                }
                TextButton(onClick = { vm.campaignCode(id)?.let { copy(context, "Campaign", it) } }) { Text("Copy campaign code") }
                if (row.pledged) {
                    TextButton(onClick = { vm.myCode(id)?.let { copy(context, "Pledge", it) } }) { Text("Copy my pledge code") }
                }
                TextButton(onClick = { reading = true }) { Text("Read before joining") }
                TextButton(onClick = { removing = true }) { Text("Remove") }
            }
            MyNumber(s.myNumber) { vm.setMyNumber(id, it) }
        }
    }

    if (joining || reading) {
        var ticked by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { joining = false; reading = false },
            title = { Text(c.template.label) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(c.template.note)
                    c.template.source?.let { url -> TextButton(onClick = { context.open(url) }) { Text("Source") } }
                    if (joining && c.template.risky) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = ticked, onCheckedChange = { ticked = it })
                            Text("I've read this, and it's my choice.")
                        }
                    }
                }
            },
            confirmButton = {
                if (joining) {
                    Button(
                        onClick = { joining = false; vm.pledge(id) },
                        enabled = !c.template.risky || ticked,
                    ) { Text("Count me in") }
                } else {
                    TextButton(onClick = { reading = false }) { Text("Close") }
                }
            },
            dismissButton = if (joining) {
                { TextButton(onClick = { joining = false }) { Text("Not now") } }
            } else null,
        )
    }

    if (removing) {
        AlertDialog(
            onDismissRequest = { removing = false },
            title = { Text("Remove from this phone?") },
            text = {
                Text(if (row.pledged) "Your pledge stays on the relays and keeps counting. Take it back first if you want it out of the count." else "You can add it again from its code.")
            },
            confirmButton = { Button(onClick = { removing = false; vm.remove(id) }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { removing = false }) { Text("Keep") } },
        )
    }
}

@Composable
private fun TokenBlock(row: PledgeRow, busy: Boolean, vm: PledgeViewModel) {
    val context = LocalContext.current
    val id = row.campaign.id
    var text by rememberSaveable(id) { mutableStateOf("") }
    when {
        row.organizer -> {
            Text("You hand out the tokens. Sign one request for each person you know is a member. You can't see which pledge is whose.",
                style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(
                value = text, onValueChange = { text = it }, minLines = 2,
                label = { Text("Paste token requests") }, modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = {
                vm.answerRequests(id, text) { answers -> copy(context, "Token answers", answers); text = "" }
            }, enabled = text.isNotBlank() && !busy) { Text("Sign and copy answers") }
        }
        row.hasToken -> Text("You have a member token for this campaign.", style = MaterialTheme.typography.bodySmall)
        else -> {
            Text("This campaign counts one pledge per member. Send a token request to the organizer, then paste their answer here.",
                style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { vm.tokenRequest(id) { copy(context, "Token request", it) } }, enabled = !busy) {
                Text(if (row.waitingForToken) "Copy my token request again" else "Copy a token request")
            }
            if (row.waitingForToken) {
                OutlinedTextField(
                    value = text, onValueChange = { text = it }, minLines = 2,
                    label = { Text("Paste the organizer's answer") }, modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = { vm.acceptToken(id, text) { text = "" } }, enabled = text.isNotBlank() && !busy) {
                    Text("Save token")
                }
            }
        }
    }
}

@Composable
private fun MyNumber(current: Int?, onSave: (Int?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var value by remember(current) { mutableStateOf(current?.toString().orEmpty()) }
    if (!open) {
        TextButton(onClick = { open = true }) { Text(if (current == null) "Set my own number" else "Change my own number") }
        return
    }
    NumberField(value, { value = it }, "I act only once this many have joined")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { onSave(value.toIntOrNull()); open = false }) { Text("Save") }
        TextButton(onClick = { onSave(null); open = false }) { Text("Clear") }
    }
}

// ---------------------------------------------------------------- relays

@Composable
private fun RelayCard(settings: PledgeSettings, vm: PledgeViewModel) {
    var open by rememberSaveable { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!open) {
                TextButton(onClick = { open = true }) { Text("Relays and Orbot (${settings.relays.size} relays)") }
                return@Column
            }
            var text by remember(settings.relays) { mutableStateOf(settings.relays.joinToString("\n")) }
            Text("Pledges go to every relay here and to the ones a campaign names. Keep at least ${Pledges.MIN_RELAYS}, so one relay going down or dropping pledges changes little.",
                style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(
                value = text, onValueChange = { text = it }, minLines = 4,
                label = { Text("Relays, one per line (wss://)") }, modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.setRelays(text) }) { Text("Save") }
                TextButton(onClick = { vm.resetRelays() }) { Text("Use the defaults") }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Switch(checked = settings.orbot, onCheckedChange = { vm.setOrbot(it) })
                Text("Send through Orbot (Tor). Orbot has to be running.")
            }
            TextButton(onClick = { open = false }) { Text("Close") }
        }
    }
}

// ---------------------------------------------------------------- helpers

private fun fmtDate(seconds: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(seconds * 1000))

private fun fmtTime(seconds: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(seconds * 1000))

private fun Context.open(url: String) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

private fun copy(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, context.getString(R.string.we_copied), Toast.LENGTH_SHORT).show()
}
