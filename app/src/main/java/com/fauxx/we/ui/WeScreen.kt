package com.fauxx.we.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.fauxx.data.querybank.CategoryPool
import com.fauxx.ui.components.ScreenHeader
import com.fauxx.we.group.GroupThemes
import com.fauxx.we.letters.Broker
import com.fauxx.we.letters.LetterStatus
import com.fauxx.we.letters.MemberDetails
import com.fauxx.we.letters.OptOutLetters
import com.fauxx.we.letters.PrivacyLaw
import com.fauxx.we.links.LinkCleaner
import com.fauxx.we.setup.SetupSection
import com.fauxx.R
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import java.text.DateFormat
import java.util.Date

/** The We tab: group mode, setup checklist, proof scoreboard and opt-out letters. */
@Composable
fun WeScreen(
    onOpenTargeting: () -> Unit,
    viewModel: WeViewModel = hiltViewModel(),
) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResume() }

    val group by viewModel.groupState.collectAsState()
    val activity by viewModel.groupActivity.collectAsState()
    val joinError by viewModel.joinError.collectAsState()
    val setup by viewModel.setup.collectAsState()
    val scoreboard by viewModel.scoreboard.collectAsState()
    val brokers by viewModel.brokers.collectAsState()
    val member by viewModel.member.collectAsState()
    val now by viewModel.now.collectAsState()
    val memberLaw by viewModel.memberLaw.collectAsState()
    val linkListAt by viewModel.linkListDownloadedAt.collectAsState()
    val linkListBusy by viewModel.linkListBusy.collectAsState()
    var openSections by rememberSaveable { mutableStateOf(setOf<SetupSection>()) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { ScreenHeader(title = "We", modifier = Modifier.padding(top = 16.dp)) }

        item { SectionTitle("Group") }
        item {
            GroupCard(
                state = group,
                activity = activity,
                joinError = joinError,
                onJoin = viewModel::join,
                onLeave = viewModel::leave,
            )
        }

        item { SectionTitle("Clean a link") }
        item {
            LinkCleanerCard(
                downloadedAt = linkListAt,
                busy = linkListBusy,
                clean = viewModel::cleanLinks,
                onDownload = viewModel::downloadLinkList,
                onRemove = viewModel::removeLinkList,
            )
        }

        item { SectionTitle("Setup") }
        items(setup.filter { it.item.section == SetupSection.PHONE }, key = { it.item.id }) { row ->
            SetupCard(row = row, onTick = { viewModel.setTicked(row.item.id, it) })
        }
        for (section in listOf(SetupSection.AI_TRAINING, SetupSection.SMART_TV)) {
            val rows = setup.filter { it.item.section == section }
            item(key = "section-${section.name}") {
                SetupSectionHeader(section, rows, expanded = section in openSections) {
                    openSections = if (section in openSections) openSections - section else openSections + section
                }
            }
            if (section in openSections) {
                items(rows, key = { it.item.id }) { row ->
                    SetupCard(row = row, onTick = { viewModel.setTicked(row.item.id, it) })
                }
            }
        }

        item { SectionTitle("Scoreboard") }
        item { ScoreboardCard(scoreboard, onOpenTargeting) }

        item { SectionTitle("Opt-out letters") }
        item { MemberCard(member, memberLaw, viewModel.allLaws, viewModel::saveMember, viewModel::setRegion) }
        items(brokers, key = { it.id }) { broker ->
            BrokerCard(
                broker = broker,
                law = viewModel.lawFor(broker),
                member = member,
                now = now,
                onSent = { viewModel.markSent(broker.id) },
                onExtended = { viewModel.markExtended(broker.id, it) },
                onAnswered = { viewModel.markAnswered(broker.id, it) },
                onRemove = { viewModel.removeBroker(broker.id) },
            )
        }
        item { AddBrokerCard(enabled = memberLaw != null, onAdd = viewModel::addBroker) }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 8.dp))
}

private fun CategoryPool.label(): String =
    name.lowercase().split('_').joinToString(" ").replaceFirstChar { it.uppercase() }

private fun fmt(millis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(millis))

private fun fmtDate(millis: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(millis))

private fun Context.open(url: String) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

// ---------------------------------------------------------------- Group

