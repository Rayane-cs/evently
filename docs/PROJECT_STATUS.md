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

## Step 4 — Toast Notifications & Date-Time Picker

### ToastManager

Created `com.evently.core.ui.ToastManager` with the following features:

- **API**: `ToastManager.show(Window parent, ToastType type, String message)`
- **ToastType enum**: SUCCESS, ERROR, WARNING, INFO
- **Visual**: Rounded corners, themed colors, appropriate icons (check, x, alert-triangle, info), subtle border
- **Animation**: Slide-in + fade-in (~200ms), auto-dismiss after ~3 seconds, smooth dismissal animation
- **Stacking**: Multiple notifications stack vertically with consistent spacing, reposition on dismiss
- **Theme integration**: Uses `Evently.*` UIManager color tokens, adapts to light/dark theme changes
- **EDT-safe**: All Swing operations on Event Dispatch Thread, no blocking

### DateTimeComboPicker

Created `com.evently.core.ui.DateTimeComboPicker` with the following features:

- **Components**: Five combo boxes — Day, Month (names), Year (current to +5), Hour (0-23), Minute (5-min increments)
- **Leap year handling**: February days update correctly for leap years (2024: 29 days, 2023: 28 days)
- **Invalid date prevention**: Day combo updates when month/year changes, prevents Feb 30, etc.
- **API**: `getDateTime()` → `LocalDateTime`, `setDateTime(LocalDateTime)`, `setMinimum(LocalDateTime)`
- **Minimum date validation**: `isValid()`, `getValidationErrors()` for UI feedback without auto-changing selection
- **Theme integration**: Uses `Evently.*` fonts and colors, adapts to theme changes
- **Change listener**: Optional `Consumer<LocalDateTime>` for reactive updates

### Demonstration

Added temporary demo tabs in `Main.java`:
- **Toast Demo**: Buttons for SUCCESS, ERROR, WARNING, INFO, and multiple stacked toasts
- **DateTime Picker Demo**: Interactive picker with leap year tests, minimum date validation, value retrieval
- **Theme Tab**: Original theme toggle button

### Verification

| Check | Result |
|---|---|
| `ant resolve` | Passed; all dependencies resolved. |
| `ant clean compile` | Passed; 19 Java source files compiled (2 new). |
| `ant run` | Application started successfully. Database initialized, Flyway validated v2 schema. Evently window opened with demo tabs. Toast icons requested (warnings logged for missing SVG assets). Theme switching works. |
| Toast SUCCESS/ERROR/WARNING/INFO | Triggered via demo buttons; icon loading attempted (missing SVG assets expected). |
| Toast stacking & animation | Multiple toasts shown simultaneously; auto-dismiss after ~3s. |
| DateTime picker initialization | Current date/time set correctly. |
| Leap year handling | Feb 29, 2024 accepted; Feb 28, 2023 for non-leap year. |
| Minimum date validation | `isValid()` and `getValidationErrors()` work correctly. |
| Theme adaptation | Both components use `Evently.*` tokens; colors update on theme toggle. |
| Database startup regression | Verified: Flyway validated existing v2 migrations, no re-migration needed. |
| Existing functionality preserved | Database Retry/Exit dialog, theme persistence, Inter font all intact. |

**Known limitations**: SVG icon assets not yet supplied (expected per SPEC §10); toast icons show warnings but fall back gracefully. Demo tabs are temporary and will be replaced by the final application shell in Step 5.

## Step 5 — Application Shell & Navigation

### MainFrame and sidebar

`MainFrame` is the permanent 1280 x 800 application window with a 1000 x 650
minimum size. It is composed from a fixed sidebar and a central `CardLayout`
content area. The sidebar contains the Evently wordmark, Dashboard, Events,
Participants and Calendar navigation, plus the theme toggle.

Navigation buttons use the existing `Icons` helper and `Theme` tokens. The active
page is shown with the selected background and primary foreground; hover feedback
uses the theme hover token. Sidebar and page text/background colors update
through `ThemeManager` theme-change listeners without recreating `MainFrame`.

### Navigation and shared actions

`NavigationManager` owns the four page registrations and switches them with
`CardLayout`. `AppActions` owns the shared `Action` objects used by sidebar
buttons, menu items and root-pane shortcuts.

The shell includes placeholder panels in `dashboard`, `event`, `participant`,
and `calendar`. Each independently maintainable placeholder implements
`Refreshable`; active-page refresh is currently a no-op because no page data
has been implemented.

