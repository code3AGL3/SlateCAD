# SlateCAD

**SlateCAD** is a native, offline-first **2D CAD drafting application for Android** (`arm64-v8a`, Android 10 / API 29+), optimized for Samsung Galaxy Ultra devices with the **S Pen** while also supporting full precision drafting with **Finger Drawing Mode** on any phone or tablet.

It pairs a headless **Rust `cad_core` geometry engine** (using [`acadrust`](https://crates.io/crates/acadrust) `0.7.0`, [`rstar`](https://crates.io/crates/rstar) `0.14.0`, and Mozilla [UniFFI](https://github.com/mozilla/uniffi-rs) `0.33.0`) with a **Jetpack Compose + Material 3** AMOLED true-black workspace in an **AutoCAD 2007 Classic** layout — complete with dockable `DRW` and `MOD` icon rails, top Layer/Property dropdowns, command-line aliases, compact landscape adaptation, and Clean Screen toggle.

> **Strictly 2D:** Z-coordinates are projected/ignored during drafting so geometry, OSNAP, and viewport rendering stay fast and predictable.

---

## Key Features

### Draw Tools (`DRW` Rail)
All 14 classic AutoCAD Draw rail tools are implemented and wired:
- **Line (`L`)** — Continuous segment drafting with Ortho/Polar/OSNAP and numeric length/angle lock.
- **Construction Line (`XL`)** — Infinite guide lines in 2-Point, Horizontal (`H`), Vertical (`V`), or Angle (`A`) modes. Automatically excluded from `Zoom Extents` bounds and plot output while remaining usable for OSNAP, Trim cutting edges, and hit-testing.
- **Polyline (`PL`)** — Multi-segment chains with **Close (`C`)** support (≥ 3 points) and vertex editing.
- **Polygon (`POL`)** — Regular 3–64 sided polygons (quick chips `3 / 4 / 5 / 6 / 8` or custom) in **Inscribed (`I`)** or **Circumscribed (`C`)** modes, committed as closed polylines.
- **Rectangle (`REC`)** — Two-corner axis-aligned rectangle.
- **Arc (`A`)** — 3-point arc drafting with adaptive tessellation.
- **Circle (`C`)** — Center + radius point or exact numeric radius entry.
- **Revcloud (`REVCLOUD`)** — S Pen / finger freehand drag or tapped path generating outward arc bulges for markups.
- **Spline (`SPL`)** — Smooth Catmull-Rom fit-point curve with **Close (`C`)** support (≥ 3 points).
- **Ellipse (`EL`)** — Center → major axis endpoint → minor radius with Center/Quadrant OSNAP.
- **Point (`PO`)** — Placed with 1 tap; rendered as a fixed-screen-size crosshair with `NODE` snap.
- **Hatch (`H`)** — AutoCAD-style modal dialog with miniature vector pattern swatches for **8 patterns**: `SOLID` (true `EVEN_ODD` fill with island holes), `ANSI31`, `ANSI37`, `CROSS`, `DASH`, `DOTS`, `BRICK`, and `CONCRETE`. Supports multi-region **Pick Points** (planar intersection cycle tracing + nested islands) and **Select Objects**, live clipped Rust pattern preview, Scale & Angle presets, and atomic batch undo.
- **Make / Insert Block (`B` / `I`)** — Tabbed dialog to create reusable blocks (**Convert to Block**, **Retain**, or **Delete** source entities) with base-point picking, or insert blocks with uniform/non-uniform scale, rotation, and live ghost preview. Supports recursive expansion (max depth 8 guard), layer `"0"` / `ByBlock` inheritance, `Explode`, and DXF/DWG round-tripping.
- **MText / Text (`T`)** — Rich `Insert Text` dialog with multi-line entry, **`ByLayer`** or per-entity font selection, **Bold / Italic**, Height, Width Factor, Oblique angle (°), and live preview. Imported AutoCAD MTEXT formatting codes (`\P`, inline fonts/colors/heights, `%%c`/`%%d`/`%%p`, stacked fractions `\S...;`) are parsed cleanly and rendered using zoom-invariant canonical layout (`64 px` linear unhinted metrics).

### Modify Tools (`MOD` Rail + Match Properties)
All 17 classic Modify rail tools plus **Match Properties**:
- **Select / Escape (`ESC`)** — Single tap, cumulative selection, or drag box selection.
- **Erase (`E`)**, **Move (`M`)**, **Copy (`CO`)**, **Rotate (`RO`)**, **Mirror (`MI`)**
- **Scale (`SC`)** — Numeric factor or **Reference (`R`)** length mode.
- **Stretch (`S`)** — True crossing-box vertex stretching (endpoints inside move; endpoints outside stay anchored).
- **Array (`AR`)** — **Rectangular** (rows, columns, row/col spacing) and **Polar** (center, item count, fill angle, rotate items) with live ghost preview.
- **Offset (`O`)**, **Trim (`TR`)**, **Extend (`EX`)**
- **Fillet (`F`)** & **Chamfer (`CHA`)** — Configurable radius / Dist 1 & Dist 2 (`0` creates a sharp corner).
- **Break (`BR`)** — Break span between two points or single-point split.
- **Join (`J`)** — Merges collinear lines and chains touching lines/arcs into unified polylines.
- **Explode (`X`)** — Expands `Polyline`, `Dimension`, `Hatch`, and `BlockReference` entities into editable primitives.
- **Match Properties (`MA`)** — Top-toolbar and command-line format painter with toggleable **Layer**, **Color**, **LW**, **LT**, and **Style** filters (atomic undo).

### Selection System
- **Blue Window** (drag left → right): solid blue border, selects only entities strictly inside the rectangle (excludes infinite `XLine`s).
- **Green Crossing** (drag right → left): dashed green border, selects any entity intersecting or inside the rectangle (including `XLine`s).
- Cumulative selection works across Select, Modify, Hatch (`Select Objects`), and Block (`Make`) workflows. Hidden and locked layers are automatically skipped.

### Dimensions & Dimension Style Manager (`DIMSTYLE` / `D`)
- **Linear (`DLI`)**, **Aligned (`DAL`)**, and **Angular (`DAN`)** dimensions (supports 2-Line 4-quadrant, Arc, and 3-Point acute/reflex modes).
- **Non-clipping angular layout:** Projects exact oriented text bounds against arc radius and sweep — places `Above` labels cleanly outside convex arcs, splits the arc cleanly for `Centered` labels, and flips arrowheads outward for narrow/acute angles.
- **Unified imported dimensions:** DWG/DXF dimensions retain their anonymous `*D...` `DimensionBlockCache` as a single selectable/movable/explodable `Dimension` entity with zero duplicate labels.
- **5-tab Dimension Style Manager (`Lines`, `Arrows`, `Text`, `Fit`, `Units`):**
  - **10 arrowhead styles:** `ClosedFilled`, `ClosedBlank`, `Open30`, `Open90`, `ArchitecturalTick`, `Oblique`, `Dot`, `DotBlank`, `OriginIndicator`, `None`.
  - Bundled **Font** dropdown + **Bold / Italic** toggles.
  - Overall scale (`dimscale`), linear factor (`dimlfac`), linear precision (`0`–`0.0000`), prefix/suffix, trailing-zero suppression, angular precision, and live mini preview.

### Layers & Property Overrides
- Full Layer CRUD (**Add**, **Edit**, **Delete**) with Undo/Redo and layer `"0"` rename/delete protection.
- Configure layer **Name**, **Color** (AutoCAD ACI swatches), **Lineweight** (`0.09`–`1.00 mm`), **Linetype** (`Continuous`, `Dashed`, `Center`, `Hidden`, `DashDot`), **Visible** toggle, **Locked** toggle, and **Layer Default Text Style** (font, Bold/Italic, default height).
- Independent top toolbar dropdowns (**Layer**, **Color**, **Lineweight**, **Linetype**) switch active defaults when nothing is selected or override selected entities immediately.

### Drafting Aids (Bottom Status Bar)
- **`SNAP`** — Grid snap quantization (long-press presets: `0.1`, `0.25`, `0.5`, `1`, `5`, `10`). Exact OSNAP hits always take priority.
- **`GRID`** — Adaptive world-space drafting grid with X/Y origin axes.
- **`ORTHO`** — Locks cursor movement to 0°/90° increments (mutually exclusive with `POLAR`).
- **`POLAR`** — Polar angle tracking with dashed green ray (long-press presets: `15°`, `30°`, `45°`, `90°`; mutually exclusive with `ORTHO`).
- **`OSNAP`** — Real-time spatial-index snapping for **`Endpoint`**, **`Midpoint`**, **`Center`**, **`Intersection`**, **`Perpendicular`**, **`Node`**, **`Quadrant`**, **`Nearest`**, and **`Insertion`**.
- **`OTRACK`** — Acquires up to **4** reference points via hover/dwell (`~300 ms` stylus hover, `~350 ms` 1-finger draw dwell; re-hover removes). Tracks orthogonal/polar rays plus **off-angle Extension (`Ext`)**, **Perpendicular (`Perp`)**, **Parallel (`Par`)**, and **`Ext × Ext`** ray intersections.
- **`DYN`** — Dynamic input HUD pill offset away from the cursor showing live coordinates, length/radius, angle, or rectangle dimensions.
- **`LWT`** — Toggles between uniform hairline drafting strokes and scaled physical lineweights.
- **`FINGER` / `FINGER ON` / `PEN OUT`** — Controls Finger Drawing Mode and surfaces automatic S Pen detachment lockout status.

### Page Setup & Vector Plot (`PLOT`)
- **Vector PDF Export** via Android `PdfDocument` + Storage Access Framework (SAF) with one-tap **Share PDF** snackbar action.
- **Android System Printing** via `PrintManager` + custom `PrintDocumentAdapter` matching selected media size, orientation, and color mode.
- **ISO & Letter Paper Sizes:** `A4`, `A3`, `A2`, `A1`, `A0`, `Letter` in **Portrait** or **Landscape** with configurable margins (mm).
- **Plot Area:** `Extents`, `Display`, or `Window` (interactive 2-point canvas picker).
- **Scale & Units:** `Fit to Paper` or exact engineering scale (`1:1`, `1:10`, `1:20`, `1:50`, `1:100`, `1:200`, `1:500`, `1:1000`, or custom `mm : units`) with `mm`, `cm`, `m`, and `in` drawing units.
- **Plot Styles & Output:** `Monochrome` (pure black), `Grayscale` (BT.601 luminance; near-white inverted to `#111111`), and `Color` (near-white inverted to `#000000` on white paper). Includes **Center Plot**, **Plot Lineweights** (true physical mm or `0.45 pt` hairline), **Sheet Border** (`0.35 mm`), and a **live white-sheet preview**.
- **Print-grade vector buffer:** Ignores selection highlights, skips hidden layers and infinite `XLine`s, uses `EVEN_ODD` solid fills and canonical vector text, and tessellates curves to `<= 0.08 mm` chord error on paper. Default setup persists in `SharedPreferences`.

### Bundled Open-Source Fonts & DWG/DXF Mapping
Nine TTF fonts are bundled under `app/src/main/assets/fonts/` for offline rendering (full notices in [`app/src/main/assets/fonts/THIRD_PARTY_FONT_LICENSES.txt`](app/src/main/assets/fonts/THIRD_PARTY_FONT_LICENSES.txt)):

| Family | Bundled Files | License | Mapped AutoCAD / Legacy Fonts |
| --- | --- | --- | --- |
| **OSIFont** (ISO 3098 CAD) | `osifont-lgpl3fe.ttf` | LGPL-3.0 (with font exception) / GPL-2.0+ (with font exception) | `txt.shx`, `simplex.shx`, `romans.shx`, `isocp`, `isocpeur`, `osifont` |
| **Liberation Sans** | `LiberationSans-Regular.ttf`, `Bold`, `Italic` | SIL OFL 1.1 | `arial`, `helvetica`, `calibri`, `swis721`, `sans` |
| **Liberation Serif** | `LiberationSerif-Regular.ttf`, `Bold` | SIL OFL 1.1 | `times`, `bookman`, `georgia`, `romand.shx`, `serif` |
| **Liberation Mono** | `LiberationMono-Regular.ttf` | SIL OFL 1.1 | `courier`, `consolas`, `monotxt.shx`, `mono` |
| **Roboto** | `Roboto-Regular.ttf`, `Bold` | Apache 2.0 | `roboto`, `default` |

Manage text styles anytime with **`STYLE` (`ST`)** (available via the command line).

### File Handling & Android Integration
- Opens and saves **DXF** and **DWG** files offline via `acadrust` and Android SAF, with **Save As DXF** always available as a safe fallback.
- Auto **Zoom Extents** frames the drawing cleanly on file open.
- Registers `ACTION_VIEW` (MIME types + `.dwg`/`.dxf` extension fallback) and `ACTION_SEND` (**Share → SlateCAD**) so drawings open directly from Samsung My Files, Files by Google, Solid Explorer, email, and chat apps.
- Double-back-to-exit protection and **Unsaved Changes** confirmation dialogs (`Save`, `Discard & Exit`, `Cancel`, plus `Save & Open` when opening another app's file while dirty).

---

## How to Use with an S Pen

- **Strict input separation:** The S Pen (`TOOL_TYPE_STYLUS`) handles drafting, entity selection, grip dragging, and dimension placement while **finger touch** pans (1 finger) and pinch-zooms (2 fingers) with implicit palm rejection.
- **Hover precision:** Hovering the nib shows a live crosshair, active command rubber-band preview, OSNAP marker, and coordinate HUD offset clear of your hand.
- **OTRACK dwell:** Hover over an OSNAP point for **~300 ms** to acquire it (up to 4 points; re-hover to remove) and align along orthogonal, polar, or off-angle `Ext` / `Perp` / `Par` rays.
- **Side button:** Pressing the S Pen primary side button opens the quick radial menu near the cursor (`Ortho`, `OSNAP`, `Undo`, `Enter`, `Cancel`, `Fit`).
- **Automatic `PEN OUT` lockout:** On Samsung Galaxy Ultra devices, `com.samsung.pen.INSERT` (plus a live-stylus fallback) automatically locks out Finger Drawing Mode whenever the S Pen is detached so stray palm or finger touches never draw accidentally.

---

## How to Use Without an S Pen (Finger Drawing Mode)

SlateCAD works smoothly on any Android phone or tablet without a stylus:

1. Tap **`FINGER`** in the bottom Status Bar (it turns cyan as **`FINGER ON`**; also configurable in **Settings**). On S Pen devices, make sure the pen is **docked** first — if it is detached, the pill shows amber **`PEN OUT`** until you dock it.
2. **1 finger** draws, taps points, selects entities, drags **Blue Window / Green Crossing** boxes, drags **Revcloud** paths, and acquires `OTRACK` points via a **~350 ms** dwell. A short disambiguation threshold (`24 ms` / `10 px` slop) separates quick taps from drags.
3. **2 fingers** pan and pinch-zoom smoothly with an `80 ms` transition grace window when lifting back to one finger.
4. **Precision tips:** Combine Finger Drawing Mode with **`OSNAP`**, **`ORTHO`** / **`POLAR`**, **`GRID`** / **`SNAP`**, the floating numeric chips, and the command line (`x,y` coordinates, exact lengths/angles/radii) for exact engineering input on small screens.

---

## Command & Alias Reference

All command aliases below are parsed case-insensitively in the bottom command bar. Pressing **Enter** on an empty command line confirms/finishes the active command (just like AutoCAD). You can also enter exact **`x,y`** coordinates or numeric values (length, radius, angle, offset, fillet radius) directly while a command is active.

### Draw

| Command / Tool | Aliases | Active Sub-Options / Notes |
| --- | --- | --- |
| Line | `l`, `line` | Enter numeric length or use chips |
| Construction Line | `xl`, `xline` | `h` / `hor` (Horizontal), `v` / `ver` (Vertical), `a` / `ang` (Angle) |
| Polyline | `pl`, `pline`, `polyline` | `c` (Close, ≥ 3 pts) |
| Polygon | `pol`, `polygon` | `i` (Inscribed), `c` (Circumscribed) |
| Rectangle | `rec`, `rect`, `rectangle` | — |
| Circle | `c`, `circle` | Enter numeric radius or use chip |
| Arc (3-Point) | `a`, `arc` | — |
| Revcloud | `revcloud`, `cloud` | Drag freehand or tap points; Enter to finish |
| Spline | `spl`, `spline` | `c` (Close, ≥ 3 pts) |
| Ellipse | `el`, `ellipse` | — |
| Make Block | `b`, `block` | Opens Block dialog (**Make** tab) |
| Insert Block | `i`, `insert` | Opens Block dialog (**Insert** tab) |
| Point | `po`, `point` | — |
| Hatch | `h`, `hatch` | Opens Hatch dialog (multi-pick + live preview) |
| Text / MText | `t`, `text`, `dt`, `mtext` | Opens `Insert Text` dialog |

### Modify

| Command / Tool | Aliases | Notes |
| --- | --- | --- |
| Erase | `e`, `erase`, `del` | Respects locked layers |
| Move | `m`, `move` | — |
| Copy | `co`, `cp`, `copy` | — |
| Rotate | `ro`, `rotate` | Enter numeric angle (°) |
| Mirror | `mi`, `mirror` | — |
| Offset | `o`, `offset` | Enter numeric offset distance |
| Array | `ar`, `array` | Rectangular & Polar modes with preview |
| Scale | `sc`, `scale` | `r` (Reference length mode) |
| Stretch | `s`, `stretch` | Crossing-box vertex stretch |
| Trim | `tr`, `trim` | Uses finite entities and `XLine`s as cutting edges |
| Extend | `ex`, `extend` | — |
| Break | `br`, `break` | 2-point span or single-point split chip |
| Join | `j`, `join` | Merges collinear lines / chains touching segments |
| Chamfer | `cha`, `chamfer` | Dist 1 & Dist 2 chips |
| Fillet | `f`, `fillet` | Enter numeric fillet radius |
| Explode | `x`, `explode` | `Polyline`, `Dimension`, `Hatch`, `BlockReference` |
| Match Properties | `ma`, `matchprop`, `match` | Filter chips: Layer, Color, LW, LT, Style |

### Dimensions & Styles

| Command / Tool | Aliases | Notes |
| --- | --- | --- |
| Linear Dimension | `dim`, `dli`, `dimlin` | Horizontal / vertical |
| Aligned Dimension | `dal`, `dimaln` | Parallel to measured points |
| Angular Dimension | `dan`, `dimangular`, `angular` | 2-Line, Arc, or 3-Point mode |
| Dimension Style Manager | `d`, `dimstyle`, `ddim`, `dimstyles` | 5 tabs, 10 arrowheads, font picker, live preview |
| Text Style Manager | `st`, `style`, `textstyles` | Command-line accessible |

### Layers & Properties

| Command / Tool | Aliases | Access |
| --- | --- | --- |
| Layer Properties Manager | `la`, `layer`, `layers` | Command line, `Format → Layers...`, or Layer dropdown footer |
| Active Layer / Color / LW / LT | *(UI-only)* | Top toolbar property dropdowns |
| Entity Properties Sheet | *(UI-only)* | Top toolbar **Properties** icon (with selection) |

### Drafting Aids & View

| Command / Tool | Aliases | Notes |
| --- | --- | --- |
| Undo | `u`, `undo` | Also top toolbar & radial menu |
| Redo | `redo` | Also top toolbar |
| Zoom Extents | `z`, `z e`, `ze`, `zoom`, `fit` | Excludes infinite `XLine`s |
| Grid | `grid` | Toggles background grid |
| Grid Snap | `snap` | Long-press status pill for spacing presets |
| Ortho Mode | `ortho` | Mutually exclusive with `POLAR` |
| Polar Tracking | `polar` | Long-press status pill for angle presets |
| Object Snap | `osnap` | `END`, `MID`, `CEN`, `INT`, `PERP`, `NODE`, `QUAD`, `NEAR`, `INS` |
| Object Snap Tracking | `otrack` | Requires `OSNAP` ON |
| Dynamic Input HUD | `dyn` | Floating cursor coordinate/length readout |
| Lineweight Display | `lwt`, `lwdisplay` | Hairline vs. scaled lineweights |
| Cancel / Select | `esc`, `cancel` | Clears active command, selection, or dialog |
| Finger Drawing Mode | *(UI-only)* | Status bar `FINGER` pill or **Settings** |
| Clean Screen | *(UI-only)* | Top toolbar expand/collapse icon |

### File / Plot

| Action | Aliases | Access |
| --- | --- | --- |
| Page Setup / Plot | `plot`, `print`, `pagesetup`, `pdf` | `File → Page Setup / Plot... (PLOT)` or top toolbar Print icon |
| Export PDF (quick) | *(Menu-only)* | `File → Export PDF...` (or **Save PDF** inside Plot dialog) |
| New Drawing | *(Menu-only)* | `File → New Drawing` |
| Open DXF / DWG | *(UI-only)* | `File → Open DXF / DWG...` or top toolbar Folder icon |
| Save As DXF | *(UI-only)* | `File → Save As DXF (Safe Fallback)` or top toolbar Save icon |
| Export As DWG | *(UI-only)* | `File → Export As DWG...` or top toolbar Save As icon |
| Units & Drafting Settings | *(UI-only)* | `Format → Units & Drafting Settings...` or top toolbar Settings icon |

---

## Installation & Seamless Updates

1. Download the signed APK (e.g., `SlateCAD-v0.2.0.apk`) from the **[GitHub Releases](../../releases)** page.
2. On your Android device (`arm64-v8a`, Android 10+), allow **"Install unknown apps"** for your browser or file manager when prompted, then install the APK.
3. **One-time note for early testers:** If you previously installed an older unsigned or ephemeral-debug build (such as `v0.1.0`–`v0.1.3`), uninstall it **once** before installing `v0.2.0`. All future official releases and `dev` CI debug builds use persistent GitHub Actions signing keystores so updates install cleanly **in place** without losing settings.
4. To open existing drawings from another app, tap any `.dwg` or `.dxf` file and choose **Open with → SlateCAD** (or **Share → SlateCAD** if your file manager sends generic binary MIME types).

---

## Building from Source

### Prerequisites
- Rust toolchain with `aarch64-linux-android` target + `cargo-ndk` (`4.1.2`)
- Android SDK (`platform-tools`, `platforms;android-35`, `build-tools;35.0.0`) and NDK `28.2.13676358`
- JDK 17 and Gradle `8.8`

### 1. Test & Build the Rust Engine (`cad_core`)
```bash
cargo test -p cad_core
export ANDROID_NDK_HOME="$ANDROID_SDK_ROOT/ndk/28.2.13676358"
./scripts/build_rust.sh release
```
This compiles `app/src/main/jniLibs/arm64-v8a/libcad_core.so` and regenerates the UniFFI Kotlin bindings at `app/src/main/java/com/s25cad/core/cad_core.kt`.

### 2. Run Android Unit Tests & Build Debug APK
```bash
gradle testDebugUnitTest assembleDebug -x buildRustCore
```
Output: `app/build/outputs/apk/debug/app-debug.apk`.

### 3. CI/CD Workflows
- **`.github/workflows/build-debug.yml`** — Triggers on pushes to `dev` (ignoring `README.md` and `docs/**`), decodes `DEBUG_KEYSTORE_BASE64` into `~/.android/debug.keystore`, caches Rust/NDK outputs, and uploads `SlateCAD-debug.apk`.
- **`.github/workflows/build-release.yml`** — Triggers on `v*` tags (no `paths-ignore`), validates all four release secrets (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`), decodes the keystore outside the repo (`$RUNNER_TEMP/release.jks`), builds and signs `SlateCAD-vX.Y.Z.apk`, verifies the signature with `apksigner verify`, cleans up the keystore (`if: always()`), and publishes the GitHub Release with auto-generated notes.
