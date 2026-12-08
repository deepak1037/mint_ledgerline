package app.ledgerline.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.ledgerline.core.Account
import app.ledgerline.core.Budgets
import app.ledgerline.core.Categories
import app.ledgerline.core.CustomCategory
import app.ledgerline.core.Money
import app.ledgerline.core.Txn

fun catColor(cat: String, custom: List<CustomCategory> = emptyList()): Color =
    if (cat == Budgets.EVERYTHING_ELSE) Color(0xFF868E96) else Color(Categories.colorOf(cat, custom))

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, L.colors.line),
    ) { Column(Modifier.padding(16.dp)) { content() } }
}

@Composable
fun PanelHeader(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (action != null) Text(action, style = MaterialTheme.typography.labelLarge, color = L.colors.accent,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onAction).padding(horizontal = 6.dp, vertical = 8.dp))
    }
}

@Composable
fun Muted(text: String, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = L.colors.muted, modifier = modifier, maxLines = maxLines, overflow = TextOverflow.Ellipsis)

@Composable
fun Dot(color: Color, size: Int = 10) = Box(Modifier.size(size.dp).clip(CircleShape).background(color))

@Composable
fun Initial(name: String, color: Color) {
    Box(Modifier.size(38.dp).clip(CircleShape).background(color.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
        Text(name.trim().take(1).uppercase(), color = color, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun AmountText(c: Long, modifier: Modifier = Modifier, strong: Boolean = false) {
    Text(
        Money.format(c, sign = true), modifier = modifier,
        style = if (strong) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
        color = if (c > 0) L.colors.income else MaterialTheme.colorScheme.onSurface,
        fontWeight = FontWeight.SemiBold, maxLines = 1,
    )
}

@Composable
fun Meter(fraction: Float, color: Color, pace: Float? = null, height: Int = 10) {
    Box(Modifier.fillMaxWidth().height(height.dp).clip(RoundedCornerShape(50)).background(L.colors.track)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(50)).background(color))
        if (pace != null && pace in 0f..1f) {
            Box(Modifier.fillMaxWidth(pace).fillMaxHeight()) {
                Box(Modifier.align(Alignment.CenterEnd).width(2.dp).fillMaxHeight().background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)))
            }
        }
    }
}

@Composable
fun TxnRow(t: Txn, account: Account?, custom: List<CustomCategory>, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Initial(t.name, catColor(t.category, custom))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (t.pending) Chip("Pending", L.colors.muted, Modifier.padding(start = 6.dp))
                if (t.splitFrom != null) Chip("Split", L.colors.muted, Modifier.padding(start = 6.dp))
            }
            val needs = t.category == Categories.UNCATEGORIZED
            Text(
                (if (needs) "Needs a category" else t.category) + (account?.let { " · ${it.name}" } ?: ""),
                style = MaterialTheme.typography.bodyMedium, color = if (needs) L.colors.warn else L.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            AmountText(t.amount)
            if (t.hidden) Muted("Excluded")
        }
    }
}

@Composable
fun Chip(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1,
        modifier = modifier.border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp))
}

@Composable
fun SettingRow(title: String, subtitle: String? = null, trailing: @Composable (() -> Unit)? = null, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it }.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Muted(subtitle)
        }
        if (trailing != null) { Spacer(Modifier.width(12.dp)); trailing() }
    }
}

@Composable
fun MoneyField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, supporting: String? = null) {
    OutlinedTextField(
        value = value, onValueChange = { s -> onChange(s.filter { it.isDigit() || it == '.' || it == '-' || it == ',' }) },
        label = { Text(label) }, prefix = { Text("$") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        supportingText = supporting?.let { { Text(it) } }, modifier = modifier.fillMaxWidth(),
    )
}

/** A field that opens a picker when tapped. */
@Composable
fun PickerField(label: String, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.fillMaxWidth()) {
        OutlinedTextField(value = value, onValueChange = {}, readOnly = true, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            trailingIcon = { Text("▾", color = L.colors.muted) })
        Box(Modifier.matchParentSize().clip(RoundedCornerShape(4.dp)).clickable(onClick = onClick))
    }
}

/** A searchable list of choices in a dialog. Each option is (value, label, optional group header). */
@Composable
fun ChoiceDialog(title: String, options: List<Triple<String, String, String?>>, selected: String?, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var q by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                if (options.size > 12) OutlinedTextField(q, { q = it }, placeholder = { Text("Search") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp))
                val shown = options.filter { q.isBlank() || it.second.contains(q, ignoreCase = true) || (it.third?.contains(q, ignoreCase = true) == true) }
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    var lastGroup: String? = null
                    shown.forEach { opt ->
                        if (opt.third != null && opt.third != lastGroup) {
                            val g = opt.third
                            item(key = "g-$g") { Text(g!!, style = MaterialTheme.typography.labelMedium, color = L.colors.muted, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)) }
                            lastGroup = g
                        }
                        item(key = "o-${opt.first}-${opt.third}") {
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onPick(opt.first) }.heightIn(min = 44.dp).padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(opt.second, modifier = Modifier.weight(1f), fontWeight = if (opt.first == selected) FontWeight.Bold else FontWeight.Normal)
                                if (opt.first == selected) Text("✓", color = L.colors.accent)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

fun categoryOptions(tree: Map<String, List<String>>, parents: Boolean, everythingElse: Boolean = false): List<Triple<String, String, String?>> {
    val out = mutableListOf<Triple<String, String, String?>>()
    if (everythingElse) out += Triple(Budgets.EVERYTHING_ELSE, "Everything else", null)
    tree.forEach { (p, subs) ->
        if (parents) out += Triple(p, "All $p", p)
        subs.forEach { out += Triple(it, it, p) }
    }
    return out
}

@Composable
fun ConfirmDialog(title: String, body: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(body) },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text(confirm, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
fun EmptyNote(text: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 24.dp), contentAlignment = Alignment.Center) { Muted(text) }
}

@Composable
fun Divider() = HorizontalDivider(color = L.colors.line)

@Composable
fun <T> SimpleList(items: List<T>, key: (T) -> Any, row: @Composable (T) -> Unit) {
    LazyColumn { items(items, key = key) { row(it) } }
}
