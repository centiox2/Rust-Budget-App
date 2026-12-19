package com.centiox.verdant

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.centiox.verdant.resources.*
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.jetbrains.compose.resources.Font
import org.jetbrains.compose.resources.painterResource

// ---------------------------------------------------------------------------------------------
// Design tokens
// ---------------------------------------------------------------------------------------------

/** Every colour the interface uses, for one theme. */
@Immutable
data class Palette(
    val dark: Boolean,
    val canvas: Color,
    val card: Color,
    val cardHigh: Color,
    val sheet: Color,
    val dialog: Color,
    val popup: Color,
    val nav: Color,
    val segment: Color,
    val line: Color,
    val hairline: Color,
    val track: Color,
    val text: Color,
    val muted: Color,
    val subtle: Color,
    val income: Color,
    val expense: Color,
    val warning: Color,
    val error: Color,
    val transfer: Color,
    val snackbar: Color,
    val onSnackbar: Color,
)

val DarkPalette =
    Palette(
        dark = true,
        canvas = Color(0xFF0A0C0B),
        card = Color(0xFF141816),
        cardHigh = Color(0xFF1D2220),
        sheet = Color(0xFF111513),
        dialog = Color(0xFF161A18),
        popup = Color(0xFF1A1F1C),
        nav = Color(0xFF0D100E),
        segment = Color(0xFF2A302D),
        line = Color(0xFF242A27),
        hairline = Color.White.copy(alpha = .06f),
        track = Color.White.copy(alpha = .07f),
        text = Color(0xFFF3F5F2),
        muted = Color(0xFF98A29B),
        subtle = Color(0xFF6E7871),
        income = Color(0xFF5DD39E),
        expense = Color(0xFFF2777A),
        warning = Color(0xFFF0A852),
        error = Color(0xFFF3AD98),
        transfer = Color(0xFF8FB4E8),
        snackbar = Color(0xFF222826),
        onSnackbar = Color(0xFFF3F5F2),
    )

val LightPalette =
    Palette(
        dark = false,
        canvas = Color(0xFFF3F4F1),
        card = Color(0xFFFFFFFF),
        cardHigh = Color(0xFFEFF1ED),
        sheet = Color(0xFFFBFCFA),
        dialog = Color(0xFFFFFFFF),
        popup = Color(0xFFFFFFFF),
        nav = Color(0xFFFFFFFF),
        segment = Color(0xFFFFFFFF),
        line = Color(0xFFE3E6E1),
        hairline = Color.Black.copy(alpha = .07f),
        track = Color.Black.copy(alpha = .07f),
        text = Color(0xFF101512),
        muted = Color(0xFF5B655F),
        subtle = Color(0xFF89928B),
        income = Color(0xFF128A55),
        expense = Color(0xFFD03B3F),
        warning = Color(0xFFB86E0B),
        error = Color(0xFFC0392B),
        transfer = Color(0xFF2F6FCB),
        snackbar = Color(0xFF1C211E),
        onSnackbar = Color(0xFFF3F5F2),
    )

val LocalPalette = staticCompositionLocalOf { DarkPalette }

val IncomeGreen: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.income
val ExpenseRed: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.expense
val Orange: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.warning
val Muted: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.muted
val Subtle: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.subtle
val TextPrimary: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.text
val TransferBlue: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.transfer

/** Page background. */
val Canvas: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.canvas

/** Raised card surface. */
val Card: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.card

/** Inputs, chips and nested surfaces inside cards. */
val CardHigh: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.cardHigh
val Line: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.line
val Hairline: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.hairline
val Track: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.track

val LocalAccent = staticCompositionLocalOf { Color(0xFF5FD08F) }
val LocalOnAccent = staticCompositionLocalOf { Color(0xFF07110B) }
val LocalLedger = staticCompositionLocalOf { BudgetData() }
val LocalReducedMotion = staticCompositionLocalOf { false }
val LocalHaptic = staticCompositionLocalOf<() -> Unit> { {} }
val Lime: Color
    @Composable @ReadOnlyComposable get() = LocalAccent.current

/** Readable text drawn on top of a solid accent fill. */
val OnAccent: Color
    @Composable @ReadOnlyComposable get() = LocalOnAccent.current

