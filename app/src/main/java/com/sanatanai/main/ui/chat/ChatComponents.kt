package com.sanatanai.main.ui.chat

import androidx.compose.animation.AnimatedContent
import com.sanatanai.main.core.matchStarts
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Rect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role as SemanticsRole
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sanatanai.main.data.Attachment
import com.sanatanai.main.ui.LocalStrings
import com.sanatanai.main.ui.common.Logo
import com.sanatanai.main.ui.common.ThinkingDots
import com.sanatanai.main.ui.common.Wordmark
import com.sanatanai.main.ui.common.copyToClipboard
import com.sanatanai.main.ui.common.dawnGlow
import com.sanatanai.main.ui.common.entrance
import com.sanatanai.main.ui.common.rememberStreamedText
import com.sanatanai.main.ui.markdown.MarkdownView
import com.sanatanai.main.ui.text
import com.sanatanai.main.ui.theme.cardColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Newest message at the bottom. The list is reversed so a growing reply stays in view. */
@Composable
fun MessageList(
    messages: List<UiMessage>,
    search: ListSearch?,
    reading: Long?,
    onRead: (UiMessage) -> Unit,
    onChatButton: (String) -> Unit,
    onRetry: () -> Unit,
) {
    val listState = rememberLazyListState()
    val newestFirst = messages.asReversed()

    // Jump to the newest message when one is added (not on every streamed word).
    LaunchedEffect(messages.size) { listState.scrollToItem(0) }

    // The last search step already scrolled to, so scrolling away and back does not jump there again.
    var revealed by remember { mutableIntStateOf(0) }
    LaunchedEffect(search?.seq) {
        val index = newestFirst.indexOfFirst { it.key == search?.messageKey }
        // Composes the message if it is off screen; it then scrolls to the match itself.
        if (index >= 0 && listState.layoutInfo.visibleItemsInfo.none { it.index == index }) listState.scrollToItem(index)
    }

    val scope = rememberCoroutineScope()
    val away by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 300 } }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            reverseLayout = true,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            items(newestFirst, key = { it.key }, contentType = { it.role }) { message ->
                // No placement animation: it would jitter while a reply streams.
                Box(Modifier.animateItem(fadeInSpec = tween(250), placementSpec = null)) {
                    val found = search?.let {
                        val current = it.index.takeIf { _ -> it.messageKey == message.key }
                        MessageSearch(
                            query = it.query,
                            current = current,
                            seq = it.seq,
                            reveal = current != null && revealed != it.seq,
                            onRevealed = { revealed = it.seq },
                        )
                    }
                    when (message.role) {
                        Role.User -> UserBubble(message, found)
                        Role.Model -> ModelMessage(message, onChatButton, onRetry, found, reading == message.key) { onRead(message) }
                    }
                }
            }
        }
        AnimatedVisibility(
            away,
            Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
            enter = scaleIn(),
            exit = scaleOut(),
        ) {
            SmallFloatingActionButton(
                onClick = { scope.launch { listState.animateScrollToItem(0) } },
                shape = CircleShape,
                containerColor = cardColor(),
                contentColor = MaterialTheme.colorScheme.onSurface,
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 2.dp, pressedElevation = 3.dp),
            ) {
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Latest reply")
            }
        }
    }
}

@Composable
private fun UserBubble(message: UiMessage, search: MessageSearch?) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 6.dp, bottomStart = 20.dp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Box(
            Modifier
                .widthIn(max = 320.dp)
                .background(colors.primary.copy(alpha = 0.10f), shape)
                .border(1.dp, colors.primary.copy(alpha = 0.22f), shape)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    message.attachments.forEach { file ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Filled.AttachFile,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = colors.onSurfaceVariant,
                            )
                            Text(
                                file.label,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        }
                    }
                    if (message.text.isNotEmpty()) {
                        SearchableText(message.text, search)
                    }
                }
            }
        }
    }
}