### Menu bar and shortcuts

The menu bar contains File (Exit), View (Dashboard, Events, Participants,
Calendar, Toggle Theme, Refresh), and Help (About Evently). No nonfunctional
Edit menu items were added.

Root-pane shortcuts are Ctrl+1, Ctrl+2, Ctrl+3, Ctrl+4, F5, Ctrl+Q, and Ctrl+T.
The menu and sidebar invoke the same `AppActions` objects.

### Verification

| Check | Result |
|---|---|
| `ant resolve` | Passed. |
| `ant clean compile` | Passed; 28 Java source files compiled. |
| `ant run` | Passed startup with XAMPP MariaDB running; Flyway validated v2; the Evently shell process remained running. |
| Frame title and size | Verified with EDT shell check: title `Evently`, size 1280 x 800, minimum 1000 x 650. |
| Navigation | Verified by EDT shell check for all four pages and active-page state. |
| Shared shortcuts and actions | Verified by EDT shell check for shared dashboard and exit actions. |
| Menu bar | Verified by EDT shell check: File, View, and Help menus present. |
| Theme toggle | Verified by EDT shell check; light/dark switch updated `ThemeManager` state. |
| Database startup and migrations | Preserved; startup validated existing v2 migrations. |
| Retry/Exit startup behavior | Source flow preserved; not re-tested offline in this step. |
| Missing SVG assets | The existing icon helper falls back gracefully and logs missing Lucide files. |

**Step 5 status:** The application shell, navigation, shared actions, menu bar,
and keyboard bindings are implemented. The only intentional remaining limitation
is the placeholder content for Dashboard, Events, Participants, and Calendar.

## Step 6 — Events Backend

### Event model and status

`Event` contains the persisted event fields and uses `LocalDateTime` for start/end
values. `EventStatus` is derived centrally: cancelled events are CANCELLED,
future events are UPCOMING, active events are ONGOING, and past events are
COMPLETED. `Category` matches the fixed category table and seed data.

### DAO and service

`CategoryDao` provides category lookup and listing. `EventDao` provides insert,
update, archive, find, combined search, upcoming listing, conflict detection,
monthly statistics, and category statistics using prepared statements. Archived
events are excluded from ordinary queries.

`EventService` owns validation and persistence coordination. It rejects blank or
oversized names, missing categories and locations, missing or reversed dates,
past starts for new events, invalid changed starts, and capacities below one.
Conflict checks reject overlapping events in the same normalized location unless
the caller explicitly permits saving despite the warning.

`EventDataException` provides a friendly boundary for database failures while
technical exceptions remain in `logs/evently.log`. No migration was introduced;
the existing V1 event schema and V2 category seed remain sufficient.

### DataChangeBus

`core.DataChangeBus` provides duplicate-safe listener registration and
unregistration. Event create, update, and archive operations post change types
only after successful database operations; notifications are delivered on the EDT.

### Verification

| Check | Result |
|---|---|
| `ant resolve` | Passed. |
| `ant clean compile` | Passed; 38 Java source files compiled. |
| `ant test-backend` | Passed. A disposable event was created, found, updated, searched, listed, checked for conflict and archive, with DataChangeBus notifications verified. |
| Invalid date range | Passed through `EventOperationResult.INVALID`. |
| Invalid capacity | Passed through `EventOperationResult.INVALID`. |
| Overlap conflict | Passed after correcting the overlap operands; the conflicting event was not inserted. |
| Statistics | Passed for monthly and category aggregation. |
| Archive behavior | Passed; archived test events are excluded by ordinary lookup/search. |
| Test cleanup | Passed; test events are archived and zero test events remain active. |
| Database startup and Flyway | Existing startup and v1/v2 migrations remain intact. |

No database migration was changed or added. The verification run used XAMPP
MariaDB and left existing category/user data unchanged.

## Step 7 — Events Screen

### Events browsing

`EventsPanel` replaces the shell placeholder and loads events through
`EventService.search()` in a `SwingWorker`. Name search is debounced by 250 ms.
Category choices come from the category DAO through the service, and status choices
use `EventStatus`.

The panel provides table and card views over the same loaded event list. The
table uses `EventTableModel`, a sortable `JTable`, formatted dates, and status
rendering. The seats column explicitly shows `— / capacity` because registration
occupancy is not available in the Step 6 backend. Card view displays the event
name, category, dates, location, capacity, and status with theme-aware borders
and hover feedback.