/** Accent bright enough for dark surfaces. */
fun themeAccent(hex: String): Color {
    var color = backgroundColor(hex)
    while (color.luminance() < .32f) color = lerp(color, Color.White, .08f)
    return color
}

/** Accent dark enough to read as text on light surfaces. */
fun lightAccent(hex: String): Color {
    var color = backgroundColor(hex)
    var guard = 0
    while (color.luminance() > .16f && guard++ < 40) color = lerp(color, Color.Black, .06f)
    while (color.luminance() < .05f && guard++ < 80) color = lerp(color, Color.White, .06f)
    return color
}

val HomeBackground: Color
    @Composable get() = Canvas

@Composable
fun VerdantTheme(
    data: BudgetData = BudgetData(),
    haptic: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val family =
        FontFamily(
            Font(Res.font.poppins_regular, FontWeight.Normal),
            Font(Res.font.poppins_semibold, FontWeight.SemiBold),
        )
    val dark =
        when (data.theme) {
            "light" -> false
            "system" -> isSystemInDarkTheme()
            else -> true
        }
    val palette = if (dark) DarkPalette else LightPalette
    val accent by
        animateColorAsState(
            if (dark) themeAccent(data.backgroundColor) else lightAccent(data.backgroundColor),
            tween(if (data.reducedMotion) 0 else 350),
            label = "App palette",
        )
    CompositionLocalProvider(
        LocalPalette provides palette,
        LocalAccent provides accent,
        LocalOnAccent provides if (dark) Color(0xFF07110B) else Color.White,
        LocalLedger provides data,
        LocalReducedMotion provides data.reducedMotion,
        LocalHaptic provides if (data.haptics) haptic else ({}),
        LocalContentColor provides palette.text,
        LocalStrings provides stringsFor(data.language),
        LocalTextStyle provides
            androidx.compose.ui.text.TextStyle(fontFamily = family, fontSize = 14.sp),
        androidx.compose.foundation.text.selection.LocalTextSelectionColors provides
            androidx.compose.foundation.text.selection.TextSelectionColors(
                accent,
                accent.copy(alpha = .28f),
            ),
    ) {
        content()
    }
}

@Composable
fun displayMoney(value: Long, currency: String): String =
    if (LocalLedger.current.hideBalances) "••••" else money(value, currency)

@Composable
fun AmountText(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 20.sp,
    color: Color = LocalContentColor.current,
    weight: FontWeight = FontWeight.SemiBold,
    textAlign: TextAlign = TextAlign.Start,
    minFontSize: TextUnit = 11.sp,
) {
    BasicText(
        text,
        modifier,
        style =
            LocalTextStyle.current.copy(
                fontSize = fontSize,
                color = color,
                fontWeight = weight,
                textAlign = textAlign,
                letterSpacing = if (fontSize.value >= 24) (-.6).sp else 0.sp,
            ),
        maxLines = 1,
        softWrap = false,
        autoSize =
            TextAutoSize.StepBased(
                minFontSize = minOf(minFontSize.value, fontSize.value).sp,
                maxFontSize = fontSize,
            ),
    )
}

// ---------------------------------------------------------------------------------------------
// Motion
// ---------------------------------------------------------------------------------------------

/** Fades and lifts content into place on first appearance, staggered by [index]. */
@Composable
fun Modifier.reveal(index: Int = 0): Modifier {
    if (LocalReducedMotion.current) return this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(520, delayMillis = (index * 55).coerceAtMost(400), easing = CubicBezierEasing(.2f, 0f, 0f, 1f)))
    }
    return this.graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 18.dp.toPx()
    }
}

/** Gentle spring scale while pressed. */
@Composable
fun Modifier.pressScale(interaction: androidx.compose.foundation.interaction.InteractionSource): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val reduced = LocalReducedMotion.current
    val scale by animateFloatAsState(if (pressed) .975f else 1f, if (reduced) snap() else spring(.6f, 700f), label = "Press")
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

// ---------------------------------------------------------------------------------------------
// Surfaces and layout primitives
// ---------------------------------------------------------------------------------------------

