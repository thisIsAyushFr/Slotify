import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Scanner;

/** Terminal menu for Slotify. Uses the same rules and the same slotify.db as the web app. */
public class ConsoleApp {
    private static final int CELL = 14;

    private final TimetableManager manager;
    private final Database db;
    private final Scanner sc = new Scanner(System.in);

    public ConsoleApp(TimetableManager manager, Database db) {
        this.manager = manager;
        this.db = db;
    }

    public void run() {
        System.out.println("=== Slotify: Timetable Manager (terminal) ===");
        while (true) {
            printMenu();
            String choice = prompt("Choose");
            System.out.println();
            try {
                switch (choice) {
                    case "1" -> addTeacher();
                    case "2" -> addSubject();
                    case "3" -> addBatch();
                    case "4" -> addRoom();
                    case "5" -> addEntry();
                    case "6" -> freeSlotsForTeacher();
                    case "7" -> freeSlotsForRoom();
                    case "8" -> searchByTeacher();
                    case "9" -> searchBySubject();
                    case "10" -> gridForTeacher();
                    case "11" -> gridForBatch();
                    case "12" -> listAll();
                    case "13" -> deleteEntry();
                    case "14" -> showConflicts();
                    case "15" -> clearConflicts();
                    case "0" -> { System.out.println("Bye!"); return; }
                    default -> System.out.println("Invalid choice.");
                }
            } catch (SQLException e) {
                System.out.println("Database error: " + e.getMessage());
            }
            System.out.println();
        }
    }

    private void printMenu() {
        System.out.println("""
                ----------------------------------------
                 1. Add teacher        2. Add subject
                 3. Add batch          4. Add classroom
                 5. Add timetable entry
                 6. Free slots for teacher
                 7. Free slots for room
                 8. Search by teacher  9. Search by subject
                10. Weekly grid: teacher
                11. Weekly grid: batch
                12. List all data
                13. Delete a class
                14. Show conflicts (per teacher)
                15. Clear conflicts list
                 0. Exit
                ----------------------------------------""");
    }

    // ---------- Adding data ----------

    private void addSubject() throws SQLException {
        String code = prompt("Subject code").toUpperCase();
        if (code.isEmpty()) { System.out.println("Code can't be empty."); return; }
        if (manager.getSubject(code) != null) { System.out.println("Subject " + code + " already exists."); return; }
        Subject s = new Subject(code, prompt("Name"));
        db.insertSubject(s);
        manager.addSubject(s);
        System.out.println("Subject added.");
    }

    private void addTeacher() throws SQLException {
        String id = prompt("Teacher id");
        if (id.isEmpty()) { System.out.println("Id can't be empty."); return; }
        if (manager.getTeacher(id) != null) { System.out.println("Teacher " + id + " already exists."); return; }
        String name = prompt("Name");
        List<String> codes = promptCodes();
        if (codes == null) return;
        Teacher t = new Teacher(id, name, codes);
        db.insertTeacher(t);
        manager.addTeacher(t);
        System.out.println("Teacher added.");
    }

    private void addBatch() throws SQLException {
        String id = prompt("Batch id");
        if (id.isEmpty()) { System.out.println("Id can't be empty."); return; }
        if (manager.getBatch(id) != null) { System.out.println("Batch " + id + " already exists."); return; }
        String name = prompt("Name");
        Integer size = promptPositiveInt("Number of students");
        if (size == null) return;
        List<String> codes = promptCodes();
        if (codes == null) return;
        Batch b = new Batch(id, name, size, codes);
        db.insertBatch(b);
        manager.addBatch(b);
        System.out.println("Batch added.");
    }

    private void addRoom() throws SQLException {
        String id = prompt("Room id");
        if (id.isEmpty()) { System.out.println("Id can't be empty."); return; }
        if (manager.getRoom(id) != null) { System.out.println("Room " + id + " already exists."); return; }
        Integer cap = promptPositiveInt("Capacity");
        if (cap == null) return;
        Classroom r = new Classroom(id, cap);
        db.insertRoom(r);
        manager.addRoom(r);
        System.out.println("Classroom added.");
    }

