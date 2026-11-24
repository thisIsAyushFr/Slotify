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
| Tab | What it does |
|---|---|
| Timetable | Mon–Fri × P1–P8 grid for a batch or teacher; ✕ deletes a class |
| Add class | Pick teacher, subject, batch, room, day, period; shows clash/validation errors |
| Free slots | Free periods for a teacher or room |
| Search | Classes by teacher or subject |
| Manage data | Add subjects, teachers, batches, classrooms |

## Project layout
| Path | Purpose |
|---|---|
| `src/Subject`, `Teacher`, `Batch`, `Classroom`, `Day`, `Slot`, `TimetableEntry` | Data model |
| `src/TimetableManager.java` | In-memory data + rules: clash checks, validation, free slots, search |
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