@Composable
fun SurfaceCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(18.dp),
    color: Color = Card,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Column(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.pressScale(interaction) else Modifier)
            .clip(shape)
            .background(color)
            .border(1.dp, Hairline, shape)
            .then(
                if (onClick != null)
                    Modifier.clickable(interaction, LocalIndication.current, role = Role.Button, onClick = onClick)
                else Modifier
            )
            .padding(padding),
        content = content,
    )
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    SurfaceCard(modifier, padding = PaddingValues(0.dp), content = content)

/** Large page title used by every primary tab. */
@Composable
fun ScreenHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 26.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-.5).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null)
                Text(subtitle, fontSize = 12.sp, color = Muted, maxLines = 1)
        }
        Row(verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/** Header for full-screen secondary pages opened from More. */
@Composable
fun DetailHeader(title: String, onBack: () -> Unit, backDescription: String = "Back") {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onBack) { Icon(Icons.Outlined.ArrowBack, backDescription, Modifier.size(22.dp)) }
        Text(
            title,
            Modifier.weight(1f).padding(start = 4.dp),
            fontSize = 19.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun RoundAction(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = TextPrimary,
    size: Dp = 44.dp,
    badge: Int = 0,
    container: Color = CardHigh,
) {
    Box(modifier) {
        IconButton(
            onClick = onClick,
            modifier =
                Modifier.size(size).clip(CircleShape).background(container).border(1.dp, Hairline, CircleShape),
        ) {
            Icon(icon, description, tint = tint, modifier = Modifier.size(20.dp))
        }
        if (badge > 0)
            Box(
                Modifier.align(Alignment.TopEnd)
                    .offset(x = 2.dp, y = (-2).dp)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(ExpenseRed),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (badge > 9) "9+" else badge.toString(), fontSize = 9.sp, color = Color.White)
            }
    }
}

@Composable
fun IconBadge(icon: ImageVector, tint: Color, size: Dp = 40.dp, iconSize: Dp = 20.dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * .34f)).background(tint.copy(alpha = .14f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(iconSize), tint)
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    glow: Boolean = false,
    icon: ImageVector? = null,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        containerColor = Lime,
        modifier = modifier.fillMaxWidth().heightIn(min = 54.dp),
    ) {
        CompositionLocalProvider(
            LocalContentColor provides if (enabled) OnAccent else OnAccent.copy(alpha = .6f)
        ) {
            if (icon != null) {
                Icon(icon, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    tint: Color = TextPrimary,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        containerColor = CardHigh,
        border = BorderStroke(1.dp, Hairline),
        modifier = modifier.heightIn(min = 50.dp),
    ) {
        CompositionLocalProvider(LocalContentColor provides if (enabled) tint else Muted) {
            if (icon != null) {
                Icon(icon, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    action: String? = null,
    onAction: () -> Unit = {},
    horizontalPadding: Dp = 4.dp,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = horizontalPadding).heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        if (action != null)
            TextButton(onClick = onAction, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
                Text(action, fontSize = 13.sp)
            }
    }
}

/** Small uppercase overline above a group of settings rows. */
@Composable
fun GroupLabel(text: String) {
    Text(
        tr(text).uppercase(),
        Modifier.padding(start = 6.dp, top = 6.dp, bottom = 2.dp),
        fontSize = 11.sp,
        letterSpacing = 1.1.sp,
        color = Subtle,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
fun EmptyState(
    title: String,
    description: String,
    icon: ImageVector = Icons.Outlined.AccountBalanceWallet,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconBadge(icon, Lime, 52.dp, 24.dp)
        Spacer(Modifier.height(4.dp))
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(description, fontSize = 12.sp, color = Muted, textAlign = TextAlign.Center, lineHeight = 18.sp)
        if (action != null) {
            Spacer(Modifier.height(4.dp))
            SecondaryButton(action, onAction, icon = Icons.Outlined.Add, tint = Lime)
        }
    }
}

/** Compact month switcher pill: ‹ December 2026 ›. */
@Composable
fun MonthPicker(month: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(CircleShape).background(CardHigh).border(1.dp, Hairline, CircleShape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = { onChange(shiftMonth(month, -1)) },
            enabled = month > MIN_MONTH,
            modifier = Modifier.size(40.dp),
        ) {
            Icon(Icons.Outlined.ChevronLeft, "Previous month", Modifier.size(16.dp))
        }
        Text(
            monthLabel(month),
            Modifier.widthIn(min = 112.dp),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
        IconButton(
            onClick = { onChange(shiftMonth(month, 1)) },
            enabled = month < MAX_MONTH,
            modifier = Modifier.size(40.dp),
        ) {
            Icon(Icons.Outlined.ChevronRight, "Next month", Modifier.size(16.dp))
        }
    }
}

@Composable
fun MonthBar(month: String, onChange: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonthPicker(month, onChange)
        Spacer(Modifier.weight(1f))
        if (month != currentMonth())
            TextButton(
                { onChange(currentMonth()) },
                Modifier.semantics { contentDescription = "Go to current month" },
            ) {
                Text("This month", fontSize = 12.sp)
            }
    }
}

/** A settings-style navigation row with an icon tile, title, detail and chevron. */
@Composable
fun NavRow(
    icon: ImageVector,
    title: String,
    detail: String? = null,
    tint: Color = Lime,
    titleColor: Color = TextPrimary,
    trailing: String? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        IconBadge(icon, tint, 38.dp, 19.dp)
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, color = titleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail != null)
                Text(detail, fontSize = 12.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) Text(trailing, fontSize = 12.sp, color = Muted, maxLines = 1)
        Icon(Icons.Outlined.ChevronRight, null, Modifier.size(16.dp), Subtle)
    }
}

@Composable
fun RowDivider(start: Dp = 68.dp) {
    HorizontalDivider(Modifier.padding(start = start), color = Hairline, thickness = 1.dp)
}

/** Label + value tile used for compact statistics. */
@Composable
fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    tint: Color = Muted,
    valueColor: Color = TextPrimary,
    tag: String? = null,
) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(CardHigh).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (icon != null) Icon(icon, null, Modifier.size(14.dp), tint)
            Text(label, fontSize = 12.sp, color = Muted, maxLines = 1)
        }
        AmountText(
            value,
            Modifier.fillMaxWidth().then(if (tag != null) Modifier.testTag(tag) else Modifier),
            fontSize = 17.sp,
            color = valueColor,
        )
    }
}

