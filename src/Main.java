import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Scanner;

public class Main {
    private static final Scanner sc = new Scanner(System.in);
    private static final TimetableManager manager = new TimetableManager();

    public static void main(String[] args) {
        seedData();
        System.out.println("=== Slotify: Timetable Manager ===");

        while (true) {
            printMenu();
            String choice = prompt("Choose");
            System.out.println();
            switch (choice) {
                case "1" -> addTeacher();
                case "2" -> addSubject();
                case "3" -> addBatch();
                case "4" -> addClassroom();
                case "5" -> addEntry();
                case "6" -> freeSlotsForTeacher();
                case "7" -> freeSlotsForRoom();
                case "8" -> searchByTeacher();
                case "9" -> searchBySubject();
                case "10" -> gridForTeacher();
                case "11" -> gridForBatch();
                case "12" -> listAll();
                case "0" -> {
                    System.out.println("Bye!");
                    return;
                }
                default -> System.out.println("Invalid choice.");
            }
            System.out.println();
        }
    }

    private static void printMenu() {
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
                 0. Exit
                ----------------------------------------""");
    }

    // ---------- Seed data ----------

    private static void seedData() {
        manager.addSubject(new Subject("JAVA", "Java Programming"));
        manager.addSubject(new Subject("DBMS", "Database Systems"));
        manager.addSubject(new Subject("MATH", "Discrete Mathematics"));

        manager.addTeacher(new Teacher("T1", "Sharma", List.of("JAVA")));
        manager.addTeacher(new Teacher("T2", "Verma", List.of("DBMS")));
        manager.addTeacher(new Teacher("T3", "Gupta", List.of("MATH", "JAVA")));

        manager.addBatch(new Batch("B1", "CSE-A", 60, List.of("JAVA", "DBMS", "MATH")));
        manager.addBatch(new Batch("B2", "CSE-B", 55, List.of("JAVA", "MATH")));

        manager.addRoom(new Classroom("R101", 60));
        manager.addRoom(new Classroom("R102", 60));
        manager.addRoom(new Classroom("LAB1", 30));

        System.out.println("Loading sample timetable...");
        seedEntry("T1", "JAVA", "R101", "B1", Day.MON, 1);
        seedEntry("T2", "DBMS", "R102", "B1", Day.MON, 2);
        seedEntry("T3", "MATH", "R101", "B2", Day.TUE, 1);
        seedEntry("T1", "JAVA", "R102", "B2", Day.WED, 3);
        System.out.println();
    }

    private static void seedEntry(String t, String s, String r, String b, Day d, int p) {
        manager.addEntry(new TimetableEntry(manager.getTeacher(t), manager.getSubject(s),
                manager.getRoom(r), manager.getBatch(b), new Slot(d, p)));
    }

    // ---------- Menu actions ----------

    private static void addTeacher() {
        String id = prompt("Teacher id");
        if (manager.getTeacher(id) != null) { System.out.println("Teacher " + id + " already exists."); return; }
        String name = prompt("Name");
        List<String> codes = promptList("Subject codes (comma separated)");
        manager.addTeacher(new Teacher(id, name, codes));
        System.out.println("Teacher added.");
    }

    private static void addSubject() {
        String code = prompt("Subject code").toUpperCase();
        if (manager.getSubject(code) != null) { System.out.println("Subject " + code + " already exists."); return; }
        String name = prompt("Name");
        manager.addSubject(new Subject(code, name));
        System.out.println("Subject added.");
    }

    private static void addBatch() {
        String id = prompt("Batch id");
        if (manager.getBatch(id) != null) { System.out.println("Batch " + id + " already exists."); return; }
        String name = prompt("Name");
        Integer size = promptInt("Number of students");
        if (size == null) return;
        List<String> codes = promptList("Subject codes (comma separated)");
        manager.addBatch(new Batch(id, name, size, codes));
        System.out.println("Batch added.");
    }

    private static void addClassroom() {
        String id = prompt("Room id");
        if (manager.getRoom(id) != null) { System.out.println("Room " + id + " already exists."); return; }
        Integer cap = promptInt("Capacity");
        if (cap == null) return;
        manager.addRoom(new Classroom(id, cap));
        System.out.println("Classroom added.");
    }

    private static void addEntry() {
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
        manager.addEntry(new TimetableEntry(t, s, r, b, slot));
    }

    private static void freeSlotsForTeacher() {
        String id = prompt("Teacher id");
        if (manager.getTeacher(id) == null) { System.out.println("Teacher not found."); return; }
        printSlots(manager.getFreeSlotsForTeacher(id));
    }

    private static void freeSlotsForRoom() {
        String id = prompt("Room id");
        if (manager.getRoom(id) == null) { System.out.println("Room not found."); return; }
        printSlots(manager.getFreeSlotsForRoom(id));
    }

    private static void searchByTeacher() {
        String id = prompt("Teacher id");
        if (manager.getTeacher(id) == null) { System.out.println("Teacher not found."); return; }
        printEntries(manager.searchByTeacher(id));
    }

    private static void searchBySubject() {
        String code = prompt("Subject code").toUpperCase();
        if (manager.getSubject(code) == null) { System.out.println("Subject not found."); return; }
        printEntries(manager.searchBySubject(code));
    }

    private static void gridForTeacher() {
        String id = prompt("Teacher id");
        if (manager.getTeacher(id) == null) { System.out.println("Teacher not found."); return; }
        manager.printWeeklyGridForTeacher(id);
    }

    private static void gridForBatch() {
        String id = prompt("Batch id");
        if (manager.getBatch(id) == null) { System.out.println("Batch not found."); return; }
        manager.printWeeklyGridForBatch(id);
    }

    private static void listAll() {
        System.out.println("Subjects:");   manager.getSubjects().forEach(x -> System.out.println("  " + x));
        System.out.println("Teachers:");   manager.getTeachers().forEach(x -> System.out.println("  " + x));
        System.out.println("Batches:");    manager.getBatches().forEach(x -> System.out.println("  " + x));
        System.out.println("Classrooms:"); manager.getRooms().forEach(x -> System.out.println("  " + x));
        System.out.println("Entries:");
        printEntries(manager.getEntries());
    }

    // ---------- Output helpers ----------

    private static void printSlots(List<Slot> slots) {
        if (slots.isEmpty()) { System.out.println("No free slots found."); return; }
        System.out.println(slots.size() + " free slot(s):");
        slots.forEach(s -> System.out.println("  " + s));
    }

    private static void printEntries(List<TimetableEntry> list) {
        if (list.isEmpty()) { System.out.println("  No entries found."); return; }
        list.forEach(e -> System.out.println("  " + e));
    }

    // ---------- Input helpers ----------

    private static String prompt(String label) {
        System.out.print(label + ": ");
        if (!sc.hasNextLine()) System.exit(0);
        return sc.nextLine().trim();
    }

    private static Integer promptInt(String label) {
        String in = prompt(label);
        try {
            return Integer.parseInt(in);
        } catch (NumberFormatException e) {
            System.out.println("'" + in + "' is not a number.");
            return null;
        }
    }

    private static List<String> promptList(String label) {
        List<String> out = new ArrayList<>();
        Arrays.stream(prompt(label).split(","))
                .map(String::trim).filter(x -> !x.isEmpty())
                .map(String::toUpperCase).forEach(out::add);
        return out;
    }

    private static Slot promptSlot() {
        String dayIn = prompt("Day (MON-FRI)").toUpperCase();
        Day day;
        try {
            day = Day.valueOf(dayIn);
        } catch (IllegalArgumentException e) {
            System.out.println("Invalid day '" + dayIn + "'.");
            return null;
        }
        Integer period = promptInt("Period (1-" + Slot.PERIODS_PER_DAY + ")");
        if (period == null) return null;
        try {
            return new Slot(day, period);
        } catch (IllegalArgumentException e) {
            System.out.println(e.getMessage());
            return null;
        }
    }
}
