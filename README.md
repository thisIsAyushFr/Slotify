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

**Terminal version:** `run.bat console` (or `java --enable-native-access=ALL-UNNAMED -cp "out;lib/*" Main console`).
It has the same features as the web page as a numbered menu, and uses the same `slotify.db`, so
data added in one shows up in the other. Don't run both at the same time: the web server keeps a copy
in memory and would not see changes made from the terminal until it is restarted.

Data is saved in `slotify.db`. The first run creates it with demo data
(4 subjects, 4 teachers, 2 batches, 3 rooms, 15 classes). **To reset, stop the server and delete `slotify.db`.**
You can open the file with any SQLite viewer (e.g. DB Browser for SQLite).

## Demo walkthrough (for the presentation)
Delete `slotify.db` first so you start from the demo data, then run `run.bat`.

1. **Timetable:** show batch B1 and B2, then switch to teacher T3 (teaches in both batches).
2. **Add class** with these values (teacher · subject · batch · room · day · period). Each should be rejected:

| Try | Result |
|---|---|
| T1 · JAVA · B2 · R102 · MON · 1 | Clash: teacher T1 already teaching JAVA to B1 on MON P1 |
| T4 · OS · B2 · R101 · TUE · 1 | Clash: room R101 already booked by B1 on TUE P1 |
| T4 · OS · B1 · R102 · MON · 2 | Clash: batch B1 already has DBMS on MON P2 |
| T1 · DBMS · B1 · R101 · FRI · 1 | Teacher T1 doesn't teach DBMS. |
| T1 · JAVA · B1 · LAB1 · FRI · 5 | Room LAB1 (capacity 30) is too small for batch B1 (60 students). |

   The three clash rows are saved automatically. Open the **Conflicts** tab (terminal: option 14) to show them under each teacher.
3. **Accepted class:** T4 · OS · B1 · R101 · MON · 5. It shows up in B1's grid.
4. **Free slots:** teacher T1 has 37 of 40 free (36 after you add a class for T1); room LAB1 has 40 of 40.
5. **Search:** by teacher T3, and by subject JAVA (4 classes, sorted by day).
6. **Manage data:** add a subject, then a teacher for it, then schedule it.
7. **Persistence:** stop the server, start it again; everything is still there.

## Pages
| Page | What it does |
|---|---|
| Timetable | Mon–Fri × P1–P8 grid for a batch or teacher; ✕ deletes a class |
| Add class | Pick teacher, subject, batch, room, day, period; shows clash/validation errors |
| Free slots | Free periods for a teacher or room |
| Search | Classes by teacher or subject |
| Conflicts | One card per teacher listing every blocked clash (teacher, room or batch) with when and why; "Clear list" empties it |
| Manage data | Add subjects, teachers, batches, classrooms |

The UI has a light/dark switch (remembered per browser), works on desktop, tablet and phone, and can be used with the keyboard alone.

## Project layout
| Path | Purpose |
|---|---|
| `src/Subject`, `Teacher`, `Batch`, `Classroom`, `Day`, `Slot`, `TimetableEntry` | Data model |
| `src/TimetableManager.java` | In-memory data + rules: clash checks, validation, free slots, search |
| `src/Database.java` | SQLite schema, demo data, load on start, save on every change |
| `src/WebServer.java` | Serves `web/` and the JSON API (JDK built-in HTTP server) |
| `src/Json.java` | Tiny JSON builder |
| `src/ConsoleApp.java` | Terminal menu (same rules and database as the web app) |
| `src/Main.java` | Opens the database; starts the web server, or the terminal menu with `console` |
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

# Testing