@Composable
private fun GroupCard(
    state: com.fauxx.we.group.GroupState,
    activity: GroupActivity?,
    joinError: Boolean,
    onJoin: (String) -> Unit,
    onLeave: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val plan = state.plan
            if (!state.joined || plan == null) {
                var phrase by rememberSaveable { mutableStateOf("") }
                var show by remember { mutableStateOf(false) }
                Text("Everyone with the same group phrase pushes the same themes each week. Each phone picks its own share, timing and wording. Nothing leaves this phone.")
                OutlinedTextField(
                    value = phrase,
                    onValueChange = { phrase = it },
                    label = { Text("Group phrase") },
                    singleLine = true,
                    visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = { TextButton(onClick = { show = !show }) { Text(if (show) "Hide" else "Show") } },
                    isError = joinError,
                    supportingText = if (joinError) {
                        { Text("At least ${GroupThemes.MIN_PHRASE_LENGTH} characters") }
                    } else null,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (phrase.isNotBlank()) {
                    Text("Code: ${GroupThemes.groupCode(phrase)}", style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onJoin(phrase) }, enabled = phrase.isNotBlank()) { Text("Join") }
                    OutlinedButton(onClick = { onJoin(GroupThemes.PUBLIC_PHRASE) }) { Text("Join the public calendar") }
                }
                Text("The public calendar is one shared plan for everyone using the app, so groups add up instead of pulling apart.",
                    style = MaterialTheme.typography.bodySmall)
            } else {
                val isPublic = GroupThemes.normalizePhrase(state.phrase!!) == GroupThemes.PUBLIC_PHRASE
                Text(if (isPublic) "Public calendar" else "Group code ${GroupThemes.groupCode(state.phrase)}",
                    fontWeight = FontWeight.SemiBold)
                Text("This week's themes: " + plan.groupThemes.joinToString { it.label() + if (it in GroupThemes.RARE) " (rare)" else "" })
                Text("This phone: " + plan.slice.joinToString { it.label() } +
                    ", ${(plan.share * 100).toInt()}% of its noise")
                if (state.active) {
                    val total = activity?.total ?: 0
                    Text("Running since ${fmt(plan.startsAtMillis)}. $total actions in these themes so far.")
                    activity?.perTheme?.let { per ->
                        Text(per.entries.joinToString { "${it.key.label()} ${it.value}" },
                            style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    Text("Starts ${fmt(plan.startsAtMillis)}")
                }
                OutlinedButton(onClick = onLeave) { Text("Leave group") }
            }
        }
    }
}

// ---------------------------------------------------------------- Setup

@Composable
private fun SetupCard(row: SetupRow, onTick: (Boolean) -> Unit) {
    val context = LocalContext.current
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 4.dp, end = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.Top) {
            Checkbox(checked = row.done, onCheckedChange = onTick, enabled = !row.autoDetected)
            Column(Modifier.weight(1f).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(row.item.title, fontWeight = FontWeight.SemiBold)
                Text(row.item.detail, style = MaterialTheme.typography.bodySmall)
                if (row.autoDetected) Text("Installed", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary)
                val link = row.item.link
                if (link != null) {
                    TextButton(onClick = { context.open(link) }) { Text(row.item.linkLabel ?: "Open") }
                }
            }
        }
    }
}

@Composable
private fun SetupSectionHeader(section: SetupSection, rows: List<SetupRow>, expanded: Boolean, onToggle: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onToggle)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(section.title, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("${rows.count { it.done }} of ${rows.size}", style = MaterialTheme.typography.labelMedium)
            }
            if (expanded) section.blurb?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Text(if (expanded) "Hide" else "Show", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary)
        }
    }
}

// ---------------------------------------------------------------- Link cleaner