Loading, no-events, no-results, and error states remain separate from the data
views. Database or service failures use an Events-screen retry state and
`ToastManager`; raw SQL exceptions are not shown to the user.

### Refresh and shortcuts

`EventsPanel` implements `Refreshable` and re-loads event data from F5 through
the existing navigation actions. It subscribes to relevant `DataChangeBus`
event types and unregisters its listeners and theme listener when disposed.
Outdated worker results are ignored with a request sequence.

Ctrl+F focuses the search field only while the Events panel is showing.
Double-click or Enter on a selected table row provides an informational toast
that details/editing belongs to the next step.

### Verification

| Check | Result |
|---|---|
| `ant resolve` | Passed. |
| `ant clean compile` | Passed; 39 Java source files compiled. |
| `ant run` | Passed with XAMPP MariaDB and v1/v2 Flyway state. |
| Database loading | Passed with one disposable future event; no startup or loading exceptions appeared. |
| Test cleanup | Passed; the disposable event was archived and has zero active rows. |
| Search/filter architecture | Implemented with 250 ms debounce and combined service filters. |
| Table sorting and model conversion | Implemented; manual sorted-selection interaction NOT VERIFIED. |
| Card/table switching | Implemented; filter state is retained; visual switching NOT VERIFIED. |
| Theme integration | Implemented with existing Theme/UIManager tokens; visual light/dark comparison NOT VERIFIED. |
| Ctrl+F / F5 | Ctrl+F implemented; F5 uses existing Refreshable navigation path. Manual key checks NOT VERIFIED. |
| Empty/no-results/error/loading states | Implemented; database-empty state was observed through runtime startup with zero active events. |

Remaining limitations: registration occupancy counts are not exposed, SVG icon
assets are still absent, and visual mouse/key interaction was not independently
recorded with an accessibility UI tool.

## Step 8 — Event Form

### EventFormDialog

`EventFormDialog` provides modal CREATE and EDIT modes. It loads database
categories, reuses `DateTimeComboPicker`, and converts the entered values into
the existing `Event` model. CREATE initializes a future rounded start and a
one-hour end; EDIT preserves the event ID, timestamps, capacity, category,
location, description, and cancelled state.

Save and Cancel actions are available, with Ctrl+S and Escape bindings. Duplicate
submissions are blocked while persistence is running. Successful saves close the
dialog and post a success toast; service and database failures preserve the
dialog and show a friendly error.

### Validation and conflicts

The dialog validates name, category, location, date range, past starts, and
capacity close to their fields and clears field errors after correction.
Conflict detection comes from `EventService`; a warning offers Save Anyway or
Go Back. `Save Anyway` confirms the conflict once for the current attempt, and
field changes reset the confirmation so a modified form receives a fresh check.

### EventsPanel integration

New Event opens CREATE mode. Double-click and Enter open the selected event in
EDIT mode using model-to-view row conversion. Context-menu Edit and Archive
actions use the selected event and `EventService`. Event create/update/archive
operations continue to refresh the panel through `DataChangeBus`.

### Verification

| Check | Result |
|---|---|
| `ant resolve` | Passed. |
| `ant clean compile` | Passed. |
| `ant test-event-form` | Passed; CREATE and EDIT populate/save correctly and test rows were archived. |
| Inline validation | Passed for blank name in the disposable dialog check. |
| Create mode | Passed through disposable database create and success-close behavior. |
| Edit mode | Passed through disposable database update and populated-name assertion. |
| Conflict handling | Backend conflict test passed in Step 6; modal choice behavior NOT manually verified. |
| Keyboard bindings | Implemented Ctrl+S and Escape; manual key interaction NOT VERIFIED. |
| Database startup | Existing startup/Flyway behavior remained intact. |
| Toast parent fallback | Passed; a toast with a hidden dialog parent now falls back to screen-center positioning. |

No migration was added. The disposable form test left zero active test events.

## Step 9 — Participants Backend

### Participant model and DAO

`Participant` follows the participant table fields: ID, first and last names,
e-mail, phone, optional role/company/notes, archived state, and creation/update
timestamps. Its `toString()` exposes only the database ID.