@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier
            .clip(CircleShape)
            .background(color.copy(alpha = .14f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        fontSize = 11.sp,
        color = color,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
    )
}

/** Mutually exclusive choice rendered as a segmented control. */
@Composable
fun SegmentedControl(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: (String) -> Boolean = { true },
    colorFor: @Composable (String) -> Color? = { null },
) {
    val reduced = LocalReducedMotion.current
    val index = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    val palette = LocalPalette.current
    BoxWithConstraints(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(CardHigh).padding(4.dp)) {
        val gap = 4.dp
        val segment = (maxWidth - gap * (options.size - 1)) / options.size
        val offset by
            animateDpAsState(
                (segment + gap) * index,
                if (reduced) snap() else spring(dampingRatio = .78f, stiffness = 520f),
                label = "Segment indicator",
            )
        Box(
            Modifier.offset(x = offset)
                .width(segment)
                .height(40.dp)
                .then(if (palette.dark) Modifier else Modifier.shadow(3.dp, RoundedCornerShape(11.dp), ambientColor = Color.Black.copy(alpha = .12f), spotColor = Color.Black.copy(alpha = .12f)))
                .clip(RoundedCornerShape(11.dp))
                .background(palette.segment)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            options.forEach { (value, label) ->
                val isOn = value == selected
                val highlight = colorFor(value) ?: Lime
                val on = enabled(value)
                val tint by animateColorAsState(if (!on) Subtle else if (isOn) highlight else Muted, tween(if (reduced) 0 else 200), label = "Segment text")
                Box(
                    Modifier.weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .selectableTab(isOn, on) { onSelect(value) }
                        .height(40.dp)
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, fontSize = 13.sp, fontWeight = if (isOn) FontWeight.SemiBold else null, color = tint, maxLines = 1)
                }
            }
        }
    }
}

/** A number that glides to new values (instant on first show and with reduced motion). */
@Composable
fun animatedLong(target: Long): Long {
    val reduced = LocalReducedMotion.current
    val value = remember { Animatable(target.toFloat()) }
    LaunchedEffect(target) { value.animateTo(target.toFloat(), if (reduced) snap() else tween(650, easing = CubicBezierEasing(.2f, 0f, 0f, 1f))) }
    return if (value.isRunning) kotlin.math.round(value.value.toDouble()).toLong() else target
}