/** A person's message, with the search matches marked. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SearchableText(text: String, search: MessageSearch?) {
    val starts = remember(text, search?.query) { matchStarts(text, search?.query.orEmpty()) }
    val marked = buildAnnotatedString {
        append(text)
        starts.forEachIndexed { i, start ->
            val style = if (i == search?.current) {
                SpanStyle(background = Color(0xFFFF9800), color = Color.Black)
            } else {
                SpanStyle(background = Color(0x59FFC400))
            }
            addStyle(style, start, start + search!!.query.length)
        }
    }
    val requester = remember { BringIntoViewRequester() }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val margin = with(LocalDensity.current) { 96.dp.toPx() }
    LaunchedEffect(search?.seq, search?.current, layout != null) {
        if (search == null || !search.reveal) return@LaunchedEffect
        val start = starts.getOrNull(search.current ?: return@LaunchedEffect) ?: return@LaunchedEffect
        val result = layout ?: return@LaunchedEffect
        delay(100)
        val box = result.getBoundingBox(start)
        requester.bringIntoView(Rect(box.left, box.top - margin, box.right, box.bottom + margin))
        search.onRevealed()
    }
    Text(
        marked,
        style = MaterialTheme.typography.bodyLarge,
        onTextLayout = { layout = it },
        modifier = Modifier.bringIntoViewRequester(requester),
    )
}

@Composable
private fun ModelMessage(
    message: UiMessage,
    onChatButton: (String) -> Unit,
    onRetry: () -> Unit,
    search: MessageSearch?,
    reading: Boolean,
    onRead: () -> Unit,
) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val shown = rememberStreamedText(message.text, message.streaming)
        val typing = message.streaming || shown.length < message.text.length
        if (shown.isNotEmpty()) {
            MarkdownView(shown, streaming = typing, onChatButton = onChatButton, search = search)
        }
        if (typing) ThinkingDots()
        message.error?.let {
            Text(it.text(strings), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        if (message.canRetry) TextButton(onClick = onRetry) { Text(strings.retry) }
        if (!typing && message.text.isNotBlank()) {
            var copied by remember { mutableStateOf(false) }
            LaunchedEffect(copied) { if (copied) { delay(1500); copied = false } }
            Row {
                IconButton(
                    onClick = { context.copyToClipboard(message.text, strings.copied); copied = true },
                    modifier = Modifier.size(32.dp),
                ) {
                    Crossfade(copied, label = "copy") { done ->
                        Icon(
                            if (done) Icons.Filled.Check else Icons.Filled.ContentCopy,
                            contentDescription = strings.copy,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = onRead, modifier = Modifier.size(32.dp)) {
                    Icon(
                        if (reading) Icons.Filled.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = if (reading) strings.stopReading else strings.readAloud,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun EmptyChat(name: String, onPrompt: (String) -> Unit) {
    val strings = LocalStrings.current
    Column(
        Modifier.fillMaxSize().dawnGlow().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Column(Modifier.entrance(0), horizontalAlignment = Alignment.CenterHorizontally) {
            Logo(size = 56.dp)
            Spacer(Modifier.height(20.dp))
            Wordmark(
                "${strings.greetingHello}, $name",
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                strings.tagline,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(32.dp))
        Column(
            Modifier.widthIn(max = 460.dp).fillMaxWidth().entrance(1),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            strings.samplePrompts.forEach { prompt -> PromptRow(prompt) { onPrompt(prompt) } }
        }
    }
}

@Composable
private fun PromptRow(prompt: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        color = cardColor().copy(alpha = 0.85f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            prompt,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun Composer(
    draft: String,
    onDraft: (String) -> Unit,
    sending: Boolean,
    locked: Boolean,
    enhancing: Boolean,
    deepThink: Boolean,
    pending: List<Attachment>,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onAttach: () -> Unit,
    onCamera: () -> Unit,
    onVoice: () -> Unit,
    onEnhance: () -> Unit,
    onDeepThink: (Boolean) -> Unit,
    onRemoveAttachment: (Int) -> Unit,
) {
    val strings = LocalStrings.current
    val colors = MaterialTheme.colorScheme
    val canSend = !sending && !locked && (draft.isNotBlank() || pending.isNotEmpty())

    Surface(
        color = cardColor(),
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().animateContentSize().padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 8.dp),
        ) {
            if (pending.isNotEmpty()) {
                FlowRow(
                    Modifier.padding(start = 12.dp, top = 8.dp, end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    pending.forEachIndexed { index, file ->
                        InputChip(
                            selected = false,
                            onClick = { onRemoveAttachment(index) },
                            label = { Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp)) },
                            trailingIcon = { Icon(Icons.Filled.Close, contentDescription = strings.remove, modifier = Modifier.size(16.dp)) },
                        )
                    }
                }
            }
            TextField(
                value = draft,
                onValueChange = onDraft,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(strings.messageHint, color = colors.onSurfaceVariant) },
                maxLines = 6,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                    cursorColor = colors.primary,
                ),
            )
            Row(Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box {
                    var choosing by remember { mutableStateOf(false) }
                    ComposerIcon(Icons.Filled.AttachFile, strings.attach, enabled = !sending, onClick = { choosing = true })
                    DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
                        DropdownMenuItem(
                            text = { Text(strings.takePhoto) },
                            leadingIcon = { Icon(Icons.Filled.PhotoCamera, contentDescription = null) },
                            onClick = {
                                choosing = false
                                onCamera()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(strings.chooseFiles) },
                            leadingIcon = { Icon(Icons.Filled.AttachFile, contentDescription = null) },
                            onClick = {
                                choosing = false
                                onAttach()
                            },
                        )
                    }
                }
                Spacer(Modifier.size(4.dp))
                ToolPill(
                    label = strings.deepThink,
                    icon = Icons.Filled.Psychology,
                    selected = deepThink,
                    onClick = { onDeepThink(!deepThink) },
                )
                Spacer(Modifier.size(4.dp))
                if (enhancing) {
                    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = colors.onSurfaceVariant)
                    }
                } else {
                    ComposerIcon(Icons.Filled.AutoAwesome, strings.enhancePrompt, enabled = !sending, onClick = onEnhance)
                }
                Spacer(Modifier.weight(1f))
                ComposerIcon(Icons.Filled.Mic, strings.voice, enabled = !sending, onClick = onVoice)
                Spacer(Modifier.size(4.dp))
                SendButton(sending = sending, canSend = canSend, onSend = onSend, onStop = onStop)
            }
        }
    }
}

@Composable
private fun ComposerIcon(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(40.dp),
        colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
    ) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(22.dp))
    }
}

/** A small on/off toggle that sits in the composer, such as Deep Think. */
@Composable
private fun ToolPill(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val tint = if (selected) colors.primary else colors.onSurfaceVariant
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) colors.primary.copy(alpha = 0.12f) else Color.Transparent,
        contentColor = tint,
        border = BorderStroke(1.dp, if (selected) colors.primary.copy(alpha = 0.5f) else colors.outlineVariant),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

/** Send uses the same saffron-to-sindoor gradient as the app's buttons; while a reply streams it becomes Stop. */
@Composable
private fun SendButton(sending: Boolean, canSend: Boolean, onSend: () -> Unit, onStop: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    AnimatedContent(
        targetState = sending,
        transitionSpec = { fadeIn(tween(120)) togetherWith fadeOut(tween(120)) },
        label = "send",
    ) { stopping ->
        val fill: Brush = when {
            stopping -> SolidColor(colors.onSurface)
            canSend -> Brush.horizontalGradient(listOf(colors.primary, colors.secondary))
            else -> SolidColor(colors.surfaceContainerHighest)
        }
        val tint = when {
            stopping -> colors.surface
            canSend -> colors.onPrimary
            else -> colors.onSurfaceVariant.copy(alpha = 0.5f)
        }
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(fill)
                .clickable(enabled = stopping || canSend, role = SemanticsRole.Button, onClick = if (stopping) onStop else onSend),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (stopping) Icons.Filled.Stop else Icons.AutoMirrored.Filled.Send,
                contentDescription = if (stopping) strings.stop else strings.send,
                modifier = Modifier.size(20.dp),
                tint = tint,
            )
        }
    }
}
