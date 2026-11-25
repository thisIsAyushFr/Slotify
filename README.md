# Slotify

Timetable manager with a web frontend (HTML/CSS/JS) and a Java backend that stores everything in SQLite.
Create timetables, reject clashes, find free slots, search, and view weekly grids in the browser.

## Requirements
- JDK 17+ (no Maven needed)
- The jars in `lib/` (SQLite JDBC driver + SLF4J) are included

## Run
Windows: double-click `run.bat`, or from a terminal:
```
javac -cp "lib/*" -d out src/*.java
java --enable-native-access=ALL-UNNAMED -cp "out;lib/*" Main
```
(macOS/Linux: use `out:lib/*` instead of `out;lib/*`.)

Then open **http://localhost:8080**. Pass a port to use another one: `run.bat 9000`.

Data is saved in `slotify.db`. The first run creates it with sample data
(3 subjects, 3 teachers, 2 batches, 3 rooms, 4 classes). **To reset, stop the server and delete `slotify.db`.**
You can open the file with any SQLite viewer (e.g. DB Browser for SQLite).

## Pages
| Page | What it does |
|---|---|
| Dashboard | Totals, today's classes, room usage and teacher load for the week |
| Timetable | Mon–Fri × P1–P8 grid (days as columns) for a batch (students), teacher or subject. Select a class for details or to delete it; select an empty slot to add one. Prints on one landscape page |
| Add class | Form with a live week preview: red periods clash with the chosen teacher, room or batch (the server still makes the final check) |
| Free slots | Free and busy periods for a teacher or room; select a free period to add a class there |
| Search | Classes by teacher or subject (cards on small screens) |
| Reports | Weekly timetable report for one or all batches, teachers, subjects or rooms; print / save as PDF or download `.txt` |
| Manage data | Add subjects, teachers, batches, classrooms |

The UI has a light/dark switch (remembered per browser), works on desktop, tablet and phone, and can be used with the keyboard alone.

## Project layout
| Path | Purpose |
|---|---|
| `src/Subject`, `Teacher`, `Batch`, `Classroom`, `Day`, `Slot`, `TimetableEntry` | Data model |
| `src/TimetableManager.java` | In-memory data + rules: clash checks, validation, free slots, search |
| `src/Report.java` | Plain-text weekly timetable reports (grid + totals per day / subject) |
| `src/Database.java` | SQLite schema, sample data, load on start, save on every change |
| `src/WebServer.java` | Serves `web/` and the JSON API (JDK built-in HTTP server) |
| `src/Json.java` | Tiny JSON builder |
| `src/Main.java` | Opens the database and starts the server |
| `web/` | `index.html`, `style.css`, `app.js` |

## API
| Request | Purpose |
|---|---|
| `GET /api/data` | Everything (subjects, teachers, batches, rooms, classes) |
| `POST /api/subjects` · `teachers` · `batches` · `rooms` | Add one (form fields; subjects as `JAVA,DBMS`) |
| `POST /api/entries` | Add a class: `teacher, subject, room, batch, day, period` → 400 with reason on clash |
| `DELETE /api/entries?id=N` | Delete a class |
| `GET /api/free?teacher=T1` or `?room=R101` | Free slots |
| `GET /api/search?teacher=` / `?subject=` / `?batch=` | Classes, sorted by day and period |
| `GET /api/report?kind=batch\|teacher\|subject\|room&id=X` | Weekly report as plain text (leave out `id` for all; add `&download=1` to save as a file) |
