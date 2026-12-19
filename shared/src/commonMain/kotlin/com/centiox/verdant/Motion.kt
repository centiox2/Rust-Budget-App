package com.centiox.verdant

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.getTextLayoutResult
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay

/**
 * Mask used by animated amounts: the currency stays and every other character becomes a dot in
 * place, so each digit has its own dot to dissolve into.
 */
fun maskedMoney(full: String, currency: String): String {
    val symbol = currencySymbol(currency)
    val start = full.indexOf(symbol)
    return full.mapIndexed { i, c -> if (start >= 0 && i in start until start + symbol.length) c else '•' }.joinToString("")
}

/**
 * A premium money figure: changed digits roll like an odometer in the direction of the change,
 * and hiding or revealing balances dissolves each digit into a dot (and back) in a soft wave.
 * Reserved for headline numbers; lists use plain text.
 */
@Composable
fun RollingAmount(
    value: Long,
    currency: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 20.sp,
    color: Color = TextPrimary,
    weight: FontWeight = FontWeight.SemiBold,
    minFontSize: TextUnit = 12.sp,
    letterSpacing: TextUnit = if (fontSize.value >= 24) (-.6).sp else 0.sp,
    prefix: String = "",
    tag: String? = null,
) {
    val hidden = LocalLedger.current.hideBalances
    val full = prefix + money(value, currency)
    val text = if (hidden) maskedMoney(full, currency) else full
    var previous by remember { mutableStateOf(value) }
    val up = value >= previous
    SideEffect { previous = value }
    RollingText(
        text,
        up,
        modifier.then(if (tag != null) Modifier.testTag(tag) else Modifier),
        LocalTextStyle.current.copy(
            fontSize = fontSize,
            color = color,
            fontWeight = weight,
            letterSpacing = letterSpacing,
            // Equal-width digits stop the figure jittering while it rolls.
            fontFeatureSettings = "tnum",
        ),
        minFontSize,
    )
}

@Composable
fun RollingText(text: String, up: Boolean, modifier: Modifier, style: TextStyle, minFontSize: TextUnit) {
    val reduced = LocalReducedMotion.current
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // The figure is drawn per character; report the layout it is drawn at for tests and a11y.
    var layout by remember { mutableStateOf<(() -> TextLayoutResult)?>(null) }
    BoxWithConstraints(
        modifier.clearAndSetSemantics {
            this.text = AnnotatedString(text)
            liveRegion = LiveRegionMode.Polite
            getTextLayoutResult { results ->
                val measure = layout ?: return@getTextLayoutResult false
                results.add(measure())
                true
            }
        }
    ) {
        // Shrink to fit, like auto-size text, measured on the whole figure.
        val maxPx = constraints.maxWidth
        val fitted =
            remember(text, maxPx, style) {
                var size = style.fontSize.value
                val min = minFontSize.value.coerceAtMost(size)
                while (size > min && maxPx != Constraints.Infinity &&
                    measurer.measure(text, style.copy(fontSize = size.sp), maxLines = 1, softWrap = false).size.width > maxPx
                ) size -= 1f
                style.copy(fontSize = size.sp)
            }
        SideEffect {
            layout = {
                measurer.measure(
                    text,
                    fitted,
                    maxLines = 1,
                    softWrap = false,
                    constraints = if (maxPx == Constraints.Infinity) Constraints() else Constraints(maxWidth = maxPx),
                )
            }
        }
        if (reduced) BasicText(text, style = fitted, maxLines = 1, softWrap = false)
        else {
            // The sign and currency stay put; only the number rolls, anchored on the right.
            val lead = text.takeWhile { !it.isDigit() && it != '•' }
            val number = text.drop(lead.length)
            // Keep slots for digits that are leaving so they can fade out while the space closes.
            var shownLength by remember { mutableStateOf(number.length) }
            LaunchedEffect(number.length) {
                delay(900)
                shownLength = number.length
            }
            val slots = maxOf(shownLength, number.length)
            val height = with(density) { fitted.fontSize.toDp() }
            Row(verticalAlignment = Alignment.CenterVertically) {
                lead.forEachIndexed { index, c -> key("lead-$index") { RollingChar(c, fitted, index, up, height) } }
                (slots downTo 1).forEach { fromRight ->
                    val c = number.getOrNull(number.length - fromRight) ?: EMPTY
                    key("digit-$fromRight") { RollingChar(c, fitted, lead.length + slots - fromRight, up, height) }
                }
            }
        }
    }
}

/** Placeholder for a slot whose digit has left; it renders nothing and collapses. */
private const val EMPTY = '\u0000'

private fun isMask(c: Char) = c == '•'

@Composable
private fun RollingChar(char: Char, style: TextStyle, index: Int, up: Boolean, height: Dp) {
    var current by remember { mutableStateOf(char) }
    var previous by remember { mutableStateOf<Char?>(null) }
    var privacy by remember { mutableStateOf(false) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(char) {
        if (char == current) return@LaunchedEffect
        privacy = isMask(char) || isMask(current)
        previous = current
        current = char
        progress.snapTo(0f)
        if (privacy) {
            // Hiding or revealing: a left-to-right wave.
            delay(index * 34L)
            progress.animateTo(1f, tween(460, easing = CubicBezierEasing(.2f, 0f, 0f, 1f)))
        } else {
            // Odometer: a quick ripple from the most significant changed digit.
            delay((index * 22L).coerceAtMost(180))
            progress.animateTo(1f, spring(dampingRatio = .72f, stiffness = 340f))
        }
        previous = null
    }
    val p = progress.value
    val shift = with(LocalDensity.current) { height.toPx() * .62f }
    val direction = if (up) 1f else -1f
    Box(Modifier.animateContentSize(spring(stiffness = 500f)), contentAlignment = Alignment.Center) {
        previous?.takeIf { it != EMPTY }?.let { old ->
            BasicText(
                old.toString(),
                Modifier.graphicsLayer {
                    alpha = (1f - p * 1.4f).coerceIn(0f, 1f)
                    if (privacy) {
                        val s = 1f + .35f * p
                        scaleX = s
                        scaleY = s
                    } else translationY = -direction * shift * p
                }
                    .then(if (privacy) Modifier.blur((6 * p).dp) else Modifier),
                style = style,
                maxLines = 1,
                softWrap = false,
            )
        }
        if (current != EMPTY) BasicText(
            current.toString(),
            Modifier.graphicsLayer {
                alpha = p.coerceIn(0f, 1f)
                if (privacy) {
                    val s = .55f + .45f * p.coerceAtMost(1.05f)
                    scaleX = s
                    scaleY = s
                } else translationY = direction * shift * (1f - p)
            }
                .then(if (privacy && previous != null) Modifier.blur((7 * (1f - p).coerceAtLeast(0f)).dp) else Modifier),
            style = style,
            maxLines = 1,
            softWrap = false,
        )
    }
}