    private void addEntry() throws SQLException {
        Teacher t = manager.getTeacher(prompt("Teacher id"));
        if (t == null) { System.out.println("Teacher not found."); return; }
        Subject s = manager.getSubject(prompt("Subject code").toUpperCase());
        if (s == null) { System.out.println("Subject not found."); return; }
        Classroom r = manager.getRoom(prompt("Room id"));
        if (r == null) { System.out.println("Room not found."); return; }
        Batch b = manager.getBatch(prompt("Batch id"));
        if (b == null) { System.out.println("Batch not found."); return; }
        Slot slot = promptSlot();
        if (slot == null) return;

        TimetableEntry e = new TimetableEntry(t, s, r, b, slot);
        String error = manager.checkEntry(e);
        if (error != null) {
            System.out.println("Rejected. " + error);
            if (Conflict.isClash(error)) {
                Conflict c = new Conflict(e, error);
                c.setId(db.insertConflict(c));
                manager.addConflict(c);
                System.out.println("(Saved to the conflicts list, option 14.)");
            }
            return;
        }
        e.setId(db.insertEntry(e));
        manager.putEntry(e);
        System.out.println("Entry added: " + e);
    }

    private void deleteEntry() throws SQLException {
        printEntries(manager.getEntries());
        Integer id = promptPositiveInt("Id of the class to delete");
        if (id == null) return;
        if (!manager.removeEntry(id)) { System.out.println("No class with id " + id + "."); return; }
        db.deleteEntry(id);
        System.out.println("Class deleted.");
    }

    // ---------- Conflicts ----------

    private void showConflicts() {
        System.out.println("Blocked clashes, per teacher (" + manager.getConflicts().size() + " in total)");
        for (Teacher t : manager.getTeachers()) {
            List<Conflict> list = manager.getConflictsForTeacher(t.getId());
            System.out.println();
            System.out.println(t.getId() + " - " + t.getName() + ": "
                    + (list.isEmpty() ? "no conflicts" : list.size() + " conflict(s)"));
            for (Conflict c : list) {
                System.out.println("  [" + c.getKind() + "] " + c.getSlot().getDay() + " P" + c.getSlot().getPeriod()
                        + "  " + c.getSubject().getCode() + " / " + c.getBatch().getId() + " / " + c.getRoom().getId()
                        + "  (" + c.getTime() + ")");
                System.out.println("      " + c.getReason());
            }
        }
    }

    private void clearConflicts() throws SQLException {
        db.clearConflicts();
        System.out.println("Cleared " + manager.clearConflicts() + " conflict(s).");
    }

    // ---------- Free slots & search ----------

    private void freeSlotsForTeacher() {
        String id = prompt("Teacher id");
        if (manager.getTeacher(id) == null) { System.out.println("Teacher not found."); return; }
        printSlots(manager.getFreeSlotsForTeacher(id));
    }

    private void freeSlotsForRoom() {
        String id = prompt("Room id");
        if (manager.getRoom(id) == null) { System.out.println("Room not found."); return; }
        printSlots(manager.getFreeSlotsForRoom(id));
    }

    private void searchByTeacher() {
        String id = prompt("Teacher id");
        if (manager.getTeacher(id) == null) { System.out.println("Teacher not found."); return; }
        printEntries(manager.searchByTeacher(id));
    }

    private void searchBySubject() {
        String code = prompt("Subject code").toUpperCase();
        if (manager.getSubject(code) == null) { System.out.println("Subject not found."); return; }
        printEntries(manager.searchBySubject(code));
    }

    // ---------- Weekly grids ----------

    private void gridForTeacher() {
        String id = prompt("Teacher id");
        Teacher t = manager.getTeacher(id);
        if (t == null) { System.out.println("Teacher not found."); return; }
        printGrid("Weekly timetable: " + t.getId() + " - " + t.getName() + "  (SUBJ/BATCH/ROOM)",
                manager.searchByTeacher(id),
                e -> e.getSubject().getCode() + "/" + e.getBatch().getId() + "/" + e.getRoom().getId());
    }

    private void gridForBatch() {
        String id = prompt("Batch id");
        Batch b = manager.getBatch(id);
        if (b == null) { System.out.println("Batch not found."); return; }
        printGrid("Weekly timetable: " + b.getId() + " - " + b.getName() + "  (SUBJ/TEACHER/ROOM)",
                manager.searchByBatch(id),
                e -> e.getSubject().getCode() + "/" + e.getTeacher().getId() + "/" + e.getRoom().getId());
    }

