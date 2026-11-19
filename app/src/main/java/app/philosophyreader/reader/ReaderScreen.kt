package app.philosophyreader.reader

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.philosophyreader.AppContainer
import app.philosophyreader.data.db.ConceptItemType
import app.philosophyreader.ui.Nav
import app.philosophyreader.ui.Route
import app.philosophyreader.ui.components.ErrorBox
import app.philosophyreader.ui.components.copyText
import app.philosophyreader.ui.components.openUrl
import app.philosophyreader.ui.theme.PhilTheme
import app.philosophyreader.ui.theme.resolveTheme
import androidx.compose.foundation.isSystemInDarkTheme
import kotlin.math.roundToInt

private val TOP_BAR = 56.dp
private val FOOTER = 34.dp

@Composable
fun ReaderScreen(container: AppContainer, nav: Nav, route: Route.Reader) {
    val vm: ReaderViewModel = viewModel(key = route.toString()) { ReaderViewModel(container, route) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val settings by container.settings.reader.collectAsStateWithLifecycle(initialValue = null)
    val context = LocalContext.current
    val c = PhilTheme.colors
    val density = LocalDensity.current
    val systemDark = isSystemInDarkTheme()

    LaunchedEffect(vm) { vm.nav.collect { nav.open(it) } }
    LaunchedEffect(vm) { vm.external.collect { openUrl(context, it) } }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val s = settings
    if (s != null) {
        val layout = ReaderLayout(
            resolvedTheme = resolveTheme(s, systemDark),
            padTop = (TOP_BAR + 12.dp).value.roundToInt(),
            padBottom = (FOOTER + navBottom + 64.dp).value.roundToInt(),
            railTop = (TOP_BAR + 16.dp).value.roundToInt(),
            railBottom = (FOOTER + navBottom + 16.dp).value.roundToInt(),
        )
        LaunchedEffect(layout) { vm.setLayout(layout) }
    }

    BackHandler(enabled = ui.selection != null || ui.focus) {
        if (ui.selection != null) vm.clearSelection() else vm.toggleFocus()
    }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.startTts() }
    val startTts = {
        if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.startTts()
    }

    Box(Modifier.fillMaxSize().background(c.bg)) {
        // Status-bar strip so text never scrolls under the clock.
        Box(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).background(c.bg))
        BoxWithConstraints(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        ) {
            val maxW = maxWidth
            val maxH = maxHeight
            ReaderWebView(vm.js, vm::onJsMessage, Modifier.fillMaxSize(), onCreated = vm::webViewCreated)

            if (ui.loading) {
                Box(Modifier.fillMaxSize().background(c.bg), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = c.accent, strokeWidth = 2.5.dp, modifier = Modifier.size(30.dp))
                }
            }
            ui.error?.let { err ->
                Box(Modifier.fillMaxSize().background(c.bg).padding(top = TOP_BAR), contentAlignment = Alignment.Center) {
                    ErrorBox(err, onRetry = { vm.load(force = true) })
                }
            }

            // Top bar
            AnimatedVisibility(
                visible = (ui.chrome && !ui.focus) || ui.loading || ui.error != null,
                enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut(),
            ) {
                TopBar(ui, onBack = nav.back, onBookmark = {
                    val bm = ui.entryBookmark
                    if (bm != null) vm.openSheet(Sheet.Folders(bm.id, ui.title)) else vm.bookmark()
                }, onText = { vm.openSheet(Sheet.TextSettings) }, onSections = { vm.openSheet(Sheet.Sections) }, onMore = { vm.openSheet(Sheet.More) })
            }

            // Banners under the top bar
            Column(
                Modifier.align(Alignment.TopCenter).padding(top = TOP_BAR + 6.dp).widthIn(max = 560.dp).padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (ui.newVersion) Banner("This entry has been revised.", "Load new version") { vm.reloadNewVersion() }
                else if (ui.revisedNote != null && !ui.loading && ui.chrome) {
                    Banner("Revised entry · ${ui.revisedNote}", "Dismiss") { vm.dismissRevised() }
                }
            }

            // Footer
            if (!ui.focus && !ui.loading && ui.error == null) {
                Footer(ui, navBottom, Modifier.align(Alignment.BottomCenter))
            }

            // "Back to where I was" chip after an internal jump
            ui.backAnchor?.let {
                Row(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = navBottom + FOOTER + 12.dp)
                        .clip(RoundedCornerShape(20.dp)).background(c.selBar).padding(start = 6.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = vm::goBackToAnchor) {
                        Icon(Icons.AutoMirrored.Outlined.Undo, null, tint = c.selInk, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Back to where I was", color = c.selInk)
                    }
                    IconButton(onClick = vm::dismissBackAnchor, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.Close, "Dismiss", tint = c.selInk, modifier = Modifier.size(16.dp))
                    }
                }
            }

            // Selection bar
            val sel = ui.selection
            if (sel != null && ui.sheet == null) {
                SelectionBar(
                    sel = sel, maxW = maxW, maxH = maxH,
                    onColor = { vm.annotate(it) },
                    onNote = { vm.openSheet(Sheet.NoteEditor(null, sel, "")) },
                    onLookup = { vm.openSheet(Sheet.Lookup(sel)) },
                    onConcept = {
                        vm.openSheet(Sheet.ConceptPick(ConceptPayload(sel.text, ConceptItemType.PASSAGE, sel.text, "", selection = sel)))
                    },
                    onCopy = { copyText(context, sel.text); vm.clearSelection() },
                    onCite = { copyText(context, vm.citation(sel), "Copied with citation"); vm.clearSelection() },
                )
            }

            ui.message?.let { m ->
                LaunchedEffect(m) { kotlinx.coroutines.delay(3500); vm.message(null) }
                Snackbar(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = navBottom + FOOTER + 8.dp, start = 12.dp, end = 12.dp).widthIn(max = 560.dp),
                    containerColor = c.selBar, contentColor = c.selInk,
                ) { Text(m) }
            }
        }

        ReaderSheets(vm, ui, container, nav, startTts)
    }
}