private fun Modifier.selectableTab(selected: Boolean, enabled: Boolean, onClick: () -> Unit) =
    this.selectable(selected, enabled = enabled, role = Role.Tab, onClick = onClick)

// ---------------------------------------------------------------------------------------------
// Transactions
// ---------------------------------------------------------------------------------------------

fun relativeDay(value: String): String {
    val date = LocalDate.parse(value)
    val now = today()
    return when (date) {
        now -> "Today"
        now.minus(1, DateTimeUnit.DAY) -> "Yesterday"
        else -> {
            val weekday = date.dayOfWeek.name.take(3).lowercase().replaceFirstChar { it.uppercase() }
            val month = date.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }
            if (date.year == now.year) "$weekday, ${date.day} $month" else "${date.day} $month ${date.year}"
        }
    }
}

@Composable
fun signedAmount(entry: Entry, currency: String): String =
    if (LocalLedger.current.hideBalances) "••••"
    else
        "${if (entry.type == "income") "+" else if (entry.type == "expense") "−" else ""}${money(entry.amount, currency)}"

@Composable
fun EntryRow(
    entry: Entry,
    currency: String,
    onClick: (Entry) -> Unit,
    modifier: Modifier = Modifier,
    showDate: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
) {
    val ledger = LocalLedger.current
    val amount = signedAmount(entry, currency)
    val stacked = LocalDensity.current.fontScale >= 1.3f || amount.length > 17
    val subtitle =
        buildList {
                add(
                    when {
                        entry.type == "transfer" ->
                            "${ledger.accountName(entry.accountId)} → ${ledger.accountName(entry.targetAccountId ?: "")}"
                        entry.splits.isNotEmpty() -> "Split · ${entry.splits.size} categories"
                        else -> entry.category
                    }
                )
                if (showDate) add(relativeDay(entry.date))
                else if (entry.type != "transfer" && ledger.accounts.count { !it.archived } > 1)
                    add(ledger.accountName(entry.accountId))
                if (entry.attachments.isNotEmpty()) add("receipt")
                if (entry.fee != null && entry.fee.amount > 0)
                    add("fee ${displayMoney(entry.fee.amount, currency)}${if (entry.fee.confirmed) "" else " est."}")
            }
            .joinToString(" · ")
    val iconTint =
        when (entry.type) {
            "income" -> IncomeGreen
            "transfer" -> TransferBlue
            else -> categoryColor(if (entry.splits.isNotEmpty()) entry.splits.first().category else entry.category)
        }
    Row(
        modifier
            .fillMaxWidth()
            .clickable { onClick(entry) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (leading != null) leading()
        IconBadge(
            when (entry.type) {
                "transfer" -> Icons.Outlined.SwapHoriz
                "income" -> if (entry.category == "Other") Icons.Outlined.SouthWest else categoryIcon(entry.category)
                else -> categoryIcon(if (entry.splits.isNotEmpty()) entry.splits.first().category else entry.category)
            },
            iconTint,
        )
        Column(Modifier.weight(1f)) {
            Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, fontSize = 12.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (stacked) {
                Spacer(Modifier.height(4.dp))
                AmountText(amount, Modifier.fillMaxWidth(), fontSize = 14.sp, color = amountColor(entry))
            }
        }
        if (!stacked)
            Column(horizontalAlignment = Alignment.End) {
                AmountText(amount, Modifier.widthIn(max = 150.dp), fontSize = 14.sp, color = amountColor(entry))
            }
    }
}

@Composable
fun amountColor(entry: Entry): Color =
    when (entry.type) {
        "income" -> IncomeGreen
        "transfer" -> Muted
        else -> TextPrimary
    }

/** Flat list of rows separated by hairlines, without date headers. */
@Composable
fun EntryRows(
    entries: List<Entry>,
    currency: String,
    onEdit: (Entry) -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 0.dp,
    showDate: Boolean = true,
) {
    Column(modifier) {
        entries.forEachIndexed { index, entry ->
            if (index > 0) RowDivider()
            EntryRow(entry, currency, onEdit, showDate = showDate)
        }
    }
}

@Composable
fun DayHeader(date: String, net: Long, currency: String) {
    Row(
        Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 14.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(relativeDay(date), Modifier.weight(1f), fontSize = 13.sp, color = Muted, fontWeight = FontWeight.SemiBold)
        if (net != 0L)
            Text(
                (if (net > 0) "+" else "") + displayMoney(net, currency),
                fontSize = 12.sp,
                color = Subtle,
            )
    }
}

// ---------------------------------------------------------------------------------------------
// Progress and charts
// ---------------------------------------------------------------------------------------------

@Composable
fun budgetColor(used: Long, limit: Long, accent: Color): Color =
    when {
        limit <= 0 -> accent
        used > limit -> ExpenseRed
        used * 100 / limit >= 80 -> Orange
        else -> accent
    }

@Composable
fun Progress(value: Float, modifier: Modifier = Modifier, color: Color = Lime, height: Dp = 6.dp) {
    val reduced = LocalReducedMotion.current
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val progress by
        animateFloatAsState(
            if (entered) value.coerceIn(0f, 1f) else 0f,
            tween(if (reduced) 0 else 600, easing = FastOutSlowInEasing),
            label = "Budget progress",
        )
    Box(modifier.fillMaxWidth().height(height).clip(CircleShape).background(Track)) {
        Box(Modifier.fillMaxWidth(progress).fillMaxHeight().clip(CircleShape).background(color))
    }
}

/** Circular progress ring with centred content. */
@Composable
fun Ring(
    value: Float,
    color: Color,
    modifier: Modifier = Modifier,
    stroke: Dp = 10.dp,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val reduced = LocalReducedMotion.current
    val animated = remember { Animatable(0f) }
    LaunchedEffect(value) { animated.animateTo(value.coerceIn(0f, 1f), tween(if (reduced) 0 else 800, easing = FastOutSlowInEasing)) }
    Box(modifier, contentAlignment = Alignment.Center) {
        val track = Track
        Canvas(Modifier.matchParentSize()) {
            val w = stroke.toPx()
            val inset = w / 2
            val arcSize = Size(size.width - w, size.height - w)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(w))
            drawArc(color, -90f, 360f * animated.value, false, Offset(inset, inset), arcSize, style = Stroke(w, cap = StrokeCap.Round))
        }
        content()
    }
}

