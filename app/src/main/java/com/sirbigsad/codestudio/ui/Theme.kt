package com.sirbigsad.codestudio.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import com.sirbigsad.codestudio.logic.Highlighter
import com.sirbigsad.codestudio.logic.Lang
import com.sirbigsad.codestudio.logic.Tok

object Palette {
    val bg = Color(0xFF16181D)
    val panel = Color(0xFF1C1F26)
    val raised = Color(0xFF252932)
    val line = Color(0xFF2E333D)
    val text = Color(0xFFD7DAE0)
    val dim = Color(0xFF8B93A1)
    val accent = Color(0xFF7AA2FF)
    val good = Color(0xFF5FCB8A)
    val bad = Color(0xFFFF6B6B)
    val warn = Color(0xFFFFC66D)
    val added = Color(0x3328A745)
    val removed = Color(0x33FF4D4D)
    val match = Color(0x55FFC66D)
    val matchNow = Color(0xAAFFC66D)
    val errorLine = Color(0x40FF6B6B)
}

private val scheme = darkColorScheme(
    primary = Palette.accent,
    onPrimary = Color(0xFF0B1530),
    secondary = Palette.warn,
    background = Palette.bg,
    onBackground = Palette.text,
    surface = Palette.bg,
    onSurface = Palette.text,
    surfaceVariant = Palette.raised,
    onSurfaceVariant = Palette.dim,
    surfaceContainer = Palette.panel,
    surfaceContainerHigh = Palette.raised,
    surfaceContainerHighest = Palette.line,
    outline = Palette.line,
    error = Palette.bad,
)

@Composable
fun StudioTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = scheme, content = content)

/** Same font size and line height everywhere code is shown, so line numbers line up. */
val codeStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 13.sp,
    lineHeight = 20.sp,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    color = Palette.text,
)

private fun styleOf(t: Tok): SpanStyle = when (t) {
    Tok.Keyword -> SpanStyle(color = Color(0xFFCC7832), fontWeight = FontWeight.SemiBold)
    Tok.Str -> SpanStyle(color = Color(0xFF8DBF6E))
    Tok.Comment -> SpanStyle(color = Color(0xFF7A8290), fontStyle = FontStyle.Italic)
    Tok.Number -> SpanStyle(color = Color(0xFF6CB6FF))
    Tok.Annotation -> SpanStyle(color = Color(0xFFD4C55A))
    Tok.Type -> SpanStyle(color = Color(0xFFC59BF2))
    Tok.Tag -> SpanStyle(color = Color(0xFFE8BF6A))
    Tok.Attr -> SpanStyle(color = Color(0xFF9CC4FF))
    Tok.Key -> SpanStyle(color = Color(0xFFE8A06A))
    Tok.Heading -> SpanStyle(color = Palette.warn, fontWeight = FontWeight.Bold)
    Tok.Punct -> SpanStyle(color = Color(0xFFCC7832))
}

/** Colours code as you type without changing the text itself. */
class CodeColors(
    private val lang: Lang,
    private val matches: List<IntRange> = emptyList(),
    private val current: Int = -1,
    private val markLine: IntRange? = null,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val s = text.text
        val b = AnnotatedString.Builder(s)
        if (s.length < 300_000) {
            for (sp in Highlighter.spans(s, lang)) b.addStyle(styleOf(sp.tok), sp.start, sp.end)
        }
        markLine?.let { r ->
            val a = r.first.coerceIn(0, s.length)
            val z = (r.last + 1).coerceIn(a, s.length)
            if (z > a) b.addStyle(SpanStyle(background = Palette.errorLine), a, z)
        }
        matches.forEachIndexed { i, r ->
            if (r.last < s.length) {
                b.addStyle(SpanStyle(background = if (i == current) Palette.matchNow else Palette.match), r.first, r.last + 1)
            }
        }
        return TransformedText(b.toAnnotatedString(), OffsetMapping.Identity)
    }

    override fun equals(other: Any?) = other is CodeColors && other.lang == lang &&
        other.matches == matches && other.current == current && other.markLine == markLine
    override fun hashCode() = lang.hashCode() * 31 + matches.hashCode() * 7 + current + (markLine?.hashCode() ?: 0)
}