@Composable
private fun TopBar(ui: ReaderUi, onBack: () -> Unit, onBookmark: () -> Unit, onText: () -> Unit, onSections: () -> Unit, onMore: () -> Unit) {
    val c = PhilTheme.colors
    Row(
        Modifier.fillMaxWidth().height(TOP_BAR).background(c.bg).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = c.ink) }
        Text(
            if (ui.isPage) ui.pageTitle.ifBlank { "Supplement" } else if (ui.percent > 0.02f) ui.title else "",
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
            style = MaterialTheme.typography.titleSmall, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (!ui.isPage && !ui.loading && ui.error == null) {
            IconButton(onClick = onBookmark) {
                Icon(if (ui.entryBookmark != null) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                    if (ui.entryBookmark != null) "Bookmarked" else "Bookmark", tint = if (ui.entryBookmark != null) c.accent else c.ink)
            }
            IconButton(onClick = onSections) { Icon(Icons.AutoMirrored.Outlined.Notes, "Sections", tint = c.ink) }
        }
        IconButton(onClick = onText) { Icon(Icons.Outlined.TextFields, "Text settings", tint = c.ink) }
        if (!ui.isPage) IconButton(onClick = onMore) { Icon(Icons.Outlined.MoreVert, "More", tint = c.ink) }
    }
}

@Composable
private fun Footer(ui: ReaderUi, navBottom: Dp, modifier: Modifier) {
    val c = PhilTheme.colors
    val title = ui.sections.firstOrNull { it.id == ui.currentSection }?.title ?: ""
    Row(
        modifier.fillMaxWidth().background(c.bg).padding(bottom = navBottom).height(FOOTER).padding(start = 26.dp, end = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, modifier = Modifier.weight(1f), color = c.ink3, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.width(12.dp))
        Text("${(ui.percent * 100).roundToInt()}%", color = c.ink2, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Banner(text: String, action: String, onAction: () -> Unit) {
    val c = PhilTheme.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.badgeSoft).padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, modifier = Modifier.weight(1f), color = c.ink, style = MaterialTheme.typography.bodySmall, maxLines = 3)
        TextButton(onClick = onAction) { Text(action, color = c.badge) }
    }
}

private val HL_COLORS = listOf("yellow", "green", "blue", "pink")

@Composable
private fun SelectionBar(
    sel: SelectionInfo, maxW: Dp, maxH: Dp,
    onColor: (String) -> Unit, onNote: () -> Unit, onLookup: () -> Unit, onConcept: () -> Unit,
    onCopy: () -> Unit, onCite: () -> Unit,
) {
    val c = PhilTheme.colors
    val barW = minOf(maxW - 16.dp, 440.dp)
    // On narrow phones the colours and the actions get a row each, so nothing scrolls out of view.
    val twoRows = barW < 420.dp
    val barH = if (twoRows) 100.dp else 56.dp
    // Rect is in CSS px == dp because the reader uses width=device-width at scale 1.
    val above = sel.rect.top.dp - barH - 14.dp
    val y = if (above > TOP_BAR) above else minOf(sel.rect.bottom.dp + 30.dp, maxH - barH - 60.dp)
    val cx = ((sel.rect.left + sel.rect.right) / 2f).dp
    val x = (cx - barW / 2).coerceIn(8.dp, (maxW - barW - 8.dp).coerceAtLeast(8.dp))
    val dots: @Composable () -> Unit = {
        HL_COLORS.forEach { col ->
            Box(Modifier.size(40.dp).clickable(onClickLabel = "Highlight $col") { onColor(col) }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(20.dp).clip(CircleShape).background(c.swatch(col)).border(1.5.dp, c.selInk.copy(alpha = 0.25f), CircleShape))
            }
        }
    }
    val actions: @Composable () -> Unit = {
        BarAction(Icons.Outlined.EditNote, "Note", onNote)
        BarAction(Icons.Outlined.Search, "Look up", onLookup, key = true)
        BarAction(Icons.Outlined.Lightbulb, "Concept", onConcept)
        BarAction(Icons.Outlined.ContentCopy, "Copy", onCopy)
        BarAction(Icons.Outlined.FormatQuote, "Cite", onCite)
    }
    Surface(
        modifier = Modifier.offset(x = x, y = y).width(barW).height(barH),
        shape = RoundedCornerShape(16.dp), color = c.selBar, shadowElevation = if (c.flat) 0.dp else 8.dp,
        border = if (c.flat) androidx.compose.foundation.BorderStroke(1.dp, c.rule) else null,
    ) {
        if (twoRows) {
            Column(Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 2.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { dots() }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { actions() }
            }
        } else {
            Row(Modifier.fillMaxSize().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                dots()
                Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(26.dp).background(c.selInk.copy(alpha = 0.2f)))
                actions()
            }
        }
    }
}

@Composable
private fun BarAction(icon: ImageVector, label: String, onClick: () -> Unit, key: Boolean = false) {
    val c = PhilTheme.colors
    val tint = if (key) (if (c.dark) c.accent else androidx.compose.ui.graphics.Color(0xFF8FD6B7)) else c.selInk
    Column(
        Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 7.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        Text(label, color = tint, fontSize = 10.5.sp, maxLines = 1)
    }
}
