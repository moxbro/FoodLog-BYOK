package de.mox.foodlog.ui.today

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import de.mox.foodlog.R

/**
 * Google Play asks for a way to report offensive AI output. There is no server: the report goes by e-mail to the
 * support address, or, while none is set, as a new issue in the public repository. Nothing is sent without this step.
 */
@Composable
internal fun AiReportButton(answer: String) {
    var open by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val email = stringResource(R.string.support_email)
    val issues = stringResource(R.string.support_issues_url)
    TextButton(onClick = { open = true }) { Text(stringResource(R.string.report_answer)) }
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(R.string.report_answer)) },
        text = { Text(stringResource(if (email.isNotBlank()) R.string.report_text_mail else R.string.report_text_issue)) },
        confirmButton = {
            TextButton(onClick = {
                open = false
                val subject = "FoodLog BYOK: AI answer report"
                val body = answer.take(3000)
                val intent = if (email.isNotBlank()) {
                    Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$email?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}"))
                } else {
                    Intent(Intent.ACTION_VIEW, Uri.parse("$issues?title=${Uri.encode(subject)}&body=${Uri.encode(body)}"))
                }
                try {
                    context.startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    // No mail app or browser: nothing to hand the report to.
                }
            }) { Text(stringResource(R.string.report_send)) }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.add_cancel)) } },
    )
}