/** Donut chart for category shares. */
@Composable
fun Donut(slices: List<Pair<Color, Long>>, modifier: Modifier = Modifier, stroke: Dp = 18.dp, content: @Composable BoxScope.() -> Unit = {}) {
    val reduced = LocalReducedMotion.current
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(slices) {
        reveal.snapTo(0f)
        reveal.animateTo(1f, tween(if (reduced) 0 else 800, easing = FastOutSlowInEasing))
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        val track = Track
        Canvas(Modifier.matchParentSize()) {
            val total = slices.sumOf { it.second }.coerceAtLeast(1)
            val w = stroke.toPx()
            val inset = w / 2
            val arc = Size(size.width - w, size.height - w)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(w))
            var start = -90f
            val gap = if (slices.size > 1) 2f else 0f
            slices.forEach { (color, value) ->
                val sweep = 360f * value / total * reveal.value
                if (sweep > gap) drawArc(color, start + gap / 2, sweep - gap, false, Offset(inset, inset), arc, style = Stroke(w))
                start += sweep
            }
        }
        content()
    }
}

/** Daily bar chart with rounded bars; today's bar is highlighted. */
@Composable
fun DailyBars(values: List<Long>, highlight: Int?, modifier: Modifier = Modifier, color: Color = Lime) {
    val reduced = LocalReducedMotion.current
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(values) {
        reveal.snapTo(0f)
        reveal.animateTo(1f, tween(if (reduced) 0 else 700, easing = FastOutSlowInEasing))
    }
    val track = Track
    Canvas(modifier) {
        val max = values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
        (0..3).forEach { i ->
            val y = size.height * i / 3f
            drawLine(track, Offset(0f, y), Offset(size.width, y), 1f)
        }
        if (values.isEmpty()) return@Canvas
        val slot = size.width / values.size
        val barWidth = (slot * .58f).coerceAtLeast(2f)
        values.forEachIndexed { i, v ->
            val h = if (v == 0L) 3f else (v.toFloat() / max * size.height * .94f * reveal.value).coerceAtLeast(3f)
            val left = i * slot + (slot - barWidth) / 2
            val c =
                if (v == 0L) track
                else if (highlight == null || i == highlight) color
                else color.copy(alpha = .45f)
            drawRoundRect(c, Offset(left, size.height - h), Size(barWidth, h), CornerRadius(barWidth / 2))
        }
    }
}