@Composable
private fun LinkCleanerCard(
    downloadedAt: Long?,
    busy: Boolean,
    clean: suspend (String) -> LinkCleaner.Result,
    onDownload: ((Boolean) -> Unit) -> Unit,
    onRemove: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var input by rememberSaveable { mutableStateOf("") }
    var output by rememberSaveable { mutableStateOf<String?>(null) }
    var count by rememberSaveable { mutableStateOf(0) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Removes tracking tags from links before you share them. Also in your share sheet and text menu as \"Clean link\".",
                style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(
                value = input,
                onValueChange = { input = it; output = null },
                label = { Text("Paste a link or text") },
                modifier = Modifier.fillMaxWidth(),
                maxLines = 4,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = input.isNotBlank(), onClick = {
                    scope.launch {
                        val r = clean(input)
                        output = r.text
                        count = r.cleaned
                    }
                }) { Text("Clean") }
                val out = output
                if (out != null && count > 0) {
                    OutlinedButton(onClick = {
                        copy(context, "link", out)
                        Toast.makeText(context, context.getString(R.string.clean_link_copied), Toast.LENGTH_SHORT).show()
                    }) { Text("Copy") }
                }
            }
            output?.let { out ->
                if (count == 0) Text(context.getString(R.string.clean_link_nothing), style = MaterialTheme.typography.bodySmall)
                else Text(out, style = MaterialTheme.typography.bodySmall)
            }
            HorizontalDivider()
            if (downloadedAt == null) {
                Text("Uses the app's own rules for the biggest sites. The full ClearURLs list covers far more.",
                    style = MaterialTheme.typography.bodySmall)
                OutlinedButton(enabled = !busy, onClick = {
                    onDownload { ok ->
                        val msg = if (ok) R.string.clean_link_downloaded else R.string.clean_link_download_failed
                        Toast.makeText(context, context.getString(msg), Toast.LENGTH_LONG).show()
                    }
                }) { Text(if (busy) "Downloading..." else "Get the ClearURLs list") }
            } else {
                Text("Using the ClearURLs list from ${fmtDate(downloadedAt)} and the app's own rules.",
                    style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = !busy, onClick = {
                        onDownload { ok ->
                            val msg = if (ok) R.string.clean_link_downloaded else R.string.clean_link_download_failed
                            Toast.makeText(context, context.getString(msg), Toast.LENGTH_LONG).show()
                        }
                    }) { Text(if (busy) "Downloading..." else "Update") }
                    TextButton(onClick = onRemove) { Text("Remove") }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Scoreboard

@Composable
private fun ScoreboardCard(state: ScoreboardState, onOpenTargeting: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.scores.isEmpty()) {
                Text(
                    if (state.waiting.isEmpty()) "Import an ad profile now and another in a few weeks to see what changed."
                    else "Import ${state.waiting.joinToString()} again in a few weeks to see what changed."
                )
            }
            state.scores.forEach { s ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(s.platform, fontWeight = FontWeight.SemiBold)
                    Text("${fmtDate(s.firstAt)} to ${fmtDate(s.latestAt)}, ${s.imports} imports",
                        style = MaterialTheme.typography.bodySmall)
                    Text("${(s.newShare * 100).toInt()}% of the current profile is new. " +
                        "${s.landed.size} of the new interests match noise this phone sent.")
                    if (s.gained.isNotEmpty()) Text("Gained: " + s.gained.joinToString { it.label() },
                        style = MaterialTheme.typography.bodySmall)
                    if (s.lost.isNotEmpty()) Text("Dropped: " + s.lost.joinToString { it.label() },
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            OutlinedButton(onClick = onOpenTargeting) { Text("Import on Targeting") }
        }
    }
}

// ---------------------------------------------------------------- Letters

@Composable
private fun MemberCard(
    member: MemberDetails,
    law: PrivacyLaw?,
    allLaws: List<PrivacyLaw>,
    onSave: (MemberDetails) -> Unit,
    onRegion: (String) -> Unit,
) {
    val context = LocalContext.current
    var name by rememberSaveable(member.fullName) { mutableStateOf(member.fullName) }
    var email by rememberSaveable(member.email) { mutableStateOf(member.email) }
    var picking by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (law == null) "Where do you live?" else "Where you live: ${law.region}",
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { picking = true }) { Text(if (law == null) "Pick" else "Change") }
            }
            if (law != null) {
                Text(
                    if (law.hasLaw) "${law.law}. Companies get ${law.responseText ?: "no set time"} to answer" +
                        (law.extensionText?.let { ", plus $it if they say so in time." } ?: ".")
                    else "No privacy law to cite. Letters ask anyway.",
                    style = MaterialTheme.typography.bodySmall,
                )
                law.note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (law.toolUrl != null && law.toolLabel != null) {
                    OutlinedButton(onClick = { context.open(law.toolUrl) }) { Text(law.toolLabel) }
                }
            }
            OutlinedTextField(name, { name = it }, label = { Text("Your full name") }, singleLine = true,
                modifier = Modifier.fillMaxWidth())
            OutlinedTextField(email, { email = it }, label = { Text("Your email") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth())
            val changed = name != member.fullName || email != member.email
            Button(onClick = { onSave(MemberDetails(name, email)) }, enabled = changed) { Text("Save") }
            Text("Stays on this phone. Only goes into letters you send.", style = MaterialTheme.typography.bodySmall)
        }
    }
    if (picking) {
        RegionDialog(allLaws, law?.id, onPick = { onRegion(it); picking = false }, onDismiss = { picking = false })
    }
}

