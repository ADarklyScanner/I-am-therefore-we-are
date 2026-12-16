package com.fauxx.we.links

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.fauxx.R
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Shows up in the share sheet and in the text-selection menu as "Clean link". Shared text comes
 * back out through the share sheet with tracking tags removed; selected text is replaced in place,
 * or copied when the app it came from doesn't allow edits. No screen of its own.
 */
@AndroidEntryPoint
class CleanLinkActivity : ComponentActivity() {

    @Inject lateinit var rules: LinkRulesRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val intent = intent
        val (text, processText) = when (intent?.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT) to false
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString() to true
            else -> null to false
        }
        if (text.isNullOrBlank()) {
            finish()
            return
        }
        lifecycleScope.launch {
            val result = withContext(Dispatchers.Default) { rules.cleaner().cleanText(text) }
            toast(result.cleaned)
            if (processText) {
                val readOnly = intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)
                if (readOnly) copy(result.text)
                else setResult(RESULT_OK, Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, result.text))
            } else {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, result.text)
                val chooser = Intent.createChooser(send, getString(R.string.clean_link_share_title))
                    .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(this@CleanLinkActivity, CleanLinkActivity::class.java)))
                startActivity(chooser)
            }
            finish()
        }
    }

    private fun toast(cleaned: Int) {
        val msg = if (cleaned == 0) getString(R.string.clean_link_nothing)
        else resources.getQuantityString(R.plurals.clean_link_done, cleaned, cleaned)
        Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show()
    }

    private fun copy(text: String) {
        val cm = getSystemService(ClipboardManager::class.java)
        cm.setPrimaryClip(ClipData.newPlainText(getString(R.string.clean_link_label), text))
    }
}
