package com.fauxx.we.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.fauxx.data.querybank.CategoryPool
import com.fauxx.ui.components.ScreenHeader
import com.fauxx.we.apps.AppScanState
import com.fauxx.we.apps.SdkSignatures
import com.fauxx.we.group.GroupThemes
import com.fauxx.we.letters.Broker
import com.fauxx.we.letters.Company
import com.fauxx.we.letters.LetterStatus
import com.fauxx.we.letters.MemberDetails
import com.fauxx.we.letters.OptOutLetters
import com.fauxx.we.letters.PrivacyLaw
import com.fauxx.we.links.LinkCleaner
import com.fauxx.we.setup.SetupSection
import com.fauxx.we.shadow.ShadowFiles
import com.fauxx.we.fcra.FcraLetter
import com.fauxx.we.fcra.LetterKind
import com.fauxx.we.fcra.ui.CompanyMailBlock
import com.fauxx.we.fcra.ui.FcraDetailsCard
import com.fauxx.we.fcra.ui.FcraLetterDialog
import com.fauxx.we.fcra.ui.FcraLettersCard
import com.fauxx.we.fcra.ui.FcraViewModel
import com.fauxx.R
import com.fauxx.we.cart.SameCart
import com.fauxx.we.meta.OffMetaActivity
import com.fauxx.we.noise.NoiseCheck
import com.fauxx.we.gpc.GpcCase
import com.fauxx.we.gpc.GpcCases
import com.fauxx.we.gpc.GpcStatus
import com.fauxx.we.settlements.MatchReason
import com.fauxx.we.settlements.SettlementMatch
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import java.text.DateFormat
import java.util.Date

