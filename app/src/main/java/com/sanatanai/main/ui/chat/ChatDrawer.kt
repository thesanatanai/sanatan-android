package com.sanatanai.main.ui.chat

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sanatanai.main.core.HistoryGroup
import com.sanatanai.main.core.historyGroup
import com.sanatanai.main.data.ChatSummary
import com.sanatanai.main.data.User
import com.sanatanai.main.ui.LocalStrings
import com.sanatanai.main.ui.common.CALENDAR_URL
import com.sanatanai.main.ui.common.GITA_URL
import com.sanatanai.main.ui.common.Logo
import com.sanatanai.main.ui.common.Wordmark
import com.sanatanai.main.ui.common.openInBrowser
import com.sanatanai.main.ui.common.sanatanFieldColors

@Composable
fun ChatDrawer(
    chats: List<ChatSummary>,
    currentId: String?,
    user: User,
    onNewChat: () -> Unit,
    onOpenChat: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onExport: (String) -> Unit,
    onImport: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val strings = LocalStrings.current
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    fun open(url: String) {
        if (!context.openInBrowser(url)) Toast.makeText(context, strings.noBrowser, Toast.LENGTH_SHORT).show()
    }
    var renaming by remember { mutableStateOf<ChatSummary?>(null) }
    var deleting by remember { mutableStateOf<ChatSummary?>(null) }

    val groups = remember(chats) {
        chats.sortedByDescending { it.timestamp }.groupBy { historyGroup(it.timestamp) }
    }

    ModalDrawerSheet(drawerContainerColor = colors.background) {
        Row(Modifier.padding(start = 20.dp, end = 16.dp, top = 20.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Logo(size = 28.dp)
            Spacer(Modifier.width(12.dp))
            Wordmark(strings.appName, style = MaterialTheme.typography.titleLarge)
        }
        OutlinedButton(
            onClick = onNewChat,
            shape = MaterialTheme.shapes.small,
            border = BorderStroke(1.dp, colors.outlineVariant),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 44.dp),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(strings.newChat, style = MaterialTheme.typography.labelLarge)
        }
        TextButton(
            onClick = onImport,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 44.dp),
        ) {
            Text(strings.importChat, style = MaterialTheme.typography.labelLarge)
        }

        LazyColumn(Modifier.weight(1f).padding(top = 8.dp)) {
            HistoryGroup.entries.forEach { group ->
                val chats = groups[group].orEmpty()
                if (chats.isNotEmpty()) {
                    item(key = "header-$group") {
                        Text(
                            when (group) {
                                HistoryGroup.Today -> strings.historyToday
                                HistoryGroup.Yesterday -> strings.historyYesterday
                                HistoryGroup.Last7Days -> strings.historyLast7Days
                                HistoryGroup.Older -> strings.historyOlder
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(start = 28.dp, top = 16.dp, bottom = 4.dp),
                        )
                    }
                    items(chats, key = { it.id }) { chat ->
                        ChatRow(
                            chat = chat,
                            selected = chat.id == currentId,
                            onClick = { onOpenChat(chat.id) },
                            onRename = { renaming = chat },
                            onDelete = { deleting = chat },
                            onExport = { onExport(chat.id) },
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = colors.outlineVariant)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DrawerLinkButton(strings.calendarLabel, Icons.Outlined.CalendarMonth, Modifier.weight(1f)) { open(CALENDAR_URL) }
            DrawerLinkButton(strings.gitaLabel, Icons.AutoMirrored.Outlined.MenuBook, Modifier.weight(1f)) { open(GITA_URL) }
        }
        HorizontalDivider(color = colors.outlineVariant)
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onOpenSettings).padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Initials(user.name.ifBlank { user.email })
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    user.name.ifBlank { strings.guestName },
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    user.email,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(Icons.Outlined.Settings, contentDescription = strings.settingsTitle, tint = colors.onSurfaceVariant)
        }
    }

    renaming?.let { chat ->
        var title by remember(chat.id) { mutableStateOf(chat.title) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(strings.renameChat) },
            text = {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(100) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    colors = sanatanFieldColors(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = title.isNotBlank(),
                    onClick = { onRename(chat.id, title); renaming = null },
                ) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text(strings.cancel) } },
        )
    }

    deleting?.let { chat ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(strings.deleteChat) },
            text = { Text(strings.deleteChatConfirm) },
            confirmButton = {
                TextButton(onClick = { onDelete(chat.id); deleting = null }) {
                    Text(strings.delete, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(strings.cancel) } },
        )
    }
}

@Composable
private fun DrawerLinkButton(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
        modifier = modifier.heightIn(min = 44.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ChatRow(
    chat: ChatSummary,
    selected: Boolean,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onExport: () -> Unit,
) {
    val strings = LocalStrings.current
    var menu by remember { mutableStateOf(false) }
    NavigationDrawerItem(
        label = {
            Text(
                chat.title.ifBlank { strings.untitledChat },
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        selected = selected,
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        colors = NavigationDrawerItemDefaults.colors(
            selectedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unselectedContainerColor = Color.Transparent,
            selectedTextColor = MaterialTheme.colorScheme.onSurface,
            unselectedTextColor = MaterialTheme.colorScheme.onSurface,
        ),
        // A chat still being made cannot be renamed, exported or deleted yet.
        badge = if (isDraftChat(chat.id)) {
            null
        } else {
            {
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = strings.menu,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(strings.renameChat) }, onClick = { menu = false; onRename() })
                        DropdownMenuItem(text = { Text(strings.exportChat) }, onClick = { menu = false; onExport() })
                        DropdownMenuItem(text = { Text(strings.deleteChat) }, onClick = { menu = false; onDelete() })
                    }
                }
            }
        },
        modifier = Modifier.padding(horizontal = 12.dp).heightIn(min = 44.dp),
    )
}

@Composable
fun Initials(name: String, size: Dp = 36.dp) {
    val letters = name.trim().split(' ', '@').filter { it.isNotEmpty() }.take(2).joinToString("") { it.first().uppercase() }
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.size(size),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                letters.ifEmpty { "?" },
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}