fun dailyValues(entries: List<Entry>, month: String): List<Long> {
    val date = LocalDate.parse("$month-01")
    val next = date.plus(1, DateTimeUnit.MONTH)
    val days = (next.toEpochDays() - date.toEpochDays()).toInt()
    val values = LongArray(days)
    entries.forEach { entry ->
        if (entry.date.startsWith(month)) {
            val index = entry.date.takeLast(2).toInt() - 1
            if (index in values.indices)
                values[index] +=
                    (if (entry.type == "expense") entry.amount else 0L) + (entry.fee?.amount ?: 0L)
        }
    }
    return values.toList()
}

@Composable
fun SpendingLine(
    values: List<Long>,
    modifier: Modifier = Modifier,
    color: Color = Lime,
    grid: Boolean = true,
) {
    val reduced = LocalReducedMotion.current
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(values) {
        reveal.snapTo(0f)
        reveal.animateTo(1f, tween(if (reduced) 0 else 750, easing = FastOutSlowInEasing))
    }
    val track = Track
    Canvas(modifier) {
        val max = values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
        val baseline = size.height * .9f
        if (grid)
            (0..4).forEach { i ->
                val y = size.height * .1f + i * size.height * .2f
                drawLine(track, Offset(0f, y), Offset(size.width, y), 1f)
            }
        if (values.size < 2) return@Canvas
        val points =
            values.mapIndexed { i, v ->
                Offset(i * size.width / (values.size - 1), baseline - v.toFloat() / max * size.height * .72f)
            }
        val path =
            Path().apply {
                moveTo(points[0].x, points[0].y)
                for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
            }
        val fill =
            Path().apply {
                addPath(path)
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
        clipRect(right = size.width * reveal.value) {
            drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = .2f), Color.Transparent)))
            drawPath(path, color, style = Stroke(width = 1.5.dp.toPx()))
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Categories
// ---------------------------------------------------------------------------------------------

@Composable
fun categoryIcon(name: String): ImageVector =
    when (LocalLedger.current.categoryIconKey(name)) {
        "Groceries" -> Icons.Outlined.ShoppingBasket
        "Dining" -> Icons.Outlined.Restaurant
        "Transport" -> Icons.Outlined.DirectionsBus
        "Shopping" -> Icons.Outlined.ShoppingBag
        "Utilities" -> Icons.Outlined.Bolt
        "Health" -> Icons.Outlined.FavoriteBorder
        "Entertainment" -> Icons.Outlined.Movie
        "Transaction fees" -> Icons.Outlined.ReceiptLong
        else -> Icons.Outlined.Tag
    }

private val categoryPalette =
    listOf(
        Color(0xFFE7B76C),
        Color(0xFFEE8F6B),
        Color(0xFF6FB7E6),
        Color(0xFFB794F0),
        Color(0xFFD6DD6A),
        Color(0xFFF28BA8),
        Color(0xFF66D3C4),
        Color(0xFF9AA8B8),
        Color(0xFFE6898B),
    )

@Composable
fun categoryColor(name: String): Color {
    val key = LocalLedger.current.categoryIconKey(name)
    val index = categories.indexOf(key)
    val base =
        if (index >= 0 && key == name) categoryPalette[index]
        else categoryPalette[(name.hashCode().let { if (it < 0) -it else it }) % categoryPalette.size]
    return if (LocalPalette.current.dark) base else lerp(base, Color.Black, .32f)
}

@Composable
fun CategoryMark(category: String, size: Dp = 40.dp) {
    IconBadge(categoryIcon(category), categoryColor(category), size, size / 2)
}

@Composable
fun RibbonArt(modifier: Modifier = Modifier) {
    Image(painterResource(Res.drawable.ribbon), null, modifier, contentScale = ContentScale.Crop)
}
