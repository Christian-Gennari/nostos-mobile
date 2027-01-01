package page.nostos.app.ui.theme

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Spacing tokens in 4 dp steps, so screens carry no numbers of their own. */
object NostosSpacing {
    val none = 0.dp
    val hairline = 1.dp
    val xSmall = 4.dp
    val small = 8.dp
    val medium = 12.dp
    val large = 16.dp
    val xLarge = 20.dp
    val screen = 24.dp
    val xScreen = 32.dp
}

/** Component and layout tokens, so screens carry no sizes of their own. */
object NostosSizes {
    val buttonHeight = 44.dp
    val buttonCompactHeight = 36.dp
    val buttonShadow = 1.dp
    val buttonCompactPaddingHorizontal = 14.dp
    val corner = 8.dp
    val iconButtonCorner = 6.dp
    val segmentOptionCorner = 5.dp
    val surfaceCorner = 10.dp
    val menuCorner = 12.dp
    val dialogCorner = 14.dp
    val sheetCorner = 18.dp
    val touchTarget = 48.dp
    val iconMedium = 22.dp
    val iconSmall = 18.dp
    val statusIcon = 16.dp
    val iconTiny = 14.dp
    val emptyMarkSize = 48.dp
    val emptyStateMarkSize = 32.dp
    val topBarHeight = 52.dp

    // Form fields.
    val fieldHeight = 48.dp
    val fieldPaddingHorizontal = 13.dp
    val fieldPaddingVertical = 12.dp
    val fieldFocusHalo = 3.dp
    const val FIELD_FOCUS_HALO_ALPHA = 0.28f

    // Switch, checkbox and range controls.
    val switchWidth = 42.dp
    val switchHeight = 24.dp
    val switchThumb = 18.dp
    val switchThumbInset = 3.dp
    val checkboxSize = 18.dp
    val checkboxCorner = 4.dp
    val checkboxCheck = 12.dp
    val rangeTrack = 4.dp
    val rangeThumb = 14.dp

    // Segmented control and tabs.
    val segmentInset = 3.dp
    val segmentOptionMinHeight = 42.dp
    val segmentPaddingHorizontal = 8.dp
    val tabPillHeight = 32.dp

    // Menus, dialogs and sheets.
    val menuInset = 6.dp
    val menuItemHeight = 48.dp
    val menuItemCorner = 8.dp
    val menuShadow = 6.dp
    val menuNoteMaxWidth = 272.dp
    val dialogMaxWidth = 420.dp
    val dialogPadding = NostosSpacing.xLarge
    val sheetHandleWidth = 36.dp
    val sheetHandleHeight = 4.dp
    const val SHEET_HANDLE_ALPHA = 0.28f
    val sheetHandlePadding = NostosSpacing.medium

    // Chips and notices.
    val chipCloseIcon = 12.dp
    const val CHIP_SELECTED_FILL_ALPHA = 0.10f
    const val CHIP_SELECTED_BORDER_ALPHA = 0.35f
    val noticePadding = NostosSpacing.large
    const val NOTICE_DANGER_FILL_ALPHA = 0.07f
    const val NOTICE_DANGER_BORDER_ALPHA = 0.22f
    val documentPickerMaxHeight = 680.dp

    // Dock.
    val navBarHeight = 60.dp
    val navBarVerticalPadding = 6.dp
    val navItemCorner = 12.dp
    val navItemPaddingVertical = 2.dp
    val navPillWidth = 52.dp
    val navPillHeight = 28.dp
    val navIconSize = 20.dp
    val settingRowHeight = 56.dp

    /** Lets the theme swatches use the side margins, so all of them fit on a 360 dp phone. */
    val swatchRowBleed = 12.dp
    val navAskIconSize = 19.dp
    val navLabelGap = 3.dp

    /** Shifts a trailing 48 dp icon target so its glyph ends at the content margin. */
    val topBarIconInset = (touchTarget - iconMedium) / 2f

    /** Shifts a trailing 48 dp three-dots overflow target so its narrow dots sit at the content margin. */
    val topBarOverflowInset = NostosSpacing.xLarge

    /** Shifts the brand mark so its drawn left edge sits on the text's left edge. */
    val emptyMarkInset = 13.dp
    val searchMarkInset = 7.dp
    val badgeSize = 8.dp
    val badgeContainer = 28.dp
    val progressTrack = 4.dp
    val contentMaxWidth = 560.dp
    val tabletContentMaxWidth = 720.dp
    val codeLetterSpacing = 2.sp

    // Covers keep the 2:3 shape and 6 dp radius (--radius-lg) from the web app.
    const val COVER_ASPECT = 2f / 3f
    val coverCorner = 6.dp
    val coverElevation = 3.dp
    val coverCompactWidth = 64.dp

    /** Below this a generated cover shows one letter; below the next, no author. */
    val coverMonogramMaxWidth = 72.dp
    val coverAuthorMinWidth = 84.dp
    val coverAuthorMinSize = 10.dp
    val homeCoverWidth = 92.dp
    val rowCoverWidth = 40.dp
    val suggestionCoverWidth = 28.dp
    val bookCoverWidth = 124.dp
    val discoverSpotlightCoverWidth = 104.dp
    val discoverRowCoverWidth = 68.dp
    val discoverShelfCoverWidth = 40.dp

