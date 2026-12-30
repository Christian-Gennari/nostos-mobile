# UI parity with the web app

The web app owns the Nostos UI language. Its source is `Nostos.Frontend/src/styles.css`,
the primitives in `Nostos.Frontend/src/app/ui/`, and the live `/ui-catalogue` page.
This page maps each web primitive to its Compose component. When the web value changes,
change it here and in the theme, never in a screen.

A screen never draws its own button, chip, field, switch, checkbox, menu, dialog, notice or
segmented control. It uses the shared component.

## Colour roles

| `NostosColors` | Web token | Light | Sepia | Mist | Study | Dark | True black |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `controlBorder` | `--control-border` | `E5E7EB` | `E6DFD3` | `555A66` | `5A4F40` | `5C6B80` | `5C6B80` |
| `borderFocus` | `--border-focus` | `121316` | `2B2118` | `5D6680` | `6B5E4C` | `5C6B80` | `5C6B80` |
| `focusRing` | `--focus-ring` | `6E7C90` | `7E6F5F` | `8494B0` | `C9953E` | `6E7C90` | `6E7C90` |
| `hover` | `--bg-hover` | `EEEEEF` | `EFE7D9` | `2D3037` | `2A2620` | `20222A` | `1A1B20` |
| `accent` | `--color-brand-accent` | `293E32` | `293E32` | `8494B0` | `C9953E` | `8FBFAE` | `8FBFAE` |
| `accentFill` | `--color-brand-accent-fill` | `293E32` | `293E32` | `4A5874` | `7D5A22` | `3A5D53` | `3A5D53` |
| `onAccentFill` | `--on-primary` | `FFFFFF` | `FEFBF5` | `DDE0E6` | `F1E6D3` | `F0F1F4` | `F0F1F4` |
| `progress` | `--color-primary` | `121316` | `2B2118` | `A4B2CB` | `D4A556` | `8FBFAE` | `8FBFAE` |
| `error` | `--color-danger` | `BA1A1A` | `A8372A` | `FFB4AB` | `FFB4AB` | `FFB4AB` | `FFB4AB` |
| `faint` | `--color-text-faint` | `C7C6CB` | `D3CBBF` | `42464F` | `4A4238` | `44495A` | `44495A` |
| `controlActive` | `--control-active-fill` | `FFFFFF` | `FEFBF5` | `383C45` | `3B342B` | `2F333F` | `22242C` |
| `dockPill` | `--dock-pill` | `EBEDF0` | `EDE4D6` | `383C45` | `3B342B` | `313646` | `22242C` |
| `dockBorder` | `--dock-border` | `DFE2E6` | `DFD5C5` | `3A3D45` | `3A342C` | `363B4A` | `262A33` |

`primary` / `onPrimary` are the web's `--cta-surface` / `--cta-ink`. True black exists only here;
it follows Dark.

## Components

| Web | Compose | Look |
| --- | --- | --- |
| `appButton` primary | `NostosButton(Primary)` | `primary` fill, 8 dp corner, label Medium 500 |
| `appButton` secondary | `NostosButton(Outline)` | `surface` fill, 1 dp `controlBorder`, `text` |
| `appButton` ghost | `NostosButton(Quiet)`, `NostosTextAction` | no fill, `muted` label, 8 dp press shape |
| `appButton` danger | `NostosButton(Danger)` | no fill, 1 dp `error` border, `error` label |
| `appIconButton` | `NostosIconButton` | 6 dp press shape, no fill at rest |
| `appChip` | `NostosChip` | selected: 10% `accent` fill (the web uses 12%, which leaves the Mist label at 4.43:1), 35% `accent` border, `accent` label; unselected: `hover` fill, `border`, `lightText` |
| `nostos-segmented`, view toggle | `NostosSegmented` | `hover` tray, 8 dp corner, 3 dp inset; selected option `controlActive`, 5 dp corner, 1 dp `border` |
| settings section tabs | `NostosTab` | pill; selected `surface` fill, 1 dp `text` border |
| `nostos-switch` | `NostosSwitch` | 42 x 24 dp track, 18 dp thumb; on `accentFill`, off `border`; thumb `onAccentFill` |
| `nostos-check` | `NostosCheckbox` | 18 dp box, 4 dp corner, on `accentFill` |
| `nostos-range` | `PlayerScrubber` | 4 dp track, 14 dp thumb; 8 dp and 20 dp while dragged. `accent`, not `accentFill`, so it shows on dark. A 2 dp gap marks each chapter, and a bubble shows the time and chapter under the finger |
| `appFormControl`, `nostos-form-field` | `NostosTextField`, `NostosMultilineField` | label above in Medium 500, 1 dp `controlBorder`, focus: `borderFocus` and a 3 dp halo of 28% `focusRing` |
| `nostos-search-field` | `SearchField` | same field, leading glass, clear action |
| `nostos-menu` | `NostosMenu`, `NostosMenuItem` | 12 dp corner, 6 dp inset, 8 dp item corner, danger items in `error` |
| `app-confirm-modal` | `NostosDialog` | 14 dp corner, 1 dp `border`; secondary Cancel, then primary or danger action |
| popover sheet | `NostosSheet` | 18 dp top corners, 36 x 4 dp handle in 28% `muted` |
| `nostos-notice` | `QuietNotice`, `HelpNotice` | 10 dp corner, 1 dp border; danger: 7% `error` fill and 22% `error` border |
| selection bar | `NostosSelectionBar`, `NostosIconAction` | close, count, select all, then one line of icons with short labels |
| `nostos-empty-state` | `EmptyState` | centred; `faint` icon, 16 sp message, 14 sp `lightText` detail |
| `nostos-progress` | `NostosProgressBar` | 4 dp, `hover` track, `progress` fill |
| `nostos-topic-chip` | `TopicLabel` | `surfaceAlt` pill, 1 dp `border` |
| dock | `NostosNavigationBar` | `dockPill` behind the active icon |

## Deliberate differences

- Touch: the web draws 28 to 44 px controls. Here a full-width button is drawn 44 dp high, a compact
  button 36 dp and a chip 32 dp, each inside a target of at least 48 dp.
- Text: control labels are 15 sp (compact 14 sp, chip 13 sp), up from the web's 12 to 14 px.
- Placeholders use `lightText`, not `--color-text-placeholder`, to keep AA contrast.
- Press feedback is a ripple in the shape of the control. The web's hover states do not exist here.
- `controlBorder` is the web's hairline, so in Light, Sepia, Mist and Study it is below 3:1. A field
  is always named by its label or placeholder text, which does meet AA.
- The web shows many actions at once on hover and in side panels. A phone screen follows the calm rules in
  [design.md](design.md): rare actions sit in one ⋮ menu, and a sheet closes with its ✕ only.
