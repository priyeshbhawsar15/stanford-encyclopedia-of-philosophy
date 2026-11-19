package app.philosophyreader.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.philosophyreader.data.sep.SectionInfo
import app.philosophyreader.ui.theme.PhilTheme
import java.text.DateFormat
import java.util.Date

/** Centers content and caps its width on tablets / landscape. */
@Composable
fun ContentWidth(max: Dp = 720.dp, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = max).fillMaxSize(), content = content)
    }
}

@Composable
fun ScreenTitle(title: String, modifier: Modifier = Modifier, actions: @Composable () -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Shrinks long titles on narrow phones / large font scales instead of truncating them.
        androidx.compose.foundation.text.BasicText(
            title, modifier = Modifier.weight(1f), maxLines = 1,
            style = androidx.compose.ui.text.TextStyle(
                fontFamily = PhilTheme.serif, fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = PhilTheme.colors.ink,
            ),
            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = 28.sp, stepSize = 1.sp),
        )
        actions()
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text.uppercase(), modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.8.sp, fontWeight = FontWeight.SemiBold),
            color = PhilTheme.colors.ink3,
        )
        action?.invoke()
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, body: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(PhilTheme.colors.accentSoft), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = PhilTheme.colors.accent)
        }
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = PhilTheme.colors.ink, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = PhilTheme.colors.ink2, textAlign = TextAlign.Center)
        if (action != null) { Spacer(Modifier.height(10.dp)); action() }
    }
}

@Composable
fun Loading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(28.dp), color = PhilTheme.colors.accent, strokeWidth = 2.5.dp)
    }
}

@Composable
fun ErrorBox(message: String, onRetry: (() -> Unit)?, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(message, color = PhilTheme.colors.ink2, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        if (onRetry != null) TextButton(onClick = onRetry) { Text("Retry") }
    }
}

/** "Revised" badge from the mockup. */
@Composable
fun Badge(text: String, modifier: Modifier = Modifier) {
    val c = PhilTheme.colors
    Text(
        text, modifier = modifier.clip(RoundedCornerShape(6.dp)).background(c.badgeSoft).padding(horizontal = 6.dp, vertical = 2.dp),
        color = c.badge, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
    )
}

@Composable
fun Dot(color: Color, size: Dp = 8.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(CircleShape).background(color))
}

/** Horizontal section rail: segments sized by words, filled by progress, as on the Home cards. */
@Composable
fun MiniRail(sections: List<SectionInfo>, read: Set<String>, percent: Float, modifier: Modifier = Modifier) {
    val c = PhilTheme.colors
    val segs = remember(sections) { railSegments(sections) }
    val total = segs.sumOf { it.second }.coerceAtLeast(1)
    var acc = 0
    Row(modifier.fillMaxWidth().height(4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        segs.forEach { (ids, words) ->
            val start = acc.toFloat() / total
            acc += words
            val end = acc.toFloat() / total
            val fill = when {
                ids.all { it in read } -> 1f
                percent >= end -> 1f
                percent <= start -> 0f
                else -> (percent - start) / (end - start)
            }
            Box(Modifier.weight(words.toFloat().coerceAtLeast(total * 0.004f)).height(4.dp).clip(RoundedCornerShape(2.dp)).background(c.rule)) {
                Box(Modifier.fillMaxWidth(fill).height(4.dp).background(c.accent))
            }
        }
    }
}

/** Groups h3/h4 sections into their parent h2 like the reader's rail does. */
fun railSegments(sections: List<SectionInfo>): List<Pair<List<String>, Int>> {
    val out = mutableListOf<Pair<MutableList<String>, Int>>()
    for (s in sections) {
        if (out.isEmpty() || s.level <= 2) out += mutableListOf(s.id) to s.words
        else { val last = out.removeAt(out.lastIndex); last.first += s.id; out += last.first to (last.second + s.words) }
    }
    return out
}

fun readingMinutes(words: Int): Int = maxOf(1, (words + 115) / 230)

fun copyText(context: Context, text: String, toast: String = "Copied") {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Philosophy Reader", text))
    if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(context, toast, Toast.LENGTH_SHORT).show()
}

fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { Toast.makeText(context, "No app can open this link", Toast.LENGTH_SHORT).show() }
}

fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

fun relativeTime(ms: Long, now: Long = System.currentTimeMillis()): String {
    val d = (now - ms) / 1000
    return when {
        d < 60 -> "just now"
        d < 3600 -> "${d / 60} min ago"
        d < 86400 -> "${d / 3600} h ago"
        d < 86400 * 7 -> "${d / 86400} d ago"
        else -> DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms))
    }
}

@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(PhilTheme.colors.rule))
}

@Composable
fun SmallGap(w: Dp = 8.dp) = Spacer(Modifier.width(w))

/** [text] with [hits] in bold, the way SEP's search page shows matched terms. */
fun highlighted(text: String, hits: List<IntRange>, hitColor: androidx.compose.ui.graphics.Color): androidx.compose.ui.text.AnnotatedString =
    androidx.compose.ui.text.buildAnnotatedString {
        append(text)
        for (r in hits) if (r.first >= 0 && r.last < text.length && !r.isEmpty())
            addStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold, color = hitColor), r.first, r.last + 1)
    }

/** Ranges in [text] where any word of [query] occurs (case-insensitive), for locally matched titles. */
fun queryHits(text: String, query: String): List<IntRange> {
    val words = query.trim().split(Regex("""\s+""")).filter { it.length >= 2 }
    val out = mutableListOf<IntRange>()
    for (w in words) {
        var i = text.indexOf(w, ignoreCase = true)
        while (i >= 0) { out += i until i + w.length; i = text.indexOf(w, i + w.length, ignoreCase = true) }
    }
    return out
}

/** Snackbar host styled like the reader's selection bar, with a themed action (Undo). */
@Composable
fun PhilSnackbarHost(state: androidx.compose.material3.SnackbarHostState, modifier: Modifier = Modifier) {
    val c = PhilTheme.colors
    androidx.compose.material3.SnackbarHost(state, modifier.widthIn(max = 560.dp)) { data ->
        androidx.compose.material3.Snackbar(data, containerColor = c.selBar, contentColor = c.selInk, actionColor = c.selInk)
    }
}