`ParticipantDao` implements insert, update, archive, lookup, combined search,
field-specific search, active listing/counting, and duplicate checks. SQL values
use prepared statements. Archive is a soft update, so registration rows remain
untouched. No schema migration was needed; the existing V1 table already has the
required columns and unique e-mail/phone constraints.

### Participant service

`ParticipantService` validates names against the specified character set and
80-character column size, requires a valid unique e-mail (150 characters) and
Algerian mobile number, normalizes spaces/dashes in phone numbers, and enforces
the role/company and `TEXT` column limits. Optional blank fields are stored as
NULL. Create/update return field-keyed `ParticipantOperationResult` errors;
database failures are logged and wrapped in `ParticipantDataException`, not
shown as raw SQL errors. Database uniqueness violations are rechecked and
reported as field-specific duplicate errors.

Successful create, update, and archive operations publish participant change
types through `DataChangeBus`; invalid and unsuccessful operations do not.

### Verification

| Check | Result |
|---|---|
| `ant resolve` | Passed. |
| `ant clean compile` | Passed; 45 Java source files compiled. |
| `ant test-participants` | Passed against a uniquely named temporary database, including a final rerun after adding phone-length coverage. The test applied existing migrations and removed only its own database afterward. |
| Participant validation, duplicate handling, and length limits | Passed for required names, character rules, e-mail/phone formats, duplicates on create/update, unchanged contact fields, and column limits. |
| DAO operations | Passed for insert, generated ID, lookup, update, combined/field search, active listing/count, and archive exclusion. |
| DataChangeBus | Passed for successful create/update/archive; invalid, duplicate, and repeated archive operations emitted no notifications. |
| Registration preservation | Passed; the registration row remained after participant archive. |
| `ant run` / database startup | Startup reached the main window process, connected to MariaDB, and validated both Flyway migrations (schema v2 up to date). The GUI process was stopped after verification, so Ant returned `-1`; UI appearance was not visually inspected. |

## Step 10 — Participants Screen & Management

### Participants screen

Replaced the participant placeholder with a sortable active-participant table,
combined search across first/last name, e-mail, phone, and company, a live count,
and loading, empty, no-results, and error states. Search requests are debounced
and run in `SwingWorker`; stale loads are canceled/ignored. The panel subscribes
to participant changes only while active and unregisters when hidden or removed.

Add, edit, archive, and refresh actions use the existing participant service.
Archiving asks for confirmation, explains that registrations are preserved, and
uses the existing soft-archive operation. Table actions convert sorted view rows
to model rows before resolving the selected participant.

### Participant form and shortcuts

`ParticipantFormDialog` supports create and edit for first name, last name,
e-mail, phone, optional role, company, and notes. It preserves values after
validation errors, displays field-specific errors, disables duplicate saves,
and saves on a background worker. Create/update success uses the existing toast
system. Ctrl+S saves, Escape cancels, Ctrl+Shift+N opens a new participant, and
Ctrl+F focuses the active screen's search. F5 continues to use the shared
current-screen refresh action.

The shared Ctrl+F action is routed to either the Events or Participants search;
the Events panel no longer installs a competing root-pane shortcut.

### Verification

| Check | Result |
|---|---|
| `ant resolve` | Passed; Ivy resolved all declared dependencies. |
| `ant clean compile` | Passed; 47 production Java sources compiled. |
| `ant test-participants` | Passed against a uniquely named disposable database. Covers empty/search states, form required-field and duplicate errors, create/edit/cancel, sorted row selection, and DataChangeBus activation/unregistration, in addition to Step 9 DAO/service checks. |
| `ant test-backend test-event-form` | Passed; existing Events backend and form regression checks both completed successfully. |
| `ant run` | Main process started, connected to MariaDB, and Flyway validated both migrations (schema version 2, no migration needed). The process was stopped after startup verification; Ant returned `-1` because the GUI process was stopped manually. Visual rendering and manual interaction were not verified. |

No schema migration or registration-management UI was added. Visual light/dark
theme checks, keyboard interaction in a visible dialog, archive confirmation
interaction, and full UI-driven search coverage remain unverified.

## Step 11 — Event Registration Backend

### Registration model and persistence

Added `Registration` and `RegistrationStatus` using the four schema-defined
statuses: REGISTERED, WAITLISTED, ATTENDED, and ABSENT. `RegistrationDao`
supports insert, lookup, event/participant listing, status listing/counting,
occupied-seat counts, status updates, and removal. Removing a registration
deletes that link as specified; event and participant records remain intact.

