# Evently – Specification (phase 1)

Desktop event planner built with Java 21 + Swing for the TP final, designed to grow into a full project. This file is the source of truth for requirements and design decisions. Phase 2 features (reminders, exports, etc.) are out of scope here and will be defined later.

## 1. Goals

- Meet every requirement of the TP final fiche (checklist in §12).
- Feel like a modern product: minimal, clean, animated, light and dark themes.
- Clean architecture so features can be added later without rewrites.

## 2. Users and roles

- Multi-user with login. Roles: `ADMIN`, `ORGANIZER`.
- Sign-up creates an `ORGANIZER`. On first run, an `admin` account is created automatically (credentials documented in the README, local dev only).
- Everyone sees all events and participants. An `ORGANIZER` can edit or archive only the events they created; an `ADMIN` can edit or archive any event.
- Events with `created_by = NULL` (created before login existed) are editable by `ADMIN` only.

## 3. Language and platform

English everywhere: UI text, code, comments, report. Desktop only. Run with `ant run` or from VS Code.

## 4. Tech stack

| Area | Choice |
|---|---|
| Language | Java 21 |
| UI | Swing + FlatLaf, FlatLaf extras (SVG icons, animated theme change), `flatlaf-fonts-inter` |
| Build | Apache Ant + Apache Ivy (Ant does not download jars on its own; Ivy resolves them into `lib/`) |
| Database | MariaDB from XAMPP (XAMPP's "MySQL" is MariaDB). Default `root`, empty password, DB `evently` |
| JDBC driver | MariaDB Connector/J, URL `jdbc:mariadb://localhost:3306/evently` |
| Migrations | Flyway (`flyway-core` + `flyway-mysql`, which also covers MariaDB), run automatically at startup |
| Charts | JFreeChart |
| Calendar | LGoodDatePicker `CalendarPanel` |
| Passwords | `at.favre.lib:bcrypt` |
| Logging | `java.util.logging`, file `logs/evently.log` |
| Icons | Lucide (SVG, ISC license), loaded through `FlatSVGIcon` |

Use the latest stable versions available on Maven Central at setup time. Verify them, do not guess version numbers.

## 5. Project layout (package by feature)

```
build.xml  ivy.xml  README.md  .gitignore
config/db.properties.example          (real db.properties is gitignored)
docs/SPEC.md  docs/TESTS.md
src/com/evently/
  app/           Main, MainFrame, Sidebar, Actions (shared Action objects), SplashScreen
  core/
    config/      AppConfig (reads config/db.properties)
    db/          Database (create DB if missing, run Flyway, hand out connections)
    ui/          Theme, ThemeManager, Icons, ToastManager, DateTimeComboPicker, StatusBadge, Refreshable
    DataChangeBus (fires when events/participants/registrations change; listeners update on the EDT)
  auth/          User, Role, UserDao, AuthService, Session, LoginPanel
  event/         Category, Event, EventStatus, EventDao, EventService, EventsPanel, EventCard,
                 EventFormDialog, EventDetailsPanel
  participant/   Participant, ParticipantDao, ParticipantService, ParticipantsPanel, ParticipantFormDialog
  registration/  Registration, RegistrationStatus, RegistrationDao, RegistrationService
  calendar/      CalendarScreen, DayEventsPopup
  dashboard/     DashboardPanel, StatCard, charts
src/resources/
  db/migration/  V1__init_schema.sql, V2__seed_categories.sql, ...
  icons/         Lucide SVG files
```

Inside each feature: model, then DAO (JDBC), then service (business rules), then UI. The UI calls services only, never DAOs or SQL.

## 6. Database schema (V1 migration)

```sql
CREATE TABLE users (
  id INT AUTO_INCREMENT PRIMARY KEY,
  username VARCHAR(50) NOT NULL UNIQUE,
  email VARCHAR(150) NOT NULL UNIQUE,
  password_hash VARCHAR(100) NOT NULL,
  full_name VARCHAR(100) NOT NULL,
  role ENUM('ADMIN','ORGANIZER') NOT NULL DEFAULT 'ORGANIZER',
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE categories (
  id INT AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(50) NOT NULL UNIQUE,
  color_hex CHAR(7) NOT NULL
);

CREATE TABLE events (
  id INT AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(150) NOT NULL,
  description TEXT,
  category_id INT NOT NULL,
  start_datetime DATETIME NOT NULL,
  end_datetime DATETIME NOT NULL,
  location VARCHAR(200) NOT NULL,
  max_participants INT NOT NULL,
  cancelled TINYINT(1) NOT NULL DEFAULT 0,
  archived TINYINT(1) NOT NULL DEFAULT 0,
  created_by INT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  CONSTRAINT fk_events_category FOREIGN KEY (category_id) REFERENCES categories(id),
  CONSTRAINT fk_events_user FOREIGN KEY (created_by) REFERENCES users(id) ON DELETE SET NULL,
  CONSTRAINT chk_events_capacity CHECK (max_participants > 0),
  CONSTRAINT chk_events_dates CHECK (end_datetime > start_datetime),
  INDEX idx_events_start (start_datetime)
);

CREATE TABLE participants (
  id INT AUTO_INCREMENT PRIMARY KEY,
  first_name VARCHAR(80) NOT NULL,
  last_name VARCHAR(80) NOT NULL,
  email VARCHAR(150) NOT NULL UNIQUE,
  phone VARCHAR(20) NOT NULL UNIQUE,
  role VARCHAR(80),
  company VARCHAR(120),
  notes TEXT,
  archived TINYINT(1) NOT NULL DEFAULT 0,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

CREATE TABLE registrations (
  id INT AUTO_INCREMENT PRIMARY KEY,
  event_id INT NOT NULL,
  participant_id INT NOT NULL,
  status ENUM('REGISTERED','WAITLISTED','ATTENDED','ABSENT') NOT NULL DEFAULT 'REGISTERED',
  registered_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uq_registration UNIQUE (event_id, participant_id),
  CONSTRAINT fk_reg_event FOREIGN KEY (event_id) REFERENCES events(id),
  CONSTRAINT fk_reg_participant FOREIGN KEY (participant_id) REFERENCES participants(id)
);
```

Seed (V2), English names with a color each used in calendar and cards: Conference `#6366F1`, Meeting `#14B8A6`, Workshop `#F59E0B`, Training `#8B5CF6`, Birthday `#EC4899`. The list is fixed: there is no screen to edit categories.

## 7. Business rules

**Event status (computed, not stored).** If `cancelled` then CANCELLED; else if now < start then UPCOMING; else if now <= end then ONGOING; else COMPLETED. Colors: Upcoming `#3B82F6`, Ongoing `#16A34A`, Completed `#64748B`, Cancelled `#DC2626`.

**Archive instead of delete.** The "Delete" actions set `archived = 1` after a confirmation dialog ("This event will be archived and hidden from all lists."). Archived rows are hidden everywhere in phase 1. Registrations of archived events or participants stay in the database. Archived participants do not appear in "add participant" pickers.

**Event validation.**
- Name required, max 150. Category required. Location required (free text, max 200). Max participants is an integer >= 1.
- End must be after start.
- A new event cannot start in the past. On edit, the start is checked against "now" only if the user changed it.
- Time/place clash (same location, ignoring case and spaces, overlapping time, other non-archived and non-cancelled event) shows a warning with "Save anyway". It does not block.
- "Mark as cancelled" is available when editing.

**Participant validation.**
- First name and last name required, letters, spaces, hyphens and apostrophes only.
- E-mail required, format like `example@gmail.com`, unique.
- Phone required, Algerian format `^(\+213|0)[567]\d{8}$` after removing spaces and dashes, unique.
- Role, company, notes optional (no photo).
- Duplicate e-mail or phone shows an inline error under the field.

**Capacity and waiting list.**
- Occupied seats = registrations with status REGISTERED, ATTENDED or ABSENT. Remaining seats = `max_participants - occupied`. WAITLISTED does not count.
- Registering when full shows a warning: "This event is full. Add to the waiting list?". Yes creates a WAITLISTED registration, No cancels.
- Removing an occupying registration promotes the earliest WAITLISTED registration (by `registered_at`) to REGISTERED, in the same transaction, with a toast.
- Raising `max_participants` promotes as many waitlisted people as fit. Lowering it below the occupied count is rejected.
- Attendance (ATTENDED / ABSENT) can be set only on occupying registrations.
- Enforced twice: in `RegistrationService` inside a transaction (lock the event row with `SELECT ... FOR UPDATE`) and by a DB trigger (migration `V3`) as a safety net.

## 8. Screens

**Shell.** One `JFrame`. Left sidebar (wordmark "Evently", Dashboard, Events, Participants, Calendar; theme toggle and, once login exists, current user and Logout at the bottom). Content area uses `CardLayout`. The event details side panel docks on the right of the content area. Add/edit forms are modal `JDialog`s. The window is resizable, minimum size 1000 x 650, maximizable to full screen. A status bar at the bottom shows DB connection state.

**Splash.** Undecorated window with the "Evently" wordmark (no logo yet), tagline and a progress bar showing real startup steps (config, database, migrations, UI). Minimum display about 1.5 s, then fades into login.

**Login.** Login and sign-up in one screen (toggle). Inline validation. Password hashed with BCrypt.

**Dashboard.**
- Four stat cards: total events, upcoming events, total participants, events this month.
- "Upcoming events" list with 2 to 4 rows, each clickable to open the details side panel.
- Quick-action buttons: New Event, Add Participant.
- Two JFreeChart charts: events per category, events per month. Styled from the active theme and restyled on theme change.
- Refreshes automatically through `DataChangeBus` (no polling).

**Events.**
- Header: title, live search by name (debounced about 250 ms), Category combo, Status combo, Reset button, New Event button, view toggle Table / Cards. Filters combine.
- Table: sortable columns Name, Category, Start, End, Location, Seats (occupied/max), Status (colored badge). Row hover highlight, zebra rows.
- Cards: category-colored strip, name, date range, location, seats progress bar, status badge.
- Double-click or Enter opens the details side panel. Right-click context menu: View details, Edit, Delete (archive).
- Empty state ("No events yet" with a New Event button). Loading with `SwingWorker`.

**Event form (dialog).** Fields with labels above: Name, Category, Start and End (`DateTimeComboPicker`), Location, Max participants (spinner), Description (multi-line text area). Inline red error text under invalid fields. Save button and Ctrl+S, Cancel button and Esc.

**`DateTimeComboPicker`.** Five combo boxes: Day, Month (list of 12 month names), Year (current year to current year + 5), Hour, Minute (5-minute steps). The day list adapts to the month and leap years. `getValue()` / `setValue()` use `LocalDateTime`.

**Event details side panel.** Slides in from the right (about 380 px, animated). Shows name, status badge, category chip, start/end, location, description, seats progress ("12 / 30, 18 left"), participants table (name, e-mail, registration status) with registered and waitlisted groups. Actions: Edit, Delete (archive), Add participant, Remove participant, change attendance status. Esc closes it.

**Participants.** Table with live search over first name, last name, e-mail, phone and company, sortable columns, add/edit dialog, archive with confirmation. A participant row can show "Events" to see and manage the events they are registered for (add to event, remove, status). Both directions (from event and from participant) use `RegistrationService`.

**Calendar.** Month view only, Sunday first, previous/next navigation, "Today" button. Days with events get a colored background from the event category. A day with several events (and days covered by multi-day events) is split into several colored bands. Click a day: popup listing that day's events (click one to open details). Double-click a day: opens the event form with that date prefilled (not allowed in the past). If the library cannot paint split backgrounds, say what is possible and propose the closest alternative before changing the approach.

## 9. Menu bar and keyboard shortcuts

Every shortcut must run a real action. Each command is one shared `Action` object used by the menu item, key binding and any button. Register bindings on the root pane with `WHEN_IN_FOCUSED_WINDOW`.

| Menu | Items |
|---|---|
| File | New Event, New Participant, Save, Exit |
| Edit | Edit Event, Delete Event, Find |
| View | Dashboard, Events, Participants, Calendar, Refresh, Toggle Theme |
| Help | Instructions, About |

| Shortcut | Action |
|---|---|
| Ctrl+N | New event |
| Ctrl+S | Save: submits the open form (event or participant dialog); otherwise toast "Nothing to save" |
| Ctrl+F | Focus the search field of the current screen |
| Ctrl+E | Edit the selected event (toast if nothing is selected) |
| Delete | Archive the selected event, with confirmation. Active only when the events table or details panel has focus, never while typing in a text field |
| F5 | Refresh the current screen |
| Ctrl+Q | Quit |
| F1 | Help / Instructions |
| Ctrl+Shift+N | New participant (extra) |
| Ctrl+1 / 2 / 3 / 4 | Dashboard / Events / Participants / Calendar (extra) |
| Ctrl+T | Toggle theme (extra) |
| Esc | Close dialog or side panel |

Mnemonics: Alt+F, Alt+E, Alt+V, Alt+H. Help > Instructions shows a dialog with a short guide and the shortcut table. About shows name, version 1.0, authors and technologies.

## 10. Design system

- **Mood.** Minimal and clean. Blue primary, lots of whitespace, 1 px borders instead of heavy shadows, 8 px spacing grid.
- **Font.** Inter (bundled through `flatlaf-fonts-inter`). Body 13, section titles 16 semibold, page titles 20 semibold, stat numbers 28 bold.
- **Shapes.** Rounded buttons (arc about 12), cards radius 12, pill badges.
- **Buttons.** Primary (filled blue), secondary (outlined), danger (red), icon-only with tooltip.
- **Icons.** Lucide SVG, 18 to 20 px. Needed icons: layout-dashboard, calendar, users, calendar-plus, user-plus, search, sun, moon, pencil, archive, x, check, info, alert-triangle, chevron-left, chevron-right, log-out. Copilot lists the filenames it expects, and the SVGs are added to `src/resources/icons` by hand.

| Token | Light | Dark |
|---|---|---|
| background | `#F8FAFC` | `#0B1220` |
| surface | `#FFFFFF` | `#111A2E` |
| border | `#E2E8F0` | `#243049` |
| text | `#0F172A` | `#E5EAF3` |
| textMuted | `#64748B` | `#94A3B8` |
| primary | `#2563EB` | `#3B82F6` |
| primaryHover | `#1D4ED8` | `#60A5FA` |
| primarySoft | `#DBEAFE` | `#1E3A8A` |
| danger | `#DC2626` | `#EF4444` |
| success | `#16A34A` | `#22C55E` |
| warning | `#D97706` | `#F59E0B` |

- **Theme toggle.** Light and dark, animated change, remembered with `java.util.prefs`.
- **Toasts.** Custom, bottom-right, types SUCCESS / ERROR / WARNING / INFO, slide and fade in (about 200 ms), auto-dismiss after 3 s, stacking, themed. `JOptionPane` only for confirmations and fatal errors.
- **Animations** (FlatLaf `Animator`, each under 250 ms, never block the EDT): theme switch, sidebar hover and active indicator, screen switch (fade), side panel slide, toasts, card hover, button press.
- **Empty states, tooltips on icon buttons, bottom status bar.**

## 11. Errors, logging and configuration

- Friendly message for the user (toast or dialog), full stack trace in `logs/evently.log`. Never swallow an exception.
- If the database is unreachable at startup, show an error dialog (Retry / Exit). Start XAMPP's MySQL first.
- `config/db.properties` (gitignored) holds host, port, database, user, password. `config/db.properties.example` is committed with XAMPP defaults. At startup the app creates the `evently` database if it is missing, then runs Flyway.
- SQL only through `PreparedStatement`. List loading and dashboard queries run in `SwingWorker`.

## 12. TP fiche checklist, mockups, tests, report

**Fiche requirements and where they live**

| Fiche item | Covered by |
|---|---|
| A. Dashboard (totals, upcoming list, quick access) | §8 Dashboard |
| B. Event Management (add, edit, delete, details, search by name, filter by category/status; 7 event fields) | §6, §7, §8 Events and Event form |
| C. Participants Management (add, edit, delete, associate, search; name, first name, e-mail, phone) | §7, §8 Participants |
| D. Calendar (by date, navigate months, mark days, events of selected date) | §8 Calendar |
| E. Event Details | §8 side panel |
| JMenuBar File / Edit / View / Help | §9 |
| Keyboard shortcuts, each functional | §9 |
| UI/UX constraints (consistent, readable fonts, icons, explicit messages, input validation, delete confirmation, visual status distinction) | §7, §10 |

**Figma mockups** (needed for report part 3, do them before or in parallel with coding): splash, login, dashboard, events table, events cards, event form dialog, event details side panel, participants, calendar with day popup, one dark-theme variant.

**Manual tests.** `docs/TESTS.md`, a table with ID, feature, steps, expected result, actual result, status. Covers every feature, every shortcut, every validation rule, capacity and waiting list, theme toggle, DB-down startup.

**Report (Word, English), mapping to the 10 required parts**

| Report part | Material |
|---|---|
| 1 Introduction | §1 |
| 2 Needs analysis | §2, §8, fiche checklist above |
| 3 UI/UX design | Figma mockups |
| 4 Graphic choices | §10 |
| 5 Architecture | §5, §6 (diagrams: packages, windows, classes) |
| 6 Swing components | JFrame, JMenuBar, JTable, CardLayout, JDialog, JComboBox, JSpinner, JTextArea, JPopupMenu, SwingWorker, FlatLaf, JFreeChart, CalendarPanel, with a reason for each |
| 7 Event-driven programming | listeners, `Action` objects, `DataChangeBus`, `SwingWorker`, EDT |
| 8 Accelerators | §9 |
| 9 Tests and validation | `docs/TESTS.md` |
| 10 Conclusion | lessons, difficulties, improvements (phase 2) |

## 13. Git workflow

`main` is always working. One feature branch per prompt step (`feature/<name>`), merged through a pull request that closes its GitHub issue. Conventional Commits (`feat:`, `fix:`, `chore:`, `docs:`). A GitHub Project board with columns Backlog / In progress / Done. README with description, features, screenshots, setup, shortcuts table.