    // Library grid, chips and list rows.
    val gridGap = 6.dp
    val gridRowGap = 16.dp
    val chipHeight = 32.dp
    val chipPaddingHorizontal = 14.dp
    val chipGap = 8.dp
    val chipTouchPadding = 6.dp
    val collectionIndent = 16.dp
    val searchFieldHeight = 50.dp
    val rowGap = 14.dp
    val rowVertical = 11.dp
    val listRowVertical = 8.dp
    val choiceRowPaddingHorizontal = 12.dp
    val choiceRowPaddingVertical = 10.dp
    val choiceTileSize = 32.dp
    val choiceTileCorner = 8.dp
    val choiceIconSize = 16.dp
    val choiceSpinnerStroke = 2.dp
    val choiceGap = 12.dp
    val choiceTrailSize = 16.dp
    val choiceTextGap = 2.dp
    val undoBarGap = 12.dp
    val progressLineWidth = 2.dp
    val noteEditorMinHeight = 120.dp
    val sectionGap = 24.dp
    val smallGap = 4.dp
    val mediumGap = 8.dp
    val largeGap = 16.dp
    val xLargeGap = 20.dp
    val topicLabelPaddingHorizontal = 10.dp
    val topicLabelPaddingVertical = 2.dp

    // Topic kinds editor.
    val kindSwatch = 20.dp
    val kindSwatchOption = 28.dp
    val kindSwatchSelectedBorder = 2.dp

    // Square left accent rail for highlighted quotes (.nostos-accent-rail).
    val quoteRailWidth = 3.dp
    val quoteRailPaddingStart = 14.dp
    val quoteRailPaddingVertical = 2.dp

    // Document reading page.
    val documentListMarkerWidth = 24.dp
    val documentCodePadding = 12.dp
    val documentImageMinHeight = 120.dp
    val documentImageMaxHeight = 320.dp
    val documentTableCellWidth = 140.dp

    // PDF reader chrome.
    val pdfPenSize = 28.dp
    val pdfPenSelectedBorder = 2.dp
    val pdfSheetListMaxHeight = 420.dp
    val sheetListMaxHeight = 420.dp
    val scannerPreviewHeight = 260.dp
    val photoThumbnailMaxHeight = 180.dp

    // Photographing a page: the page on top, one round button under the thumb.
    val pageThumbButton = 72.dp
    val pageThumbIcon = 28.dp
    val pageThumbRing = 3.dp
    val pageThumbRingGap = 5.dp
    val pagePanelWidth = 380.dp
    val pagePhotoMinHeight = 120.dp
    const val PAGE_PANEL_MAX_PART = 0.68f
    val pageQuoteMaxHeight = 150.dp
    val pageTapReach = 40.dp
    val pageTextMaxWidth = 560.dp

    // Ask Nostos floating trigger and chat sheet.
    val askFabHeight = 40.dp
    val askFabPaddingHorizontal = 14.dp
    val askFabGap = 6.dp
    val askFabIcon = 16.dp
    val askHeaderIcon = 20.dp
    val askHeaderHeight = 56.dp
    val askMarkSize = 20.dp
    val askIconSmall = 16.dp
    val askEmptyMaxWidth = 520.dp
    val askMessageMaxWidth = 300.dp
    val askBubbleCorner = 14.dp
    val askBubbleTailCorner = 3.dp
    val askListMarkerWidth = 22.dp
    val askEvidenceMinHeight = 52.dp
    val askProgressWidth = 32.dp
    val askCheckboxTopPadding = 2.dp
    val askCitationSize = 11.sp
    const val ASK_DIVIDER_ALPHA = 0.7f

    // Audiobook player controls.
    val playerPlayButton = 64.dp
    val playerControlButton = 52.dp
    val playerSkipIconSize = 30.dp
    val playerSkipBadgeOffset = 1.dp
    val playerCoverWidth = 104.dp
    val playerPillHeight = 36.dp
    val playerPillPaddingHorizontal = 14.dp
    val playerSheetListMaxHeight = 480.dp
    val speedReadoutWidth = 136.dp
    const val SPEED_PRESETS_PER_LARGE_ROW = 3
    val playerSliderHeight = 48.dp
    val playerSliderTrackHeight = progressTrack
    val playerSliderThumbSize = rangeThumb
    val playerSliderTrackActiveHeight = 8.dp
    val playerSliderThumbActiveSize = 20.dp
    val playerChapterGap = 2.dp
    const val PLAYER_CHAPTER_MARKS_MAX = 40
    const val PLAYER_SCRUB_ANIMATION_MILLIS = 150
    val playerScrubBubbleMaxWidth = 240.dp

    // Adaptive layout thresholds for small screens and large text.
    val heroMinRowWidth = 300.dp
    const val LARGE_TEXT_SCALE = 1.5f
    val minThreeColumnWidth = 340.dp

    // Book page controls and sheets.
    const val PAGE_INPUT_MAX_DIGITS = 6
    val starTouchTarget = touchTarget

    /** Empty space at each side of a star, so a row of stars can start at the text margin. */
    val starInset = (starTouchTarget - iconMedium) / 2
    val pageInputWidth = 80.dp
    val navRailWidth = 88.dp
}