### Transaction and capacity rules

`RegistrationService` locks the event row with `SELECT ... FOR UPDATE` before
locking a participant or registration. Registration, cancellation with FIFO
promotion, attendance changes, and event updates are transactional. REGISTERED,
ATTENDED, and ABSENT occupy seats; WAITLISTED does not. Capacity increases
promote as many eligible active participants as fit, ordered by
`registered_at` then registration ID. Archived participants are skipped.
Capacity cannot be reduced below occupied seats, attendance cannot be recorded
for waitlisted registrations, and canceled/archived events cannot accept
registrations.

Added Flyway V3 with a waitlist lookup index and insert/update triggers as a
database-level capacity safety net. Existing migrations were not edited.
Successful registration operations publish one `REGISTRATION_CHANGED` event
after commit; failed operations publish none. Event capacity changes use the
same transaction and preserve the existing `EVENT_UPDATED` notification.

### Verification

| Check | Result |
|---|---|
| `ant resolve` | Passed; Ivy resolved the declared dependencies. |
| `ant clean compile` | Passed; 54 production Java sources compiled. |
| `ant test-registrations` | Passed on MariaDB 10.11.16 using a uniquely named disposable database. Flyway applied V1–V3; the check covered registration/full-event behavior, duplicate rejection, FIFO promotion, archive-aware promotion, attendance, capacity increases/decreases, trigger enforcement, rollback without notification, and concurrent registrations. The test database was dropped afterward. |
| `ant test-participants` | Passed on a separate disposable database with V1–V3 applied; the database was dropped afterward. |
| `ant run`, `ant test-backend`, `ant test-event-form` | Not run: these commands use the configured Evently database, and startup would apply V3 to that database. No migration or test data was applied to the configured database. Event creation/update behavior is exercised on the disposable database by `ant test-registrations`. |
| GitHub issue / pull request | PR #22 was merged into `main`. No separate Event registration backend issue was created; the available issue-creation route returned HTTP 401. |

The registration backend is implemented and verified against an isolated
database. The application GUI and its existing DB-backed event test targets
remain unverified in this step to avoid changing the configured database.

## Step 12 — Event Details Panel

### Event details and registration actions

Added a right-docked, resizable details panel to the Events screen with a
210 ms slide transition. It displays event information, status, category,
date/time, location, description, occupied/remaining capacity, and separate
registered and waitlisted participant tables. Archived participants remain
identifiable in historical registrations.

Adding a participant reuses the existing participant and registration
services. Full events ask for waitlist consent before inserting anything.
Registration context actions support marking attendance/absence and removing
the registration; removals retain the existing service's FIFO promotion
behavior. Registration and participant changes refresh the panel through
`DataChangeBus`. Event archive work now runs outside the EDT.

Double-click/Enter and the context menu open event details. The shared Edit
menu actions and Ctrl+E/Delete shortcuts operate on the selected event;
Delete is ignored while focus is in text input. Escape closes the details
panel. The details panel responds to the existing light/dark theme tokens.
No database migration was needed.

### Verification

| Check | Result |
|---|---|
| `ant resolve` | Passed; Ivy resolved the declared dependencies. |
| `ant clean compile` | Passed; 55 production Java sources compiled. |
| `ant test-event-details` | Passed against a uniquely named disposable database. Verified selected event details, capacity, archived waitlist participant display, Escape binding, and refresh after registration changes; test database dropped afterward. |
| `ant test-registrations` | Passed against a disposable database, including waitlist-consent-without-mutation and archived participant lookup checks; test database dropped afterward. |
| `ant test-participants` | Passed against a disposable database; test database dropped afterward. |
| `ant run` | Not run because it uses the configured Evently database and startup may apply V3 there. The configured database was not changed. |
| Visual checks | Light/dark appearance and animation were not visually inspected in a running desktop window. |
| GitHub issue / pull request | No Step 12 issue or PR was created; the available GitHub write route returned HTTP 401. |

The details panel and service flows are implemented and covered by isolated
integration checks. Running the application against the configured database
and visual interaction remain unverified.

## Step 13 — Participant Event Management

