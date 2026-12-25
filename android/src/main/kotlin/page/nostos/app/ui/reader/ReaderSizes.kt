package page.nostos.app.ui.reader

import androidx.compose.ui.unit.dp
import page.nostos.app.ui.theme.NostosSizes

/** Tokens for the reader overlay, so composables carry no raw sizes. */
object ReaderSizes {
    val topBarHeight = 56.dp
    val footerActionHeight = 64.dp
    val selectionBarMaxWidth = 420.dp
    val selectionBarEstimatedHeight = 180.dp
    val selectionBarCorner = NostosSizes.menuCorner
    val selectionBarPadding = 10.dp
    val selectionBarShadow = 8.dp
    val penDot = 30.dp
    val penCheck = 16.dp
    val penBorderSelected = 2.dp
    val sheetMaxWidth = 560.dp
    val sheetMaxHeight = 600.dp
    val sheetListMaxHeight = 420.dp
    val sheetCorner = NostosSizes.sheetCorner
    val sheetPadding = 20.dp
    val dialogMaxWidth = NostosSizes.dialogMaxWidth
    val dialogCorner = NostosSizes.dialogCorner
    val imageCorner = NostosSizes.corner
    val progressBarHeight = NostosSizes.progressTrack
    val noteFieldMinHeight = 120.dp
    val previewLineHeight = 22.dp
    const val SHEET_HEIGHT_FRACTION = 0.78f
    const val SCRIM_ALPHA = 0.32f
    const val IMAGE_SCRIM_ALPHA = 0.88f
}
