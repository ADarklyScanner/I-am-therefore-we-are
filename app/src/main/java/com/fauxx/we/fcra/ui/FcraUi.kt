package com.fauxx.we.fcra.ui

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.fauxx.R
import com.fauxx.we.fcra.DisputeItem
import com.fauxx.we.fcra.DisputeStatus
import com.fauxx.we.fcra.FcraLetter
import com.fauxx.we.fcra.FcraLetters
import com.fauxx.we.fcra.FcraMember
import com.fauxx.we.fcra.FreeReason
import com.fauxx.we.fcra.LetterKind
import com.fauxx.we.fcra.Problem
import com.fauxx.we.shadow.ReportingCompany
import java.text.DateFormat
import java.util.Date

private fun fmt(millis: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(millis))

private fun Context.openUrl(url: String) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private fun copyText(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, context.getString(R.string.we_copied), Toast.LENGTH_SHORT).show()
}

/** Keeps the page alive until the print system has it. */
private var printingPage: WebView? = null

/** Opens the phone's print screen for a letter. "Save as PDF" there keeps it on the phone. */
@SuppressLint("SetJavaScriptEnabled")
fun printLetter(context: Context, jobName: String, text: String) {
    val page = WebView(context)
    page.settings.javaScriptEnabled = false
    page.settings.allowFileAccess = false
    page.settings.allowContentAccess = false
    page.settings.blockNetworkLoads = true
    page.webViewClient = object : WebViewClient() {
        override fun onPageFinished(view: WebView, url: String?) {
            val pm = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
            val attrs = PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.NA_LETTER).build()
            runCatching { pm.print(jobName, view.createPrintDocumentAdapter(jobName), attrs) }
                .onFailure { Toast.makeText(context, context.getString(R.string.we_print_failed), Toast.LENGTH_LONG).show() }
            printingPage = null
        }
    }
    printingPage = page
    page.loadDataWithBaseURL(null, FcraLetters.html(text), "text/html", "utf-8", null)
}

// ---------------------------------------------------------------------- details

