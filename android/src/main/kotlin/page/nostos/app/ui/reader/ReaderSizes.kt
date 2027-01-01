package page.nostos.app.ui.reader

import androidx.compose.ui.unit.dp
import page.nostos.app.ui.theme.NostosSizes

/** Tokens for the reader overlay, so composables carry no raw sizes. */
object ReaderSizes {
    val topBarHeight = 56.dp
    val footerActionHeight = 64.dp
    val selectionBarMaxWidth = 420.dp
    val selectionPopupWidth = 328.dp
    val selectionHandleGap = 32.dp
    const val SELECTION_POPUP_FADE_MS = 120
    const val SHEET_QUOTE_MAX_LINES = 4
    const val DISABLED_ALPHA = 0.55f
    const val STEPPED_BACK_ALPHA = 0.3f
    val selectionBarCorner = NostosSizes.surfaceCorner
    val selectionBarPadding = 8.dp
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
    val switchEditionMaxHeight = 560.dp
    val noteFieldMinHeight = 120.dp
    val previewLineHeight = 22.dp
    const val SHEET_HEIGHT_FRACTION = 0.78f
    const val SCRIM_ALPHA = 0.32f
    const val IMAGE_SCRIM_ALPHA = 0.88f

    // Read aloud transport, voice menu and Listen while reading sheet.
    val readAloudBarShadow = 6.dp
    val readAloudBarPaddingHorizontal = 6.dp
    val readAloudBarPaddingVertical = 4.dp
    val readAloudDividerWidth = 1.dp
    val readAloudDividerHeight = 22.dp
    val readAloudDividerGap = 3.dp
    val readAloudToggleSize = 44.dp
    val readAloudToggleIcon = 20.dp
    val readAloudToggleRingSize = 50.dp
    val readAloudRingWidth = 2.dp
    val readAloudVoiceMaxWidth = 140.dp
    val readAloudCompactWidth = 400.dp
    val readAloudBarWrapWidth = 336.dp
    val readAloudNoticeShadow = 2.dp
    val readAloudNoticePaddingHorizontal = 12.dp
    val readAloudNoticePaddingVertical = 6.dp
    val readAloudNoticeGap = 8.dp
    const val READ_ALOUD_RING_DELAY_MS = 1000L

    // Read-along bar detached capsule.
    val readAlongCapsuleHeight = 44.dp
    val readAlongCapsulePaddingHorizontal = 14.dp
    val readAlongCapsuleShadow = 2.dp

    // Persistent lookup bar and place-moved undo bar.
    val lookupBarMaxWidth = NostosSizes.dialogMaxWidth
    val lookupBarCorner = NostosSizes.surfaceCorner
    val lookupBarShadow = 4.dp
    val lookupBarElevation = 0.dp
    const val LOOKUP_UNDO_MS = 6_000L
}
