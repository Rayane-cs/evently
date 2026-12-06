# Evently – Copilot instructions

Evently is a multi-user desktop event planner (Java 21 + Swing, MariaDB through XAMPP). The full requirements and every design decision are in `docs/SPEC.md`. Read the relevant section before starting a task.

## How to work

- Make small, surgical changes. Do exactly what the prompt asks and nothing more: no refactors, renames, reformatting or extra features outside the requested scope.
- One task per change. If something outside the scope needs fixing, mention it in your answer instead of doing it.
- The project must compile after every change (`ant compile`).
- Do not invent libraries, versions or APIs. If you are not sure an API exists, say so and ask.
- End every answer with the list of files created or changed and how to run or verify the change.
- Do not touch `lib/`, `.github/` or `docs/` unless the prompt says so.

## Stack

- Java 21, Swing, built with Apache Ant (no Maven or Gradle). Dependencies come from Apache Ivy (`ivy.xml`) into `lib/` (gitignored).
- FlatLaf (+ extras, Inter font) for look and feel. Lucide SVG icons through `FlatSVGIcon`.
- MariaDB (XAMPP) with MariaDB Connector/J (`jdbc:mariadb://`). Schema managed by Flyway in `src/resources/db/migration`.
- JFreeChart for charts, LGoodDatePicker `CalendarPanel` for the calendar, `at.favre.lib:bcrypt` for passwords.
- `java.util.logging` for logs (`logs/`, gitignored).
- No other frameworks: no Spring, no Hibernate, no Lombok.

## Architecture

- Package by feature under `com.evently`: `app`, `core`, `auth`, `event`, `participant`, `registration`, `calendar`, `dashboard`.
- Inside a feature: model, DAO (JDBC), service (business rules), UI (panels and dialogs). The UI calls services only, never DAOs or SQL.
- DAOs use `PreparedStatement` only, with try-with-resources. Never build SQL by string concatenation.
- Services own transactions and business rules (capacity, waiting list, status, validation).
- Load lists and dashboard data in `SwingWorker`. Touch Swing components only on the EDT.
- Each command (new event, save, search, ...) is one shared `Action` object reused by the menu item, key binding, sidebar and buttons.
- Data changes are announced through `core.DataChangeBus` so screens refresh themselves.

## Code conventions

- English identifiers, comments and UI text. Short Javadoc on public classes and non-obvious methods.
- Classes in PascalCase, methods and fields in camelCase, constants in UPPER_SNAKE_CASE, tables and columns in snake_case.
- No magic numbers or hard-coded colors in UI classes: use `Theme` tokens and `Icons`.
- Never swallow an exception: log it with `java.util.logging` and show a friendly toast or dialog.

## UI conventions

- Minimal and clean. Blue primary (`#2563EB` light, `#3B82F6` dark), Inter font, rounded buttons, 8 px spacing grid. Light and dark themes must both work.
- Labels above fields. Inline red error text under invalid fields.
- Feedback through the custom toast. `JOptionPane` only for confirmations and fatal errors.
- Dates and times use the reusable `DateTimeComboPicker` (day, month name, year, hour, minute combo boxes).
- Animations use FlatLaf's `Animator`, last under 250 ms and never block the EDT.

## Database

- Never edit a migration that was already applied. Add a new `V<n>__description.sql`.
- Credentials live in `config/db.properties` (gitignored). Keep `config/db.properties.example` up to date.
- Events and participants are archived (`archived = 1`), never physically deleted by the UI.

## Git

- One feature branch per task (`feature/<name>`). Small commits in Conventional Commits style (`feat:`, `fix:`, `chore:`, `docs:`).