    private void printGrid(String title, List<TimetableEntry> entries,
                           java.util.function.Function<TimetableEntry, String> cell) {
        Map<Slot, TimetableEntry> bySlot = new HashMap<>();
        for (TimetableEntry e : entries) bySlot.put(e.getSlot(), e);

        String fmt = "|%-" + CELL + "s";
        StringBuilder line = new StringBuilder("+-----");
        for (int p = 1; p <= Slot.PERIODS_PER_DAY; p++) line.append("+").append("-".repeat(CELL));
        line.append("+");

        System.out.println(title);
        System.out.println(line);
        System.out.print("| Day ");
        for (int p = 1; p <= Slot.PERIODS_PER_DAY; p++) {
            System.out.printf(fmt, " P" + p + " " + new Slot(Day.MON, p).getStartTime());
        }
        System.out.println("|");
        System.out.println(line);
        for (Day d : Day.values()) {
            System.out.printf("| %-4s", d);
            for (int p = 1; p <= Slot.PERIODS_PER_DAY; p++) {
                TimetableEntry e = bySlot.get(new Slot(d, p));
                System.out.printf(fmt, " " + (e == null ? "-" : cell.apply(e)));
            }
            System.out.println("|");
        }
        System.out.println(line);
        System.out.println(bySlot.size() + " class(es) this week.");
    }

    // ---------- Listing ----------

    private void listAll() {
        System.out.println("Subjects:");   manager.getSubjects().forEach(x -> System.out.println("  " + x));
        System.out.println("Teachers:");   manager.getTeachers().forEach(x -> System.out.println("  " + x));
        System.out.println("Batches:");    manager.getBatches().forEach(x -> System.out.println("  " + x));
        System.out.println("Classrooms:"); manager.getRooms().forEach(x -> System.out.println("  " + x));
        System.out.println("Classes:");
        printEntries(manager.getEntries());
    }

    private void printSlots(List<Slot> slots) {
        if (slots.isEmpty()) { System.out.println("No free slots."); return; }
        System.out.println(slots.size() + " of " + (Day.values().length * Slot.PERIODS_PER_DAY) + " slots free:");
        slots.forEach(s -> System.out.println("  " + s));
    }

    private void printEntries(List<TimetableEntry> list) {
        if (list.isEmpty()) { System.out.println("  No classes found."); return; }
        list.forEach(e -> System.out.println("  #" + e.getId() + "  " + e));
    }

    // ---------- Input helpers ----------

    private String prompt(String label) {
        System.out.print(label + ": ");
        if (!sc.hasNextLine()) System.exit(0);
        return sc.nextLine().trim();
    }

    private Integer promptPositiveInt(String label) {
        String in = prompt(label);
        try {
            int n = Integer.parseInt(in);
            if (n > 0) return n;
            System.out.println("Must be more than 0.");
        } catch (NumberFormatException e) {
            System.out.println("'" + in + "' is not a number.");
        }
        return null;
    }

    /** Asks for comma-separated subject codes; null (after a message) if none or unknown. */
    private List<String> promptCodes() {
        List<String> codes = new ArrayList<>();
        Arrays.stream(prompt("Subject codes (comma separated)").split(","))
                .map(String::trim).map(String::toUpperCase)
                .filter(c -> !c.isEmpty() && !codes.contains(c)).forEach(codes::add);
        if (codes.isEmpty()) { System.out.println("Give at least one subject."); return null; }
        String error = manager.checkSubjectCodes(codes);
        if (error != null) { System.out.println(error); return null; }
        return codes;
    }

    private Slot promptSlot() {
        String dayIn = prompt("Day (MON-FRI)").toUpperCase();
        Day day;
        try {
            day = Day.valueOf(dayIn);
        } catch (IllegalArgumentException e) {
            System.out.println("Invalid day '" + dayIn + "'.");
            return null;
        }
        Integer period = promptPositiveInt("Period (1-" + Slot.PERIODS_PER_DAY + ")");
        if (period == null) return null;
        try {
            return new Slot(day, period);
        } catch (IllegalArgumentException e) {
            System.out.println(e.getMessage());
            return null;
        }
    }
}