@Composable
private fun RegionDialog(laws: List<PrivacyLaw>, selected: String?, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Where do you live?") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                laws.groupBy { it.group }.forEach { (group, inGroup) ->
                    item(key = "h-$group") {
                        Text(group, style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
                    }
                    items(inGroup, key = { it.id }) { law ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onPick(law.id) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = law.id == selected, onClick = { onPick(law.id) })
                            Text(law.region)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun BrokerCard(
    broker: Broker,
    law: PrivacyLaw,
    member: MemberDetails,
    now: Long,
    onSent: () -> Unit,
    onExtended: (Boolean) -> Unit,
    onAnswered: (Boolean) -> Unit,
    onRemove: () -> Unit,
) {
    val context = LocalContext.current
    val status = OptOutLetters.status(broker, law, now)
    val due = OptOutLetters.deadline(broker, law)
    var confirmRemove by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(broker.name, fontWeight = FontWeight.SemiBold)
            Text(listOfNotNull(broker.requestEmail, broker.requestWebsite, law.region).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall)
            val statusText = when (status) {
                LetterStatus.NOT_SENT -> "Not sent"
                LetterStatus.ANSWERED -> "Answered ${broker.answeredAt?.let(::fmtDate).orEmpty()}"
                LetterStatus.WAITING -> "Sent ${fmtDate(broker.sentAt!!)}. " + (due?.let {
                    "Due ${fmtDate(it)} (${OptOutLetters.daysLeft(broker, law, now)} days)"
                } ?: "No legal deadline")
                LetterStatus.OVERDUE -> "Overdue since ${due?.let(::fmtDate).orEmpty()}"
            }
            Text(statusText, color = if (status == LetterStatus.OVERDUE) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurface)

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (status) {
                    LetterStatus.NOT_SENT -> {
                        Button(onClick = { sendLetter(context, broker, member, law) }) { Text("Write letter") }
                        OutlinedButton(onClick = onSent) { Text("Mark sent") }
                    }
                    LetterStatus.WAITING -> {
                        OutlinedButton(onClick = { onAnswered(true) }) { Text("They answered") }
                        law.extensionText?.let { extra ->
                            OutlinedButton(onClick = { onExtended(!broker.extended) }) {
                                Text(if (broker.extended) "Undo extension" else "They asked for $extra more")
                            }
                        }
                    }
                    LetterStatus.OVERDUE -> {
                        OptOutLetters.complaint(broker, member, law)?.let { text ->
                            Button(onClick = { copyComplaint(context, text) }) { Text("Copy complaint") }
                        }
                        law.complaintUrl?.let { url ->
                            OutlinedButton(onClick = { context.open(url) }) { Text("Complaint page") }
                        }
                        OutlinedButton(onClick = { onAnswered(true) }) { Text("They answered") }
                    }
                    LetterStatus.ANSWERED -> {
                        OutlinedButton(onClick = { onAnswered(false) }) { Text("Undo") }
                    }
                }
                TextButton(onClick = { confirmRemove = true }) { Text("Remove") }
            }
            if (status == LetterStatus.OVERDUE) {
                Text("The complaint is a draft for ${law.enforcer.orEmpty().removePrefix("your ")}. Filing it is up to you.",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove ${broker.name}?") },
            confirmButton = { TextButton(onClick = { confirmRemove = false; onRemove() }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancel") } },
        )
    }
}

private fun sendLetter(context: Context, broker: Broker, member: MemberDetails, law: PrivacyLaw) {
    val body = OptOutLetters.letter(broker, member, law)
    val subject = OptOutLetters.subject(law)
    val email = broker.requestEmail
    if (email != null) {
        val uri = Uri.parse("mailto:" + Uri.encode(email) +
            "?subject=" + Uri.encode(subject) + "&body=" + Uri.encode(body))
        val intent = Intent(Intent.ACTION_SENDTO, uri)
            .putExtra(Intent.EXTRA_SUBJECT, subject)
            .putExtra(Intent.EXTRA_TEXT, body)
        val opened = runCatching { context.startActivity(intent) }.isSuccess
        if (opened) return
    }
    copy(context, "Opt-out letter", body)
    Toast.makeText(context, context.getString(com.fauxx.R.string.we_letter_copied), Toast.LENGTH_LONG).show()
    broker.requestWebsite?.let { context.open(it) }
}

private fun copyComplaint(context: Context, text: String) {
    copy(context, "Complaint", text)
    Toast.makeText(context, context.getString(com.fauxx.R.string.we_complaint_copied), Toast.LENGTH_SHORT).show()
}

private fun copy(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

@Composable
private fun AddBrokerCard(enabled: Boolean, onAdd: (String, String, String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var site by rememberSaveable { mutableStateOf("") }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Add a company", fontWeight = FontWeight.SemiBold)
            Text(
                if (enabled) "Use the request address from the company's privacy policy." else "Pick where you live first.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedTextField(name, { name = it }, label = { Text("Company") }, singleLine = true,
                modifier = Modifier.fillMaxWidth())
            OutlinedTextField(email, { email = it }, label = { Text("Request email") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth())
            OutlinedTextField(site, { site = it }, label = { Text("Or request web page") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth())
            Button(
                onClick = { onAdd(name, email, site); name = ""; email = ""; site = "" },
                enabled = enabled && name.isNotBlank() && (email.isNotBlank() || site.isNotBlank()),
            ) { Text("Add") }
        }
    }
}
