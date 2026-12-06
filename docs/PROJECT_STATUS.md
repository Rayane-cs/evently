# Project Status

## Step 3 — Theme, Fonts, Icons & Visual Foundation

### Theme architecture

`Theme` defines the immutable light and dark color tokens. `ThemeManager` installs
FlatLaf light or dark, applies the shared UI defaults, updates open windows, and
animates changes with `FlatAnimatedLafChange`. Startup reads the saved value
before database initialization. The temporary button in `Main` displays the
current theme and switches between the two modes.

The selected theme is stored in `java.util.prefs.Preferences.userNodeForPackage`
for `ThemeManager`, under the `theme` key (`light` or `dark`).

| Token | Light | Dark |
|---|---|---|
| Primary | `#2563EB` | `#3B82F6` |
| Secondary | `#1D4ED8` | `#60A5FA` |
| Application background | `#F8FAFC` | `#0B1220` |
| Main surface | `#FFFFFF` | `#111A2E` |
| Secondary surface | `#F8FAFC` | `#0B1220` |
| Card background | `#FFFFFF` | `#111A2E` |
| Primary text | `#0F172A` | `#E5EAF3` |
| Secondary text | `#64748B` | `#94A3B8` |
| Muted text | `#64748B` | `#94A3B8` |
| Border | `#E2E8F0` | `#243049` |
| Divider | `#E2E8F0` | `#243049` |
| Input background | `#FFFFFF` | `#111A2E` |
| Input border | `#E2E8F0` | `#243049` |
| Button background | `#2563EB` | `#3B82F6` |
| Button foreground | `#FFFFFF` | `#0B1220` |
| Hover background | `#1D4ED8` | `#60A5FA` |
| Selected background | `#DBEAFE` | `#1E3A8A` |
| Success | `#16A34A` | `#22C55E` |
| Warning | `#D97706` | `#F59E0B` |
| Error | `#DC2626` | `#EF4444` |
| Information | `#2563EB` | `#3B82F6` |

FlatLaf defaults are centralized in `ThemeManager`: Inter typography, rounded
buttons and text fields, focus styling, padding, table row/header sizing, and
selection colors. The font hierarchy uses 20 px page titles, 16 px section
titles, 13 px body text, and 11 px metadata.

### Inter

The existing Ivy dependency `com.formdev:flatlaf-fonts-inter:4.1` supplies
Inter. `ThemeManager` installs it and configures it for the shared Swing
component defaults.

### SVG icons

`Icons` loads and caches 20 px FlatLaf SVG icons from the classpath
`icons/` directory. Missing files produce a warning and an empty `Optional`;
no replacement icons are generated.

Expected files, as specified in `docs/SPEC.md` §10:

`layout-dashboard.svg`, `calendar.svg`, `users.svg`, `calendar-plus.svg`,
`user-plus.svg`, `search.svg`, `sun.svg`, `moon.svg`, `pencil.svg`, `archive.svg`,
`x.svg`, `check.svg`, `info.svg`, `alert-triangle.svg`, `chevron-left.svg`,
`chevron-right.svg`, `log-out.svg`.

No SVG assets were present during this step; they are to be supplied separately.

### Verification

| Check | Result |
|---|---|
| `ant resolve` | Passed; Ivy resolved the declared dependencies, including Inter 4.1. |
| `ant clean` then `ant compile` | Passed; 17 Java source files compiled. |
| `ant run` | Ant reported `BUILD SUCCESSFUL`, but no Evently window was visible in the desktop window inventory. |
| Light/dark rendering, transition, font appearance, and preference across restart | Not visually verified because no Evently window was observed. |
| Missing-icon runtime fallback | Not exercised; the SVG assets are absent. |
| Database startup regression | Not confirmed. The local `evently` schema exists, but the read-only MariaDB check found no `flyway_schema_history` table. |

The Ant build and Java compilation are verified. Runtime/UI and migration
verification remain outstanding and must be completed before treating Step 3
as fully verified.
