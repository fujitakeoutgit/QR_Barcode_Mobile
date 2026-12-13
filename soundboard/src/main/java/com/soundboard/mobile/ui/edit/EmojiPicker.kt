package com.soundboard.mobile.ui.edit

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val EmojiGroups: List<Pair<String, List<String>>> = listOf(
    "Faces" to "😀 😂 🤣 😅 😊 😍 😎 🤓 🤔 🤨 😐 😏 😬 🙄 😴 🤯 😱 😭 😡 🤬 🥳 🤡 👻 💀 👽 🤖 💩 😈 🙈 🫡".split(" "),
    "People" to "👏 🙌 👍 👎 👋 🤘 ✌️ 🤞 💪 🙏 🫶 👀 👂 🗣️ 💃 🕺 🤸 🧙 🦸 🥷".split(" "),
    "Music" to "🎵 🎶 🎤 🎧 🎸 🎹 🥁 🎺 🎷 🪕 🎻 📯 🔔 🔊 📢 📣 🎙️ 📻 💿 🎼".split(" "),
    "Fun" to "🎉 🎊 🎈 🎁 🏆 🥇 ⭐ 🌟 ✨ 💥 🔥 💯 ❤️ 💔 💓 ⚡ 💣 🧨 🎯 🎲".split(" "),
    "Games" to "🎮 👾 🕹️ 🪙 💎 🍄 🗡️ 🛡️ 🏹 🔫 🚀 🛸 🧩 ♟️ 🃏 🎰".split(" "),
    "Animals" to "🐶 🐱 🐮 🐷 🐸 🐵 🐔 🦆 🦉 🐴 🦄 🐝 🦗 🐍 🦖 🐳 🐬 🦁 🐘 🐄".split(" "),
    "Things" to "⏰ 📱 💻 📺 📷 🚨 🚗 🚂 ✈️ 🚪 🔑 💰 💸 🧻 🪠 🍕 🍔 🍺 ☕ 🍿".split(" "),
    "Symbols" to "✅ ❌ ❓ ❗ ⚠️ 🚫 💤 🔴 🟢 🔵 🟡 ⬆️ ⬇️ ➡️ 🔁 ⏸️ ▶️ ⏹️ 🆗 🆘".split(" "),
    "Weather" to "☀️ 🌙 ⛈️ 🌧️ ❄️ 🌪️ 🌊 🌈 🌋 🌍".split(" "),
)

/** Pick an emoji (or type any short text) to show on a pad. */
@Composable
fun EmojiPickerDialog(current: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var custom by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose an icon") },
        text = {
            Column {
                OutlinedTextField(
                    value = custom,
                    onValueChange = { custom = it.take(8) },
                    label = { Text("Or type your own (emoji or 1–2 letters)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(44.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.fillMaxWidth().height(340.dp).padding(top = 12.dp),
                ) {
                    EmojiGroups.forEach { (title, emojis) ->
                        item(span = { GridItemSpan(maxLineSpan) }, key = "h-$title") {
                            Text(
                                title,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                            )
                        }
                        items(emojis, key = { "$title-$it" }) { e ->
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onPick(e) },
                            ) {
                                Text(e, fontSize = 26.sp)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onPick(custom.trim()) }, enabled = custom.isNotBlank()) { Text("Use") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
