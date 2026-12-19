package com.centiox.verdant

import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.unit.dp

/** Small, consistent line drawings for Verdant; no Material icon or widget dependency. */
private fun strokeIcon(name: String, vararg paths: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .apply {
            paths.forEach { path ->
                addPath(
                    PathParser().parsePathString(path).toNodes(),
                    fill = null,
                    stroke = SolidColor(Color.White),
                    strokeLineWidth = 1.6f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }
        .build()

object Icons {
    object Outlined {
        val Home = strokeIcon("Home", "M3 11L12 3L21 11M5 10V21H10V15H14V21H19V10")
        val Add = strokeIcon("Add", "M12 5V19M5 12H19")
        val Close = strokeIcon("Close", "M6 6L18 18M6 18L18 6")
        val Check = strokeIcon("Check", "M5 12L10 17L20 6")
        val ArrowBack = strokeIcon("Back", "M19 12H5M11 6L5 12L11 18")
        val ArrowForward = strokeIcon("Forward", "M5 12H19M13 6L19 12L13 18")
        val NorthEast = strokeIcon("Outflow", "M5 19L19 5M7 5H19V17")
        val SouthWest = strokeIcon("Inflow", "M19 5L5 19M5 7V19H17")
        val ChevronLeft = strokeIcon("Previous", "M15 5L8 12L15 19")
        val ChevronRight = strokeIcon("Next", "M9 5L16 12L9 19")
        val ExpandMore = strokeIcon("Expand", "M6 9L12 15L18 9")
        val Search =
            strokeIcon("Search", "M10.5 3a7.5 7.5 0 1 0 0 15a7.5 7.5 0 1 0 0 -15M16 16L21 21")
        val Info =
            strokeIcon("Information", "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0 -18M12 11V17M12 7V7.01")
        val AccountBalanceWallet =
            strokeIcon(
                "Wallet",
                "M4 6H20V20H4a2 2 0 0 1 -2 -2V5a2 2 0 0 1 2 -2H17V6M16 11H22V16H16ZM18 13.5H18.01",
            )
        val Payments =
            strokeIcon(
                "Income",
                "M3 6H21V19H3ZM7 3H18M7 10H7.01M17 15H17.01M12 9a3 3 0 1 0 0 6a3 3 0 1 0 0 -6",
            )
        val ShoppingBag = strokeIcon("Bag", "M5 8H19L21 21H3ZM8 9V6a4 4 0 0 1 8 0V9")
        val ShoppingBasket =
            strokeIcon("Basket", "M3 9H21L18 21H6ZM7 9L11 3M17 9L13 3M9 13V17M15 13V17")
        val ReceiptLong =
            strokeIcon("Plan", "M5 3H19V21L16 19L13 21L10 19L7 21L5 19ZM9 7H15M9 11H15M9 15H12")
        val GridView = strokeIcon("More", "M4 4H9V9H4ZM15 4H20V9H15ZM4 15H9V20H4ZM15 15H20V20H15Z")
        val BarChart = strokeIcon("Insights", "M4 20V12M10 20V5M16 20V9M22 20V2")
        val CalendarMonth =
            strokeIcon(
                "Calendar",
                "M5 5H19a2 2 0 0 1 2 2V20H3V7a2 2 0 0 1 2 -2ZM7 2V8M17 2V8M3 10H21M7 14H8M12 14H13M17 14H18M7 17H8M12 17H13",
            )
        val NotificationsNone =
            strokeIcon("Alerts", "M6 10a6 6 0 0 1 12 0V16L20 19H4L6 16ZM10 22H14M12 2V4")
        val Tune =
            strokeIcon(
                "Preferences",
                "M3 6H8M12 6H21M3 12H14M18 12H21M3 18H6M10 18H21M8 3V9M14 9V15M6 15V21",
            )
        val Settings =
            strokeIcon(
                "Settings",
                "M9 3H15L16 6L19 7L21 12L19 15L18 18L15 19L12 21L7 19L6 16L3 15L2 10L4 7L7 6ZM12 8a4 4 0 1 0 0 8a4 4 0 1 0 0 -8",
            )
        val Palette =
            strokeIcon(
                "Palette",
                "M12 3a9 9 0 1 0 0 18H14a2 2 0 0 0 0 -4H13a2 2 0 0 1 0 -4H18a3 3 0 0 0 3 -3C21 6 17 3 12 3ZM7 10H7.01M10 6H10.01M15 6H15.01M6 14H6.01",
            )
        val ContentCopy = strokeIcon("Copy", "M9 8H21V21H9ZM4 16H3V3H15V4")
        val FileDownload = strokeIcon("Export", "M12 3V16M7 11L12 16L17 11M4 17V21H20V17")
        val FileUpload = strokeIcon("Restore", "M12 17V4M7 9L12 4L17 9M4 17V21H20V17")
        val DeleteOutline =
            strokeIcon("Delete", "M3 6H21M9 6V3H15V6M6 6L7 21H17L18 6M10 10V17M14 10V17")
        val Spa = strokeIcon("Leaf", "M5 20C3 10 7 4 20 3C20 16 14 21 5 20ZM5 20L16 9")
        val Restaurant =
            strokeIcon(
                "Dining",
                "M5 3V10M9 3V10M3 3V8a4 4 0 0 0 8 0V3M7 12V21M18 3C15 7 15 12 18 13H21V3M20 13V21",
            )
        val DirectionsBus =
            strokeIcon(
                "Transport",
                "M6 3H18a2 2 0 0 1 2 2V19H4V5a2 2 0 0 1 2 -2ZM4 11H20M8 6H16M7 15H7.01M17 15H17.01M7 19V22M17 19V22",
            )
        val Bolt = strokeIcon("Utilities", "M13 2L4 14H11L10 22L20 9H13Z")
        val FavoriteBorder = strokeIcon("Health", "M12 21L4 13C-2 6 5 -1 12 6C19 -1 26 6 20 13Z")
        val Movie =
            strokeIcon(
                "Entertainment",
                "M3 9H21V21H3ZM3 9L2 4L20 1L21 6ZM6 4L9 8M13 3L16 7M10 13L16 16L10 19Z",
            )
        val MoreHoriz = strokeIcon("Other", "M5 12H5.01M12 12H12.01M19 12H19.01")
        val SwapHoriz = strokeIcon("Transfer", "M4 8H19M15 4L19 8L15 12M20 16H5M9 12L5 16L9 20")
        val Tag = strokeIcon("Category", "M3 12V4H11L21 14L14 21ZM7.5 7.5H7.51")
        val Visibility =
            strokeIcon("Show", "M2 12C5 6 9 4 12 4C15 4 19 6 22 12C19 18 15 20 12 20C9 20 5 18 2 12ZM12 9a3 3 0 1 0 0 6a3 3 0 1 0 0 -6")
        val VisibilityOff =
            strokeIcon("Hide", "M3 3L21 21M10.6 5.1A10 10 0 0 1 12 5C15 5 19 7 22 12C21.3 13.4 20.5 14.5 19.6 15.5M6.6 6.6C4.8 7.8 3.2 9.6 2 12C5 18 9 19 12 19C13.7 19 15.4 18.5 17 17.4M9.9 9.9a3 3 0 0 0 4.2 4.2")
        val Target =
            strokeIcon("Goal", "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0 -18M12 7a5 5 0 1 0 0 10a5 5 0 1 0 0 -10M12 11a1 1 0 1 0 0 2a1 1 0 1 0 0 -2")
        val Repeat = strokeIcon("Scheduled", "M4 11V9a3 3 0 0 1 3 -3H20M17 3L20 6L17 9M20 13V15a3 3 0 0 1 -3 3H4M7 21L4 18L7 15")
        val Shield = strokeIcon("Privacy", "M12 3L20 6V12C20 16.5 16.5 19.5 12 21C7.5 19.5 4 16.5 4 12V6ZM9 12L11 14L15 10")
        val Cloud = strokeIcon("Backup", "M7 18H17a4 4 0 0 0 0.5 -8A6 6 0 0 0 6 9a4.5 4.5 0 0 0 1 9ZM12 11V16M9.5 13.5L12 11L14.5 13.5")
        val Person = strokeIcon("Profile", "M12 4a4 4 0 1 0 0 8a4 4 0 1 0 0 -8M4 21C4 17 7.5 15 12 15C16.5 15 20 17 20 21")
        val History = strokeIcon("History", "M3 12a9 9 0 1 0 3 -6.7M3 4V9H8M12 7V12L15 14")
        val Bookmark = strokeIcon("Template", "M6 3H18V21L12 17L6 21Z")
        val Filter = strokeIcon("Filter", "M3 5H21L14 13V20L10 18V13Z")
        val Bank = strokeIcon("Accounts", "M3 9L12 4L21 9M5 10V18M10 10V18M14 10V18M19 10V18M3 21H21")
        val Calendar = strokeIcon("Date", "M5 5H19a2 2 0 0 1 2 2V20H3V7a2 2 0 0 1 2 -2ZM7 3V7M17 3V7M3 10H21")
        val Note = strokeIcon("Note", "M5 3H15L19 7V21H5ZM9 12H15M9 16H13")
        val Sparkle = strokeIcon("Sparkle", "M12 3L13.8 10.2L21 12L13.8 13.8L12 21L10.2 13.8L3 12L10.2 10.2Z")
        val Calculate = strokeIcon("Calculator", "M6 3H18V21H6ZM9 7H15M9 11H9.01M12 11H12.01M15 11H15.01M9 14H9.01M12 14H12.01M15 14H15.01M9 17H9.01M12 17H15")
        val Split = strokeIcon("Split", "M12 21V13L5 6M5 11V6H10M12 13L19 6M14 6H19V11")
    }
}
