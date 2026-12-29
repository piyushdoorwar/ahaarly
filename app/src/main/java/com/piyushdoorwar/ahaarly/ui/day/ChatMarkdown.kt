package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.ui.components.AskDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.format.ReplyLink
import com.piyushdoorwar.ahaarly.ui.components.safeOpenUrl
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TableHead
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.Parser
import org.commonmark.renderer.text.TextContentRenderer
import org.commonmark.node.Text as MarkdownText

private val markdownExtensions = listOf(TablesExtension.create())
private val parser = Parser.builder().extensions(markdownExtensions).build()
private val plainText = TextContentRenderer.builder().extensions(markdownExtensions).build()

internal fun readableMarkdown(source: String): String = runCatching {
    plainText.render(parser.parse(source))
}.getOrDefault(source)

@Composable
internal fun ChatMarkdown(source: String, modifier: Modifier = Modifier) {
    val document = remember(source) { runCatching { parser.parse(source) }.getOrNull() }
    val colors = LocalAhaarlyColors.current
    val context = LocalContext.current
    var pendingLink by remember { mutableStateOf<ReplyLink?>(null) }
    if (document == null) Text(source, modifier, color = colors.body, style = MaterialTheme.typography.bodyLarge)
    else Column(modifier, verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        MarkdownBlocks(document, onLinkClick = { pendingLink = it })
    }
    // SEC-14: nothing opens until I agree, and the question names the site that will open.
    pendingLink?.let { link ->
        AskDialog(
            onDismissRequest = { pendingLink = null },
            title = { Text("Open link?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                    Text("Destination: ${link.host}", style = MaterialTheme.typography.titleSmall)
                    Text(link.url, style = MaterialTheme.typography.bodySmall, color = colors.muted)
                }
            },
            confirmButton = {
                TextButton(onClick = { pendingLink = null; context.safeOpenUrl(link.url) }) { Text("Open") }
            },
            dismissButton = {
                TextButton(onClick = { pendingLink = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun MarkdownBlocks(node: Node, onLinkClick: (ReplyLink) -> Unit) {
    val colors = LocalAhaarlyColors.current
    val type = MaterialTheme.typography
    val links = TextLinkStyles(SpanStyle(color = colors.accent, textDecoration = TextDecoration.Underline))
    for (block in node.children()) when (block) {
        is Heading -> Text(block.inline(links, onLinkClick), style = if (block.level < 3) type.titleLarge else type.titleMedium)
        is ThematicBreak -> HorizontalDivider(color = colors.border)
        is BlockQuote -> Column(Modifier.background(colors.surfaceSubtle).padding(AhaarlySpacing.m), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
            MarkdownBlocks(block, onLinkClick)
        }
        is FencedCodeBlock -> CodeBlock(block.literal)
        is IndentedCodeBlock -> CodeBlock(block.literal)
        is TableBlock -> MarkdownTable(block, links, onLinkClick)
        is BulletList, is OrderedList -> Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
            val start = (block as? OrderedList)?.markerStartNumber ?: 1
            block.children().forEachIndexed { index, item ->
                Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                    Text(if (block is OrderedList) "${start + index}." else "•", color = colors.body)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) { MarkdownBlocks(item, onLinkClick) }
                }
            }
        }
        else -> Text(block.inline(links, onLinkClick), style = type.bodyLarge, color = colors.body)
    }
}

@Composable
private fun CodeBlock(source: String) {
    Text(
        source.trimEnd(), Modifier.background(LocalAhaarlyColors.current.surfaceSubtle).horizontalScroll(rememberScrollState()).padding(AhaarlySpacing.m),
        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
    )
}

@Composable
private fun MarkdownTable(table: TableBlock, links: TextLinkStyles, onLinkClick: (ReplyLink) -> Unit) {
    val colors = LocalAhaarlyColors.current
    Column(Modifier.horizontalScroll(rememberScrollState())) {
        table.children().forEach { section ->
            section.children().forEach { row ->
                Row(Modifier.background(if (section is TableHead) colors.surfaceSubtle else colors.background)) {
                    row.children().forEach { cell ->
                        Text(cell.inline(links, onLinkClick), Modifier.width(144.dp).padding(AhaarlySpacing.s),
                            style = if (section is TableHead) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium)
                    }
                }
                HorizontalDivider(color = colors.border)
            }
        }
    }
}

private fun Node.inline(links: TextLinkStyles, onLinkClick: (ReplyLink) -> Unit): AnnotatedString = buildAnnotatedString {
    fun appendChildren(parent: Node) {
        parent.children().forEach { node ->
            when (node) {
                is MarkdownText -> append(node.literal)
                is Code -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(node.literal) }
                is Emphasis -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { appendChildren(node) }
                // DESIGN.md: DM Sans 400, 500, 600 only, so bold is 600.
                is StrongEmphasis -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { appendChildren(node) }
                is HardLineBreak, is SoftLineBreak -> append('\n')
                // APP-12 / SEC-14: only a plain https address with a host can be tapped.
                is Link -> {
                    val link = ReplyLink.read(node.destination)
                    if (link != null) {
                        withLink(LinkAnnotation.Clickable(tag = link.url, styles = links) { onLinkClick(link) }) {
                            appendChildren(node)
                        }
                    } else appendChildren(node)
                }
                else -> appendChildren(node)
            }
        }
    }
    appendChildren(this@inline)
}

/** What a reply shows and which addresses it makes tappable, for tests (SEC-14). */
internal fun chatInlineText(source: String): String =
    parser.parse(source).children().joinToString("\n") { it.inline(TextLinkStyles()) {}.text }

internal fun chatLinkTargets(source: String): List<String> = parser.parse(source).children().flatMap { block ->
    val text = block.inline(TextLinkStyles()) {}
    text.getLinkAnnotations(0, text.length).mapNotNull { (it.item as? LinkAnnotation.Clickable)?.tag }
}.toList()

private fun Node.children(): Sequence<Node> = generateSequence(firstChild) { it.next }