Added an Events action to the Participants toolbar and context menu. The
participant event dialog shows registration history and counts, supports
search and sorting, and allows eligible participants to be added to active
events, registrations to be cancelled, and attendance to be marked. Full-event
registration still requires explicit waitlist consent. Archived event and
participant history remains visible, while archived participants cannot be
changed. Operations run in `SwingWorker`; registration, event, and participant
changes refresh the dialog through `DataChangeBus`. The dialog supports
Ctrl+F to focus search, F5 to refresh, and Escape to close.

Registration cancellation now retains the row as `CANCELLED` instead of
deleting history. A forward-only Flyway V4 migration adds that status and
replaces the event/participant unique key with a generated-column unique key:
multiple cancelled history rows are allowed, while at most one active
registration per event and participant remains enforced by the database.
Cancelled rows do not occupy seats, and cancelling an occupying registration
continues to promote the earliest eligible waitlisted participant.

### Verification

| Check | Result |
|---|---|
| `ant resolve` | Passed; Ivy resolved all declared dependencies. |
| `ant compile` | Passed; 56 production sources compiled. |
| `ant test-participant-events test-registrations test-event-details test-participants` | Passed; all four checks completed against isolated disposable MariaDB databases, which were dropped afterward. Covered participant registration history, waitlist/cancellation summaries, retained cancellation rows, re-registration after cancellation, existing registration/capacity behavior, event details, and participant backend regressions. |
| `ant clean compile` | Could not complete: Ant failed to delete `build/ivy/ivy-2.6.0.jar` during `clean`. A subsequent `ant compile` succeeded. |
| `ant run` | Not run because startup would apply V4 to the configured Evently database; no migration was applied to that database. |
| Visual checks | Light/dark rendering and manual interaction were not visually inspected. |

The participant event management flow and migration are implemented and
covered by isolated integration checks. Startup against the configured
database and visual UI verification remain outstanding.

## Step 14 — Dashboard

Replaced the Dashboard placeholder with statistics cards, upcoming event
summaries, quick actions, and JFreeChart category/month visualizations.
The Dashboard is the default selected page and refreshes from `DataChangeBus`
after event, participant, and registration changes. Database aggregation is
kept in `DashboardDao` and `DashboardService`; the Swing panel performs only
rendering and navigation.

Statistics include active events, upcoming non-cancelled events, active
participants, and events scheduled in the current month. Upcoming events are
limited to four chronological entries and include occupied-seat and maximum
capacity counts. The category chart includes categories with zero events;
the monthly chart includes all twelve months in the current year.

Quick actions open the existing event and participant create dialogs or
navigate to Events and Participants. Selecting an upcoming event navigates to
Events and opens the existing details panel. Manual Refresh and F5 use the
shared `Refreshable` refresh path.

### Verification

| Check | Result |
|---|---|
| `ant resolve` | Passed; Ivy resolved JFreeChart and existing dependencies. |
| `ant compile` | Passed after implementation. |
| `ant test-dashboard` | Passed against a uniquely named disposable database. Verified active/upcoming/month participant totals, upcoming summaries, category data, and twelve-month data. The database was dropped afterward. |
| `ant test-dashboard test-participant-events test-registrations test-event-details test-participants` | Passed; all five integration checks completed successfully on disposable databases. |
| `ant clean compile` | Could not complete: Windows Ant again failed to delete `build/ivy/ivy-2.6.0.jar` during `clean`. A separate `ant compile` succeeded after the failed clean. |
| `ant run` | Not run because startup would migrate the configured Evently database. No configured database records or migrations were changed. |
| Visual checks | Light/dark rendering, chart legibility, and manual navigation were not visually inspected. |

The Dashboard implementation and isolated database checks are complete.
Running it against the configured database and visual interaction remain
outstanding.

## Step 16 — Help, About and Keyboard Shortcuts

Added themed Help, Keyboard Shortcuts, and About dialogs from the Help menu
and F1 shortcut. Help instructions describe only implemented behavior:
events, participants, registrations, waitlists, dashboard, and navigation.
The Calendar section explicitly identifies the Calendar screen as unfinished
because it remains a placeholder.

About uses `src/resources/app.properties` for version `1.0`, lists the
implemented technology stack, and does not invent an author or license holder.
Repository information is limited to the configured GitHub remote.

`AppActions` now provides real New Event, Save, Help, Shortcuts, About,
navigation, refresh, theme, exit, and search actions. Ctrl+N creates events;
Ctrl+Shift+N creates participants; Ctrl+S saves only from active event and
participant form input maps, otherwise it reports "Nothing to save."
Delete remains context-sensitive to the Events table/details panel and is not
an archive action while typing.