/** The member's details for these letters. Shown once above the list. */
@Composable
fun FcraDetailsCard(vm: FcraViewModel) {
    val saved by vm.member.collectAsState()
    var open by rememberSaveable { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Letters by mail", fontWeight = FontWeight.SemiBold)
            Text("Each company below can get a printed letter asking for your free file, or disputing something in it under the Fair Credit Reporting Act. Your details stay on this phone and only fill in the letters. The app never asks for your Social Security number: each letter leaves a blank to write it in by hand.",
                style = MaterialTheme.typography.bodySmall)
            if (!open) {
                val filled = saved.fullName.isNotBlank() && saved.address.isNotBlank()
                Text(if (filled) "Your details are filled in." else "Fill in your details once, and every letter uses them.",
                    style = MaterialTheme.typography.labelMedium)
                OutlinedButton(onClick = { open = true }) { Text(if (filled) "Edit my details" else "Fill in my details") }
            } else {
                DetailsForm(saved, onSave = { vm.saveMember(it); open = false }, onCancel = { open = false })
                TextButton(onClick = { confirmClear = true }) { Text("Delete my details and saved letters") }
            }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Delete your details and saved letters?") },
            text = { Text("This removes them from this phone. Printed copies aren't affected.") },
            confirmButton = { TextButton(onClick = { confirmClear = false; vm.clearAll() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun DetailsForm(saved: FcraMember, onSave: (FcraMember) -> Unit, onCancel: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(saved.fullName) }
    var other by rememberSaveable { mutableStateOf(saved.otherNames) }
    var address by rememberSaveable { mutableStateOf(saved.address) }
    var previous by rememberSaveable { mutableStateOf(saved.previousAddresses) }
    var birth by rememberSaveable { mutableStateOf(saved.birthDate) }
    var phone by rememberSaveable { mutableStateOf(saved.phone) }
    var email by rememberSaveable { mutableStateOf(saved.email) }
    OutlinedTextField(name, { name = it }, label = { Text("Full legal name, with middle name and suffix") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(other, { other = it }, label = { Text("Other names you've used (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(address, { address = it }, label = { Text("Mailing address, where answers should go") }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth(),
        supportingText = { Text("A shelter, P.O. box or a friend's address works if it's where you get mail.") })
    OutlinedTextField(previous, { previous = it }, label = { Text("Other addresses in the past 2 years (optional)") }, minLines = 1, maxLines = 4, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(birth, { birth = it }, label = { Text("Date of birth") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(phone, { phone = it }, label = { Text("Phone (optional)") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth(),
        supportingText = { Text("Leave it empty if you'd rather they answer only by mail.") })
    OutlinedTextField(email, { email = it }, label = { Text("Email (optional)") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { onSave(FcraMember(name.trim(), other.trim(), address.trim(), previous.trim(), birth.trim(), phone.trim(), email.trim())) }) { Text("Save") }
        TextButton(onClick = onCancel) { Text("Cancel") }
    }
}

// ---------------------------------------------------------------------- per company

/** The mailing address on a company's card, how it was checked, and the two letter buttons. */
@Composable
fun CompanyMailBlock(company: ReportingCompany, onWrite: (LetterKind) -> Unit) {
    val mail = company.mail ?: return
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(if (mail.disputeOnly) "Free copies by mail:" else "By mail:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        Text(mail.request.joinToString("\n"), style = MaterialTheme.typography.bodySmall)
        mail.dispute?.let {
            Text("Disputes:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            Text(it.joinToString("\n"), style = MaterialTheme.typography.bodySmall)
        }
        Text(
            if (mail.confirmed) "Checked on the company's own site, ${mail.checked}."
            else "Only on the CFPB list. Not confirmed on the company's own site (checked ${mail.checked}).",
            style = MaterialTheme.typography.labelSmall,
            color = if (mail.confirmed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
        )
        mail.differs?.let { Text(it, style = MaterialTheme.typography.labelSmall) }
    }
    val context = LocalContext.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val form = mail.formUrl
        if (form != null) {
            OutlinedButton(onClick = { context.openUrl(form) }) { Text("Get the request form") }
        } else {
            if (!mail.disputeOnly) OutlinedButton(onClick = { onWrite(LetterKind.REQUEST) }) { Text("Ask for my file") }
            OutlinedButton(onClick = { onWrite(LetterKind.DISPUTE) }) { Text("Dispute something") }
        }
    }
}

// ---------------------------------------------------------------------- writing a letter

/** Writes, previews and prints one letter. [existing] reopens a saved one. */
@Composable
fun FcraLetterDialog(
    company: ReportingCompany,
    kind: LetterKind,
    existing: FcraLetter?,
    vm: FcraViewModel,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val member by vm.member.collectAsState()
    val now by vm.now.collectAsState()
    val start = remember {
        existing ?: FcraLetter(companyId = company.id, kind = kind, createdAt = System.currentTimeMillis(),
            reason = if (kind == LetterKind.REQUEST) FreeReason.ANNUAL else null)
    }
    var reason by remember { mutableStateOf(start.reason ?: FreeReason.ANNUAL) }
    var deniedBy by remember { mutableStateOf(start.deniedBy) }
    var noticeDate by remember { mutableStateOf(start.noticeDate) }
    val items = remember { mutableStateListOf<DisputeItem>().apply { addAll(start.items.ifEmpty { listOf(DisputeItem()) }) } }
    val suggested = FcraLetters.suggestedEnclosures(kind, if (kind == LetterKind.REQUEST) reason else null)
    val picked = remember { mutableStateListOf<String>().apply { addAll(start.enclosures) } }
    var extra by remember { mutableStateOf("") }

    val letter = start.copy(
        reason = if (kind == LetterKind.REQUEST) reason else null,
        deniedBy = deniedBy, noticeDate = noticeDate,
        items = if (kind == LetterKind.DISPUTE) items.toList() else emptyList(),
        enclosures = picked.toList() + listOfNotNull(extra.trim().ifBlank { null }),
    )
    val text = if (kind == LetterKind.REQUEST) FcraLetters.requestLetter(company, member, letter, now)
    else FcraLetters.disputeLetter(company, member, letter, now)
    val job = "${company.name} ${if (kind == LetterKind.REQUEST) "file request" else "dispute"}"

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (kind == LetterKind.REQUEST) "Ask ${company.name} for your file" else "Dispute something with ${company.name}",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (member.fullName.isBlank() || member.address.isBlank()) {
                    Text("Your name and mailing address are blank, so the letter shows spaces to fill in. Close this and use \"Fill in my details\" to fill them once.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                company.mail?.takeIf { !it.confirmed }?.let {
                    Text("This address is only on the CFPB list, not on ${company.name}'s own site. You may want to check it before mailing.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                if (kind == LetterKind.REQUEST) {
                    Text("Why it's free", fontWeight = FontWeight.SemiBold)
                    FreeReason.entries.forEach { r ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = reason == r, onClick = { reason = r })
                            Text(r.label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (reason == FreeReason.DENIED) {
                        OutlinedTextField(deniedBy, { deniedBy = it }, label = { Text("Who turned you down (landlord, bank, employer)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(noticeDate, { noticeDate = it }, label = { Text("Date on the notice") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                            supportingText = { Text("The law gives this free copy for ${FcraLetters.DENIAL_WINDOW_DAYS} days after the notice.") })
                    }
                    if (reason == FreeReason.ANNUAL) {
                        Text("The yearly free copy is written into the law for the biggest specialty companies. The CFPB lists all of these as giving a free report, and the letter asks them to say so before charging anything.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    Text("What's wrong", fontWeight = FontWeight.SemiBold)
                    Text("Name each item the way it shows on the report, and say why it's wrong.", style = MaterialTheme.typography.bodySmall)
                    items.forEachIndexed { i, item ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(item.what, { items[i] = item.copy(what = it) }, label = { Text("Item ${i + 1}, as it shows on the report") },
                                    modifier = Modifier.fillMaxWidth(), maxLines = 3,
                                    supportingText = { Text("For example: tenant record, eviction filing, county, year, case number") })
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Problem.entries.forEach { p ->
                                        FilterChip(selected = item.problem == p, onClick = { items[i] = item.copy(problem = p) }, label = { Text(p.label) })
                                    }
                                }
                                OutlinedTextField(item.why, { items[i] = item.copy(why = it) }, label = { Text("Why it's wrong, in your words") },
                                    modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 6)
                                if (items.size > 1) TextButton(onClick = { items.removeAt(i) }) { Text("Remove this item") }
                            }
                        }
                    }
                    TextButton(onClick = { items.add(DisputeItem()) }) { Text("Add another item") }
                    if (items.any { it.problem == Problem.IDENTITY_THEFT }) {
                        Text("For identity theft the letter also asks for a block, which needs an identity theft report (from IdentityTheft.gov or the police) and proof of who you are.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }

                Text("Copies you'll put in the envelope", fontWeight = FontWeight.SemiBold)
                company.mail?.enclose?.let { Text("${company.name}: $it", style = MaterialTheme.typography.bodySmall) }
                (suggested + picked.filterNot { it in suggested }).forEach { s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = s in picked, onCheckedChange = { if (it) picked.add(s) else picked.remove(s) })
                        Text(s, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                OutlinedTextField(extra, { extra = it }, label = { Text("Something else you're enclosing (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                HorizontalDivider()
                Text("The letter", fontWeight = FontWeight.SemiBold)
                Card(Modifier.fillMaxWidth()) {
                    Text(text, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Serif, modifier = Modifier.padding(12.dp))
                }
                Text("Before you mail it", fontWeight = FontWeight.SemiBold)
                FcraLetters.MAILING_TIPS.forEach { Text("- $it", style = MaterialTheme.typography.bodySmall) }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.save(letter); printLetter(context, job, text) }) { Text("Print") }
                    OutlinedButton(onClick = { vm.save(letter); copyText(context, job, text) }) { Text("Copy") }
                    OutlinedButton(onClick = { vm.save(letter); onDismiss() }) { Text("Save for later") }
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
                Text("Nothing is mailed or sent for you. Printing opens your phone's print screen, where \"Save as PDF\" keeps a copy on the phone.",
                    style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

// ---------------------------------------------------------------------- saved letters

/** Letters the member has written, with mailing dates and the dispute clock. */
@Composable
fun FcraLettersCard(vm: FcraViewModel, onOpen: (FcraLetter) -> Unit, onMailedRequest: (String) -> Unit) {
    val context = LocalContext.current
    val letters by vm.letters.collectAsState()
    val now by vm.now.collectAsState()
    var confirmRemove by remember { mutableStateOf<FcraLetter?>(null) }
    if (letters.isEmpty()) return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Your letters", fontWeight = FontWeight.SemiBold)
            letters.sortedByDescending { it.createdAt }.forEach { l ->
                val c = vm.companies[l.companyId]
                val name = c?.name ?: l.companyId
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("$name: ${if (l.kind == LetterKind.REQUEST) "file request" else "dispute"}", fontWeight = FontWeight.Medium)
                    Text(statusLine(l, now), style = MaterialTheme.typography.bodySmall,
                        color = if (FcraLetters.status(l, now) == DisputeStatus.OVERDUE) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                    if (l.kind == LetterKind.DISPUTE && FcraLetters.status(l, now) == DisputeStatus.OVERDUE) {
                        Text("You can file a complaint with the CFPB and your state attorney general. Filing is up to you.",
                            style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { context.openUrl("https://www.consumerfinance.gov/complaint/") }) { Text("CFPB complaints") }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (c != null) TextButton(onClick = { onOpen(l) }) { Text("Open") }
                        when {
                            l.mailedAt == null -> TextButton(onClick = {
                                vm.markMailed(l.id, true)
                                if (l.kind == LetterKind.REQUEST) onMailedRequest(l.companyId)
                            }) { Text("I mailed it today") }
                            l.answeredAt == null -> {
                                if (l.kind == LetterKind.DISPUTE && l.deliveredAt == null)
                                    TextButton(onClick = { vm.markDelivered(l.id, true) }) { Text("It arrived today") }
                                TextButton(onClick = { vm.markAnswered(l.id, true) }) { Text("They answered") }
                                TextButton(onClick = { vm.markMailed(l.id, false) }) { Text("Not mailed yet") }
                            }
                            else -> TextButton(onClick = { vm.markAnswered(l.id, false) }) { Text("Undo answered") }
                        }
                        TextButton(onClick = { confirmRemove = l }) { Text("Remove") }
                    }
                }
                HorizontalDivider()
            }
        }
    }
    confirmRemove?.let { l ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("Remove this letter?") },
            confirmButton = { TextButton(onClick = { confirmRemove = null; vm.remove(l.id) }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { confirmRemove = null }) { Text("Cancel") } },
        )
    }
}

private fun statusLine(l: FcraLetter, now: Long): String {
    val mailed = l.mailedAt?.let { "Mailed ${fmt(it)}." }
    return when (FcraLetters.status(l, now)) {
        DisputeStatus.NOT_MAILED -> "Written ${fmt(l.createdAt)}, not mailed yet."
        DisputeStatus.ANSWERED -> listOfNotNull(mailed, "Answered ${fmt(l.answeredAt!!)}.").joinToString(" ")
        DisputeStatus.IN_THE_MAIL -> if (l.kind == LetterKind.REQUEST) mailed.orEmpty()
            else "$mailed They have ${FcraLetters.DISPUTE_DAYS} days from when it arrives, about ${fmt(FcraLetters.disputeDue(l)!!)}."
        DisputeStatus.WAITING -> "$mailed Arrived ${fmt(l.deliveredAt!!)}. Answer due by ${fmt(FcraLetters.disputeDue(l)!!)} (${FcraLetters.daysLeft(l, now)} days left)."
        DisputeStatus.OVERDUE -> "$mailed The ${FcraLetters.DISPUTE_DAYS} days ran out on ${fmt(FcraLetters.disputeDue(l)!!)} with no answer marked."
    }
}
