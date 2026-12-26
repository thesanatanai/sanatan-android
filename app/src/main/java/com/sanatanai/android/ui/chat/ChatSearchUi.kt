package com.sanatanai.android.ui.chat

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import com.sanatanai.android.core.Markdown
import com.sanatanai.android.core.matchStarts
import com.sanatanai.android.core.searchSegments
import com.sanatanai.android.ui.LocalStrings

/** What the message list is asked to show: every [query] match, and one of them in view. */
data class ListSearch(val query: String, val messageKey: Long?, val index: Int, val seq: Int)

/** The part of a search that concerns one message. [current] is set on the message with the current match. */
class MessageSearch(
    val query: String,
    val current: Int?,
    val seq: Int,
    /** The current match has not been scrolled to yet. */
    val reveal: Boolean,
    val onRevealed: () -> Unit,
)

private data class Hit(val messageKey: Long, val index: Int)

/** The open chat's search box. */
@Stable
class ChatSearchState {
    var open by mutableStateOf(false)
    var query by mutableStateOf("")
        private set
    private var messages by mutableStateOf(emptyList<UiMessage>())
    private var selected by mutableIntStateOf(0)
    private var seq by mutableIntStateOf(0)
    /** Parsed once per message text: a reply is slow to parse, and only the newest one changes. */
    private val segments = HashMap<String, List<String>>()
    private var cached: Triple<List<UiMessage>, String, List<Hit>>? = null

    private val hits: List<Hit>
        get() {
            val all = messages
            val text = query
            cached?.let { (m, q, found) -> if (m === all && q == text) return found }
            val found = if (text.isBlank()) emptyList() else all.flatMap { message ->
                val count = segmentsOf(message).sumOf { matchStarts(it, text).size }
                List(count) { Hit(message.key, it) }
            }
            cached = Triple(all, text, found)
            return found
        }

    private fun segmentsOf(message: UiMessage): List<String> =
        if (message.role == Role.User) {
            listOf(message.text)
        } else {
            segments.getOrPut(message.text) { searchSegments(Markdown.parse(message.text, false)) }
        }

    val total: Int get() = hits.size
    /** 0 when there is nothing to show. */
    val position: Int get() = if (total == 0) 0 else selected.coerceIn(0, total - 1) + 1

    val target: ListSearch?
        get() {
            if (!open || query.isBlank()) return null
            val hit = hits.getOrNull(position - 1)
            return ListSearch(query, hit?.messageKey, hit?.index ?: 0, seq)
        }

    fun update(latest: List<UiMessage>) {
        if (latest !== messages) messages = latest
    }

    /** A new query starts at the newest match. */
    fun type(text: String) {
        query = text
        selected = (total - 1).coerceAtLeast(0)
        seq++
    }

    /** -1 goes to the older match, 1 to the newer one; both wrap around. */
    fun step(by: Int) {
        if (total == 0) return
        selected = (position - 1 + by + total) % total
        seq++
    }

    fun close() {
        open = false
        query = ""
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchTopBar(search: ChatSearchState) {
    val strings = LocalStrings.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        navigationIcon = {
            IconButton(onClick = search::close) {
                Icon(Icons.Filled.Close, contentDescription = strings.closeSearch)
            }
        },
        title = {
            TextField(
                value = search.query,
                onValueChange = search::type,
                placeholder = { Text(strings.searchChat, maxLines = 1) },
                textStyle = MaterialTheme.typography.bodyLarge,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search.step(-1) }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        actions = {
            if (search.query.isNotBlank()) {
                Text(
                    if (search.total == 0) strings.noMatches else "${search.position}/${search.total}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { search.step(-1) }, enabled = search.total > 0) {
                Icon(Icons.Filled.KeyboardArrowUp, contentDescription = strings.previousMatch)
            }
            IconButton(onClick = { search.step(1) }, enabled = search.total > 0) {
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = strings.nextMatch)
            }
        },
    )
}
