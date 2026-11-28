package app.busarrivals.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Surface
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.busarrivals.tr
import app.busarrivals.ui.theme.Pal

const val FEEDBACK_EMAIL = "busarrivals@robcloud.org"

/** What the feedback email says about the phone, shown to the user before they send it. */
data class FeedbackDetails(val version: String, val device: String, val android: String, val language: String) {
    fun lines() = listOf("App: Bus Arrivals $version", "Phone: $device", "Android: $android", "Language: $language")

    companion object {
        fun current(version: String, language: String) = FeedbackDetails(
            version,
            device(Build.MANUFACTURER, Build.MODEL),
            "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            language,
        )

        /** "Samsung SM-S948B"; the model alone when it already starts with the maker ("Google Pixel 6" stays as is). */
        fun device(maker: String?, model: String?): String {
            val m = model.orEmpty().trim()
            val mk = maker.orEmpty().trim().replaceFirstChar { it.titlecase() }
            return when {
                m.isEmpty() -> mk.ifEmpty { "Unknown" }
                mk.isEmpty() || m.startsWith(mk, ignoreCase = true) -> m
                else -> "$mk $m"
            }
        }
    }
}

fun feedbackSubject(version: String) = "Bus Arrivals $version feedback"

fun feedbackBody(message: String, d: FeedbackDetails) = message.trim() + "\n\n---\n" + d.lines().joinToString("\n") + "\n"

/** A mailto draft for the phone's email app. The address, subject and body go in both the URI and the extras: apps read one or the other. */
fun feedbackIntent(message: String, d: FeedbackDetails): Intent {
    val subject = feedbackSubject(d.version)
    val body = feedbackBody(message, d)
    return Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$FEEDBACK_EMAIL?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}"))
        .putExtra(Intent.EXTRA_EMAIL, arrayOf(FEEDBACK_EMAIL)).putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, body)
}

@Composable
fun FeedbackDialog(details: FeedbackDetails, onSend: (String) -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(28.dp), color = Pal.current.bg) { FeedbackForm(details, onSend, onDismiss) }
    }
}

/** The dialog's contents, apart so tests can render it (a text field in a dialog never idles under Robolectric). */
@Composable
fun FeedbackForm(details: FeedbackDetails, onSend: (String) -> Unit, onDismiss: () -> Unit) {
    val pal = Pal.current
    var text by rememberSaveable { mutableStateOf("") }
    Column(Modifier.padding(24.dp).verticalScroll(rememberScrollState())) {
        Text(tr("Send feedback", "提供意見"), color = pal.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text(
            tr("Tell us what's wrong or what you'd like. Your email app opens with this ready to send to $FEEDBACK_EMAIL.",
                "告訴我們遇到的問題或你的建議。你的電郵應用程式會開啟，預備寄到 $FEEDBACK_EMAIL。"),
            color = pal.subtext, fontSize = 14.sp, lineHeight = 20.sp,
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = text, onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth(), minLines = 4, maxLines = 8,
            placeholder = { Text(tr("Your feedback", "你的意見"), color = pal.subtext) },
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 16.sp, color = pal.text),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = pal.accent, unfocusedBorderColor = pal.key, cursorColor = pal.accent),
        )
        Spacer(Modifier.height(12.dp))
        Text(tr("Also included:", "同時附上："), color = pal.subtext, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        details.lines().forEach { Text(it, color = pal.subtext, fontSize = 13.sp) }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) { Text(tr("Cancel", "取消"), color = pal.accent) }
            TextButton(onClick = { onSend(text) }, enabled = text.isNotBlank()) {
                Text(tr("Send", "傳送"), color = if (text.isNotBlank()) pal.accent else pal.subtext, fontWeight = FontWeight.Bold)
            }
        }
    }
}
