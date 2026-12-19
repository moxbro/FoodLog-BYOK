package de.mox.foodlog.ui.add

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mox.foodlog.R
import de.mox.foodlog.ui.components.FoodTextField
import de.mox.foodlog.util.MealJson

/** Clipboard helpers for the meal text format. */
object MealClipboard {
    fun copy(context: Context, text: String, toast: Int) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("FoodLog", text))
        Toast.makeText(context, toast, Toast.LENGTH_SHORT).show()
    }

    fun paste(context: Context): String? {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        return cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
    }

    /** The AI instructions bundled with the app, without the skill header. */
    fun aiPrompt(context: Context): String =
        MealJson.stripFrontMatter(context.assets.open("foodlog-gericht.md").bufferedReader().use { it.readText() })
}

/** Asks for the text of one meal (JSON) and hands the parsed meal to [onImport]. */
@Composable
fun ImportMealDialog(onDismiss: () -> Unit, onImport: (MealJson.Imported) -> Unit) {
    val context = LocalContext.current
    var text by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.import_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FoodTextField(
                    value = text, onValueChange = { text = it; error = null },
                    label = stringResource(R.string.import_hint), singleLine = false, minLines = 6, maxLines = 12,
                    isError = error != null, modifier = Modifier.fillMaxWidth().height(220.dp),
                )
                error?.let { Text(stringResource(R.string.import_err, it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { MealClipboard.paste(context)?.let { text = it; error = null } }) { Text(stringResource(R.string.import_paste)) }
                    TextButton(onClick = { MealClipboard.copy(context, MealClipboard.aiPrompt(context), R.string.import_prompt_copied) }) {
                        Text(stringResource(R.string.import_prompt_copy))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = {
                when (val r = MealJson.decode(text)) {
                    is MealJson.Parsed.Ok -> { onImport(r.meal); onDismiss() }
                    is MealJson.Parsed.Error -> error = r.detail
                }
            }) { Text(stringResource(R.string.import_confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.add_cancel)) } },
    )
}