/** The We tab: group mode, setup checklist, proof scoreboard and opt-out letters. */
@Composable
fun WeScreen(
    onOpenTargeting: () -> Unit,
    viewModel: WeViewModel = hiltViewModel(),
    fcra: FcraViewModel = hiltViewModel(),
) {
    /** The letter being written: company id, kind, and the saved letter when reopening one. */
    var writing by remember { mutableStateOf<Triple<String, LetterKind, FcraLetter?>?>(null) }
    writing?.let { (id, kind, existing) ->
        fcra.companies[id]?.let { company ->
            FcraLetterDialog(company, kind, existing, fcra, onDismiss = { writing = null })
        }
    }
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
    val californiaAt by viewModel.californiaAt.collectAsState()
    val californiaBusy by viewModel.californiaBusy.collectAsState()
    val linkListBusy by viewModel.linkListBusy.collectAsState()
    var openSections by rememberSaveable { mutableStateOf(setOf<SetupSection>()) }
    var openShadow by rememberSaveable { mutableStateOf(setOf<String>()) }
    val shadow by viewModel.shadow.collectAsState()
    val appScan by viewModel.appScanState.collectAsState()
    val noise by viewModel.noise.collectAsState()
    val metaSenders by viewModel.metaSenders.collectAsState()
    val metaBusy by viewModel.metaBusy.collectAsState()
    val cart by viewModel.cart.collectAsState()
    val settlements by viewModel.settlements.collectAsState()
    val gpcCases by viewModel.gpcCases.collectAsState()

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

        item { SectionTitle("Count me in when enough join") }
        item { com.fauxx.we.pledge.ui.PledgeSection() }

        item { SectionTitle("Does my noise look real?") }
        item { NoiseCheckCard(noise, viewModel::runNoiseCheck) }

        item { SectionTitle("Same Cart price test") }
        item { cart?.let { SameCartCard(it, group.joined, viewModel::saveCart, viewModel::savePastedCodes) } }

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

        item { SectionTitle("Apps with tracking code") }
        item { AppScanCard(appScan, viewModel::scanApps) }

        item { SectionTitle("Who feeds Meta") }
        item { WhoFeedsMetaCard(metaSenders, metaBusy, viewModel::importMeta, viewModel::clearMeta) }

        item { SectionTitle("Files kept on you") }
        item { ShadowIntro(viewModel.shadowList.sourceName, viewModel.shadowList.source, viewModel.shadowList.asOf, shadow, now) }
        item { FcraDetailsCard(fcra) }
        item {
            FcraLettersCard(fcra, onOpen = { writing = Triple(it.companyId, it.kind, it) },
                onMailedRequest = { viewModel.markAsked(it, true) })
        }
        for ((category, rows) in shadow.groupBy { it.company.category }) {
            item(key = "shadow-$category") {
                ShadowCategoryHeader(category, rows, now, expanded = category in openShadow) {
                    openShadow = if (category in openShadow) openShadow - category else openShadow + category
                }
            }
            if (category in openShadow) {
                items(rows, key = { "shadow-" + it.company.id }) { row ->
                    ShadowCard(row, now, onWrite = { writing = Triple(row.company.id, it, null) }) { viewModel.markAsked(row.company.id, it) }
                }
            }
        }

        item { SectionTitle("Settlements you may be owed") }
        item { SettlementsCard(settlements, viewModel.settlementList.checked) }

        item { SectionTitle("Sites ignoring Global Privacy Control") }
        item {
            GpcCard(
                cases = gpcCases,
                law = memberLaw,
                member = member,
                now = now,
                onAdd = viewModel::addGpc,
                onSent = viewModel::markGpcSent,
                onFixed = viewModel::markGpcFixed,
                onComplained = viewModel::markGpcComplained,
                onRemove = viewModel::removeGpc,
            )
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
        item {
            AddBrokerCard(
                enabled = memberLaw != null,
                onAdd = viewModel::addBroker,
                search = viewModel::searchCompanies,
                californiaAt = californiaAt,
                californiaBusy = californiaBusy,
                onDownloadCalifornia = viewModel::downloadCalifornia,
                onRemoveCalifornia = viewModel::removeCalifornia,
            )
        }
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

// ---------------------------------------------------------------- App scan

@Composable
private fun AppScanCard(state: AppScanState, onScan: () -> Unit) {
    val context = LocalContext.current
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Looks inside your apps for ad and data code known to pass on location or driving data: "
                + SdkSignatures.ALL.joinToString { it.name } + ". Reads the code only; nothing is sent.",
                style = MaterialTheme.typography.bodySmall)
            when {
                state.running -> Text("Scanning ${state.done} of ${state.total} apps...")
                state.finishedAt != null -> Text(
                    if (state.flagged.isEmpty()) "None found in ${state.total} apps."
                    else "${state.flagged.size} of ${state.total} apps have some.",
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Button(onClick = onScan, enabled = !state.running) {
                Text(if (state.finishedAt == null) "Scan my apps" else "Scan again")
            }
            for (app in state.flagged) {
                HorizontalDivider()
                Text(app.label, fontWeight = FontWeight.SemiBold)
                for (sdk in app.found) {
                    Text("${sdk.name}: ${sdk.why}", style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${app.packageName}")))
                        }
                    }) { Text("App info") }
                    TextButton(onClick = { context.open(app.found.first().source) }) { Text("Why") }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Shadow files

@Composable
private fun ShadowIntro(sourceName: String, source: String, asOf: String, rows: List<ShadowRow>, now: Long) {
    val context = LocalContext.current
    val asked = rows.count { it.askedAt != null }
    val due = rows.count { it.askedAt != null && ShadowFiles.isDue(it.askedAt, now) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Besides your credit report, these US companies keep files on renters, workers, bank customers, drivers and more. You can get each file free once a year or after one is used to turn you down, dispute what's wrong in it, and some take a freeze or an opt-out.",
                style = MaterialTheme.typography.bodySmall)
            Text("Asked $asked of ${rows.size}" + if (due > 0) ". $due can be asked again." else "",
                fontWeight = FontWeight.SemiBold)
            TextButton(onClick = { context.open(source) }) { Text("$sourceName ($asOf)") }
        }
    }
}

@Composable
private fun ShadowCategoryHeader(category: String, rows: List<ShadowRow>, now: Long, expanded: Boolean, onToggle: () -> Unit) {
    val asked = rows.count { it.askedAt != null && !ShadowFiles.isDue(it.askedAt, now) }
    Card(Modifier.fillMaxWidth().clickable(onClick = onToggle)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(category, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text("$asked of ${rows.size}", style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.padding(start = 8.dp))
            Text(if (expanded) "Hide" else "Show", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun ShadowCard(row: ShadowRow, now: Long, onWrite: (LetterKind) -> Unit, onAsked: (Boolean) -> Unit) {
    val context = LocalContext.current
    val c = row.company
    val asked = row.askedAt
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 4.dp, end = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.Top) {
            Checkbox(checked = asked != null && !ShadowFiles.isDue(asked, now), onCheckedChange = onAsked)
            Column(Modifier.weight(1f).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(c.name, fontWeight = FontWeight.SemiBold)
                c.phone?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                c.note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (c.freezeOrOptOut) Text("The CFPB list mentions a freeze or opt-out here.",
                    style = MaterialTheme.typography.bodySmall)
                when {
                    asked == null -> {}
                    ShadowFiles.isDue(asked, now) -> Text("Last asked ${fmtDate(asked)}. You can ask again.",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    else -> Text("Asked ${fmtDate(asked)}. Free again from ${fmtDate(ShadowFiles.dueAt(asked))}.",
                        style = MaterialTheme.typography.labelSmall)
                }
                CompanyMailBlock(c, onWrite)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { context.open(c.website) }) { Text("Website") }
                    c.dialNumber?.let { n ->
                        TextButton(onClick = {
                            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$n")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }) { Text("Call") }
                    }
                }
            }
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
private fun AddBrokerCard(
    enabled: Boolean,
    onAdd: (String, String, String) -> Unit,
    search: suspend (String) -> List<Company>,
    californiaAt: Long?,
    californiaBusy: Boolean,
    onDownloadCalifornia: ((Int?) -> Unit) -> Unit,
    onRemoveCalifornia: () -> Unit,
) {
    val context = LocalContext.current
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var site by rememberSaveable { mutableStateOf("") }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    var matches by remember { mutableStateOf(emptyList<Company>()) }
    LaunchedEffect(name, picked, californiaAt) {
        matches = if (picked == null) search(name) else emptyList()
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Add a company", fontWeight = FontWeight.SemiBold)
            Text(
                if (enabled) "Type a name to look it up, or enter the request address from the company's privacy policy."
                else "Pick where you live first.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedTextField(name, { name = it; picked = null }, label = { Text("Company") }, singleLine = true,
                modifier = Modifier.fillMaxWidth())
            for (c in matches) {
                Column(
                    Modifier.fillMaxWidth().clickable {
                        name = c.name; email = c.email; site = ""; picked = c.source
                    }.padding(vertical = 4.dp)
                ) {
                    Text(c.name, style = MaterialTheme.typography.bodyMedium)
                    Text("${c.email} · ${c.source}", style = MaterialTheme.typography.labelSmall)
                }
            }
            picked?.let {
                Text("Contact from $it. Check it against the company's privacy policy if you can.",
                    style = MaterialTheme.typography.labelSmall)
            }
            OutlinedTextField(email, { email = it }, label = { Text("Request email") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth())
            OutlinedTextField(site, { site = it }, label = { Text("Or request web page") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth())
            Button(
                onClick = { onAdd(name, email, site); name = ""; email = ""; site = ""; picked = null },
                enabled = enabled && name.isNotBlank() && (email.isNotBlank() || site.isNotBlank()),
            ) { Text("Add") }
            HorizontalDivider()
            val done: (Int?) -> Unit = { n ->
                val msg = if (n != null) context.getString(R.string.we_brokers_downloaded, n)
                else context.getString(R.string.clean_link_download_failed)
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
            if (californiaAt == null) {
                Text("The lookup has about 1,800 companies from Datenanfragen, mostly in Europe. California's data broker registry adds the US brokers.",
                    style = MaterialTheme.typography.bodySmall)
                OutlinedButton(enabled = !californiaBusy, onClick = { onDownloadCalifornia(done) }) {
                    Text(if (californiaBusy) "Downloading..." else "Get California's broker list")
                }
            } else {
                Text("Includes California's data broker registry from ${fmtDate(californiaAt)}.",
                    style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = !californiaBusy, onClick = { onDownloadCalifornia(done) }) {
                        Text(if (californiaBusy) "Downloading..." else "Update")
                    }
                    TextButton(onClick = onRemoveCalifornia) { Text("Remove") }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Noise check

@Composable
private fun NoiseCheckCard(results: List<NoiseCheck.Result>?, onRun: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Checks the last week of decoys for the patterns that let trackers filter noise out: " +
                "activity at night, a steady timer, topic-hopping, repeats, and an even spread over everything.",
                style = MaterialTheme.typography.bodySmall)
            results?.let { list ->
                val warns = list.count { it.status == NoiseCheck.Status.WARN }
                if (list.none { it.status == NoiseCheck.Status.NOT_ENOUGH }) {
                    Text(if (warns == 0) "Looks like a person on all ${list.size} checks."
                        else "$warns of ${list.size} checks could be better.", fontWeight = FontWeight.SemiBold)
                }
                for (r in list) {
                    HorizontalDivider()
                    val mark = when (r.status) {
                        NoiseCheck.Status.PASS -> "OK"
                        NoiseCheck.Status.WARN -> "Fix"
                        NoiseCheck.Status.NOT_ENOUGH -> "Wait"
                    }
                    Text("$mark  ${r.title}: ${r.value}", fontWeight = FontWeight.SemiBold,
                        color = if (r.status == NoiseCheck.Status.WARN) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurface)
                    r.advice?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
            Button(onClick = onRun) { Text(if (results == null) "Check my noise" else "Check again") }
        }
    }
}

// ---------------------------------------------------------------- Who feeds Meta

@Composable
private fun WhoFeedsMetaCard(
    senders: List<OffMetaActivity.Sender>,
    busy: Boolean,
    onImport: (Uri, (Int?) -> Unit) -> Unit,
    onClear: () -> Unit,
) {
    val context = LocalContext.current
    var showAll by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImport(uri) { n ->
            val msg = if (n == null || n == 0) context.getString(R.string.we_meta_none)
                else context.getString(R.string.we_meta_read, n)
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Lists the companies that sent Meta data about what you did outside Facebook and Instagram. " +
                "Request a JSON download in Meta's Accounts Center (Your information and permissions > Download your information), " +
                "then pick the zip here. It's read on this phone and only the company names are kept.",
                style = MaterialTheme.typography.bodySmall)
            if (senders.isNotEmpty()) {
                Text("${senders.size} companies, ${senders.sumOf { it.events }} events", fontWeight = FontWeight.SemiBold)
                for (s in if (showAll) senders else senders.take(10)) {
                    Text("${s.name}: ${s.events}", style = MaterialTheme.typography.bodySmall)
                }
                if (senders.size > 10) {
                    TextButton(onClick = { showAll = !showAll }) { Text(if (showAll) "Show fewer" else "Show all ${senders.size}") }
                }
                Text("To cut it off from here on, open Accounts Center > Your information and permissions > " +
                    "Your activity off Meta technologies > Manage future activity, and turn it off.",
                    style = MaterialTheme.typography.bodySmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !busy, onClick = { picker.launch(arrayOf("*/*")) }) {
                    Text(if (busy) "Reading..." else if (senders.isEmpty()) "Pick my download" else "Read another")
                }
                if (senders.isNotEmpty()) {
                    OutlinedButton(onClick = {
                        copy(context, "companies", OffMetaActivity.shareText(senders))
                        Toast.makeText(context, context.getString(R.string.we_copied), Toast.LENGTH_SHORT).show()
                    }) { Text("Copy list") }
                    TextButton(onClick = onClear) { Text("Clear") }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Same Cart

@Composable
private fun SameCartCard(
    state: WeViewModel.CartState,
    inGroup: Boolean,
    onSave: (String, String, List<String>) -> String,
    onPasted: (String) -> Unit,
) {
    val context = LocalContext.current
    var store by rememberSaveable(state.week) { mutableStateOf(state.mine?.store.orEmpty()) }
    var place by rememberSaveable(state.week) { mutableStateOf(state.mine?.place.orEmpty()) }
    var prices by remember(state.week) {
        mutableStateOf(state.mine?.cents?.map { c -> c?.let { SameCart.money(it).removePrefix("\$") }.orEmpty() }
            ?: List(state.items.size) { "" })
    }
    var pasted by rememberSaveable(state.week) { mutableStateOf(state.pasted) }
    var open by rememberSaveable { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text((if (inGroup) "Everyone in your group" else "Everyone on the public calendar") +
                " gets the same ${state.items.size} items this week. Look them up in your grocery app, " +
                "enter the prices, and swap codes with people shopping the same store. Different prices at the " +
                "same store and time mean the store is pricing by person.",
                style = MaterialTheme.typography.bodySmall)
            if (state.comparisons.isNotEmpty()) {
                for (c in state.comparisons) {
                    HorizontalDivider()
                    Text("${c.store}${if (c.place.isNotBlank()) ", " + c.place else ""}: ${c.people} people, " +
                        "${c.differing} of ${c.items.size} items priced differently", fontWeight = FontWeight.SemiBold)
                    for (i in c.items.filter { it.differs }) {
                        Text("${i.item}: ${SameCart.money(i.lowCents)} to ${SameCart.money(i.highCents)}",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            } else if (state.codesThisWeek > 0) {
                Text("${state.codesThisWeek} code(s) this week. A store shows up once two people have codes for it.",
                    style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = { open = !open }) { Text(if (open) "Hide this week's list" else "Enter my prices") }
            if (open) {
                OutlinedTextField(store, { store = it }, label = { Text("Store or app") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth())
                OutlinedTextField(place, { place = it }, label = { Text("Store location (city or branch)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth())
                state.items.forEachIndexed { i, item ->
                    OutlinedTextField(
                        value = prices.getOrElse(i) { "" },
                        onValueChange = { v -> prices = prices.toMutableList().also { it[i] = v } },
                        label = { Text(item) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Button(enabled = store.isNotBlank() && prices.any { SameCart.parsePrice(it) != null }, onClick = {
                    val code = onSave(store, place, prices)
                    copy(context, "Same Cart code", code)
                    Toast.makeText(context, context.getString(R.string.we_copied), Toast.LENGTH_SHORT).show()
                }) { Text("Save and copy my code") }
            }
            OutlinedTextField(
                value = pasted,
                onValueChange = { pasted = it },
                label = { Text("Paste other people's codes") },
                modifier = Modifier.fillMaxWidth(),
                maxLines = 6,
            )
            OutlinedButton(onClick = { onPasted(pasted) }) { Text("Compare") }
        }
    }
}

// ---------------------------------------------------------------- Settlements

@Composable
private fun SettlementsCard(rows: List<SettlementMatch>, checked: String) {
    val context = LocalContext.current
    var showOthers by rememberSaveable { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Privacy settlements open now, matched on this phone against your apps and the location in Opt-out letters. " +
                "Only you can file, on the official site. List checked $checked; expired ones drop off by themselves.",
                style = MaterialTheme.typography.bodySmall)
            val likely = rows.filter { it.likely }
            val others = rows.filterNot { it.likely }
            if (likely.isEmpty()) Text("Nothing on the list matches what this phone knows about you.", fontWeight = FontWeight.SemiBold)
            for (m in likely) SettlementRow(m, context)
            if (others.isNotEmpty()) {
                TextButton(onClick = { showOthers = !showOthers }) {
                    Text(if (showOthers) "Hide the rest" else "Show ${others.size} more open settlements")
                }
                if (showOthers) for (m in others) SettlementRow(m, context)
            }
        }
    }
}

@Composable
private fun SettlementRow(m: SettlementMatch, context: Context) {
    val s = m.settlement
    HorizontalDivider()
    Text(s.name, fontWeight = FontWeight.SemiBold)
    if (m.likely) {
        val why = m.reasons.joinToString("; ") {
            when (it) {
                MatchReason.APP_INSTALLED -> "the app is on this phone"
                MatchReason.STATE -> "you live in a covered state"
                MatchReason.ANDROID -> "you use Android in the US"
            }
        }
        Text("May fit you: $why.", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
    }
    Text("Who: ${s.qualifies}", style = MaterialTheme.typography.bodySmall)
    Text("Pays: ${s.payout}", style = MaterialTheme.typography.bodySmall)
    val days = m.daysLeft
    Text(
        when {
            s.deadline == null -> if (s.claimForm == false) "No claim form needed." else "No deadline set yet."
            days != null && days <= 0 -> "Last day to claim is today."
            else -> "Claim by ${s.deadline} ($days days left)."
        },
        fontWeight = FontWeight.SemiBold,
        style = MaterialTheme.typography.bodySmall,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(onClick = { context.open(s.officialUrl) }) { Text("Official site") }
        TextButton(onClick = { context.open(s.sourceUrl) }) { Text("Source") }
    }
}

// ---------------------------------------------------------------- Warn, then complain

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun GpcCard(
    cases: List<GpcCase>,
    law: PrivacyLaw?,
    member: MemberDetails,
    now: Long,
    onAdd: (String, String, String) -> Unit,
    onSent: (String) -> Unit,
    onFixed: (String, Boolean) -> Unit,
    onComplained: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    val context = LocalContext.current
    var site by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var seen by rememberSaveable { mutableStateOf("") }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Flag a site that ignores Global Privacy Control. Send it a polite notice first; if nothing changes in " +
                "${GpcCases.WAIT_DAYS} days, the complaint to your state is ready.", style = MaterialTheme.typography.bodySmall)
            if (law == null || !GpcCases.covers(law)) {
                Text(if (law == null) "Pick where you live in Opt-out letters first."
                    else "${law.region} has no law that makes sites honor GPC, so there's no complaint to send. " +
                        "Twelve states do: California, Colorado, Connecticut, Delaware, Maryland, Minnesota, Montana, " +
                        "Nebraska, New Hampshire, New Jersey, Oregon and Texas.",
                    style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { context.open(GpcCases.SOURCE) }) { Text("Source") }
                return@Column
            }
            GpcCases.LAWS[law.id]?.let {
                Text("${law.region} has required this since $it.", style = MaterialTheme.typography.bodySmall)
            }
            for (c in cases) {
                HorizontalDivider()
                val st = GpcCases.status(c, now)
                Text(c.site, fontWeight = FontWeight.SemiBold)
                Text(when (st) {
                    GpcStatus.NOT_SENT -> "Notice not sent yet."
                    GpcStatus.WAITING -> "Notice sent. ${GpcCases.daysLeft(c, now)} days left for them to fix it."
                    GpcStatus.COMPLAIN -> "${GpcCases.WAIT_DAYS} days have passed. The complaint is ready."
                    GpcStatus.COMPLAINED -> "Complaint sent."
                    GpcStatus.FIXED -> "Fixed."
                }, style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    when (st) {
                        GpcStatus.NOT_SENT -> {
                            Button(onClick = { sendGpcNotice(context, c, member, law); onSent(c.id) }) { Text("Send notice") }
                        }
                        GpcStatus.WAITING -> {
                            TextButton(onClick = { sendGpcNotice(context, c, member, law) }) { Text("Notice again") }
                        }
                        GpcStatus.COMPLAIN -> {
                            Button(onClick = {
                                copyComplaint(context, GpcCases.complaint(c, member, law))
                                law.complaintUrl?.let { context.open(it) }
                                onComplained(c.id)
                            }) { Text("Copy complaint and open form") }
                        }
                        else -> {}
                    }
                    if (st != GpcStatus.FIXED) TextButton(onClick = { onFixed(c.id, true) }) { Text("They fixed it") }
                    else TextButton(onClick = { onFixed(c.id, false) }) { Text("Not fixed after all") }
                    TextButton(onClick = { onRemove(c.id) }) { Text("Remove") }
                }
                if (st == GpcStatus.COMPLAIN) {
                    Text("The complaint is a draft for the ${law.enforcer.orEmpty().removePrefix("your ")}. Filing it is up to you.",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            HorizontalDivider()
            Text("Check GPC is on first: the GPC site says whether your browser is sending it.", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { context.open(GpcCases.TEST_URL) }) { Text("Test my browser") }
            OutlinedTextField(site, { site = it }, label = { Text("Site (example.com)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(email, { email = it }, label = { Text("Their privacy email (from their privacy policy)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(seen, { seen = it }, label = { Text("What you saw") }, modifier = Modifier.fillMaxWidth(), maxLines = 4,
                supportingText = { Text("For example: their privacy choices page still shows me opted in to sale and sharing.") })
            Button(enabled = site.isNotBlank() && seen.isNotBlank(), onClick = {
                onAdd(site, email, seen); site = ""; email = ""; seen = ""
            }) { Text("Flag this site") }
        }
    }
}

private fun sendGpcNotice(context: Context, c: GpcCase, member: MemberDetails, law: PrivacyLaw) {
    val body = GpcCases.notice(c, member, law)
    val subject = GpcCases.subject(c)
    val email = c.email
    if (email != null) {
        val uri = Uri.parse("mailto:" + Uri.encode(email) + "?subject=" + Uri.encode(subject) + "&body=" + Uri.encode(body))
        val intent = Intent(Intent.ACTION_SENDTO, uri).putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, body)
        if (runCatching { context.startActivity(intent) }.isSuccess) return
    }
    copy(context, "GPC notice", body)
    Toast.makeText(context, context.getString(R.string.we_copied), Toast.LENGTH_SHORT).show()
}