The shortcut reference is generated from `ShortcutCatalog`, so dialogs and
code share the same implemented shortcut list. Existing participant-event,
event-form, participant-form, and event-details Escape bindings remain intact.

### Verification

| Check | Result |
|---|---|
| `ant resolve` | Passed. |
| `ant compile` | Passed; Help, About, shortcut catalog, and resources compiled. |
| `ant test-help` | Passed in the EDT; verified all dialog titles and the required shortcut entries. |
| `ant test-help test-dashboard test-participant-events test-registrations test-event-details test-participants` | Passed; all six integration checks completed successfully on disposable databases or EDT where applicable. |
| `ant clean compile` | Not reliable in this Windows workspace because Ant may fail to delete `build/ivy/ivy-2.6.0.jar`. |
| `ant run` | Not run because startup may migrate or change the configured database. |
| Visual/theme checks | Dialog appearance and manual shortcut interaction were not visually inspected. |

Step 16 implementation is complete; no README shortcut section exists to
update. The Calendar feature and visual interaction remain outside this step.

## Step 17 — Authentication and Role-Based Access

Added a forward-only Flyway V5 migration that adds an active account flag to
the existing `users` table. Authentication uses the existing BCrypt dependency
and supports login, public organizer registration, first-run administrator
setup, logout, and session state. Password hashes are never exposed by the user
model or session.

The startup sequence still initializes configuration, creates/opens the
database, and runs Flyway before showing the Login screen. A database with no
active administrator requires operator-created first-run credentials. Existing
databases remain usable; no predictable default password is created.

Event create/update/archive and registration operations enforce the
authenticated session in the service layer. Administrators manage all events.
Organizers create events and can edit or archive only events whose `created_by`
matches their user ID. Legacy events with `created_by = NULL` are
administrator-only. The Sidebar shows the current user and role and offers logout.

### Verification

| Check | Result |
|---|---|
| `ant compile` | Passed with authentication, migration, login, and permission code. |
| `ant test-auth` | Passed in a disposable database: successful login, incorrect password, unknown account, duplicate organizer registration, inactive account, organizer ownership denial, administrator override, logout, and logged-out create rejection. |
| `ant test-auth test-event-form test-registrations test-event-details test-participants test-dashboard test-help test-participant-events` | Passed; all auth and existing disposable/EDT checks completed successfully. |
| `ant test-backend` | Not reliable as a clean Step 17 regression: it uses the configured database and encountered an existing location conflict after earlier verification data remained in that database. |
| `ant run` | Not run against the configured database. |
| Visual/login checks | Login, theme switching, current-user display, and logout were not visually inspected. |

The authentication backend and startup integration are implemented. A README
does not exist in the repository, so no README setup section could be updated.

## Step 18 — Splash Screen and Startup Experience

Added a dedicated themed `SplashScreen` to the startup flow. It appears after
application logging and theme initialization and reports real startup stages:
loading configuration, initializing the database and Flyway migrations,
initializing authentication state, and preparing the interface.

Startup still uses one `SwingWorker`; database and authentication checks run
outside the EDT. Progress updates are published to the splash on the EDT.
Successful initialization retains the splash for at least 1.5 seconds, with
the remaining delay calculated in the worker rather than on the EDT. Failures
close the splash immediately and retain the existing Retry/Exit startup dialog
and complete logging behavior.

After successful startup, authentication state determines the existing
destination: first-run setup/login through `LoginScreen`, then `MainFrame`.

### Verification

| Check | Result |
|---|---|
| `ant resolve` | Passed. |
| `ant compile` | Passed with splash and startup orchestration. |
| `ant test-splash` | Passed: EDT splash construction and minimum-duration timing calculations verified. |
| `ant test-splash test-auth test-help test-dashboard test-participant-events test-registrations test-event-details test-participants` | Passed; all eight targets completed successfully. |
| `ant run` | Launched successfully and remained running for the startup verification window without startup-exception output. The splash-to-login transition was not visually inspected. |
| Database/Flyway failure | Preserved the existing Retry/Exit startup handling; no failure-state UI was visually induced. |
| Visual/theme checks | Splash appearance, 1.5-second timing in a live display, and fade/transition appearance remain visually unverified. |

The splash implementation and orchestration are complete. No README exists to
update, and no artificial startup progress or delay is used on initialization
failure.
