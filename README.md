# Slotify

Console-based timetable manager in Java: create timetables, detect clashes, find free slots, search, and print weekly grids.

## Requirements
- JDK 17+ (uses switch expressions and text blocks)

## Build & run
```
javac -d out src/*.java
java -cp out Main
```

The app starts with sample data (3 subjects, 3 teachers, 2 batches, 3 rooms, 4 entries). Use the menu to add more.

## Project layout
| File | Purpose |
|---|---|
| `Subject`, `Teacher`, `Batch`, `Classroom` | Data model |
| `Day`, `Slot` | Week grid: Mon–Fri, 8 periods (P1 = 09:00, 1 h each) |
| `TimetableEntry` | One scheduled class (teacher + subject + room + batch + slot) |
| `TimetableManager` | Stores everything; clash checks, free slots, search, reports |
| `Main` | Sample data + console menu |

## Team split
- **Member 1**: model classes and `Main` menu
- **Member 2**: clash detection and free slots (`hasConflict`, `addEntry`, `getFreeSlots*`)
- **Member 3**: search and weekly report (`searchBy*`, `printWeeklyGrid*`)
