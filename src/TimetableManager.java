import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

public class TimetableManager {
    private final HashMap<String, Teacher> teachers = new LinkedHashMap<>();
    private final HashMap<String, Subject> subjects = new LinkedHashMap<>();
    private final HashMap<String, Batch> batches = new LinkedHashMap<>();
    private final HashMap<String, Classroom> rooms = new LinkedHashMap<>();
    private final ArrayList<TimetableEntry> entries = new ArrayList<>();

    // ---------- Member 1: storage ----------

    public void addTeacher(Teacher t) { teachers.put(t.getId(), t); }
    public void addSubject(Subject s) { subjects.put(s.getCode(), s); }
    public void addBatch(Batch b) { batches.put(b.getId(), b); }
    public void addRoom(Classroom r) { rooms.put(r.getId(), r); }

    public Teacher getTeacher(String id) { return teachers.get(id); }
    public Subject getSubject(String code) { return subjects.get(code); }
    public Batch getBatch(String id) { return batches.get(id); }
    public Classroom getRoom(String id) { return rooms.get(id); }

    public Collection<Teacher> getTeachers() { return teachers.values(); }
    public Collection<Subject> getSubjects() { return subjects.values(); }
    public Collection<Batch> getBatches() { return batches.values(); }
    public Collection<Classroom> getRooms() { return rooms.values(); }

    public List<TimetableEntry> getEntries() { return entries; }

    // ---------- Member 2: clash detection & free slots ----------

    /** Returns null if no clash, otherwise the reason. */
    public String hasConflict(TimetableEntry e) {
        Slot slot = e.getSlot();
        String when = slot.getDay() + " P" + slot.getPeriod();
        for (TimetableEntry x : entries) {
            if (!x.getSlot().equals(slot)) continue;
            if (x.getTeacher().getId().equals(e.getTeacher().getId())) {
                return "Clash: teacher " + e.getTeacher().getId() + " already teaching "
                        + x.getSubject().getCode() + " to " + x.getBatch().getId() + " on " + when;
            }
            if (x.getRoom().getId().equals(e.getRoom().getId())) {
                return "Clash: room " + e.getRoom().getId() + " already booked by "
                        + x.getBatch().getId() + " on " + when;
            }
            if (x.getBatch().getId().equals(e.getBatch().getId())) {
                return "Clash: batch " + e.getBatch().getId() + " already has "
                        + x.getSubject().getCode() + " on " + when;
            }
        }
        return null;
    }

    public boolean addEntry(TimetableEntry e) {
        String error = validate(e);
        if (error == null) error = hasConflict(e);
        if (error != null) {
            System.out.println("Rejected. " + error);
            return false;
        }
        entries.add(e);
        System.out.println("Entry added: " + e);
        return true;
    }

    /** Checks the entry makes sense on its own (ignores other entries). */
    private String validate(TimetableEntry e) {
        String code = e.getSubject().getCode();
        if (!e.getTeacher().getSubjectCodes().contains(code)) {
            return "Teacher " + e.getTeacher().getId() + " doesn't teach " + code + ".";
        }
        if (!e.getBatch().getSubjectCodes().contains(code)) {
            return "Batch " + e.getBatch().getId() + " doesn't take " + code + ".";
        }
        if (e.getRoom().getCapacity() < e.getBatch().getSize()) {
            return "Room " + e.getRoom().getId() + " (capacity " + e.getRoom().getCapacity()
                    + ") is too small for batch " + e.getBatch().getId()
                    + " (" + e.getBatch().getSize() + " students).";
        }
        return null;
    }

    public List<Slot> getFreeSlotsForTeacher(String teacherId) {
        return freeSlots(x -> x.getTeacher().getId().equals(teacherId));
    }

    public List<Slot> getFreeSlotsForRoom(String roomId) {
        return freeSlots(x -> x.getRoom().getId().equals(roomId));
    }

    /** All week slots minus those used by entries matching the filter. */
    private List<Slot> freeSlots(Predicate<TimetableEntry> filter) {
        Set<Slot> used = entries.stream()
                .filter(filter)
                .map(TimetableEntry::getSlot)
                .collect(Collectors.toSet());
        return Slot.allSlots().stream()
                .filter(s -> !used.contains(s))
                .collect(Collectors.toList());
    }

    // ---------- Member 3: search & reports ----------

    /** Sorts entries by day, then period. */
    private static final Comparator<TimetableEntry> BY_SLOT =
            Comparator.comparing((TimetableEntry e) -> e.getSlot().getDay())
                      .thenComparingInt(e -> e.getSlot().getPeriod());

    private static final int CELL_WIDTH = 14;

    public List<TimetableEntry> searchByTeacher(String teacherId) {
        return entries.stream()
                .filter(e -> e.getTeacher().getId().equals(teacherId))
                .sorted(BY_SLOT)
                .collect(Collectors.toList());
    }

    public List<TimetableEntry> searchBySubject(String subjectCode) {
        return entries.stream()
                .filter(e -> e.getSubject().getCode().equals(subjectCode))
                .sorted(BY_SLOT)
                .collect(Collectors.toList());
    }

    public void printWeeklyGridForTeacher(String teacherId) {
        Teacher t = teachers.get(teacherId);
        printGrid("Weekly timetable: " + t.getId() + " - " + t.getName() + "  (SUBJ/BATCH/ROOM)",
                e -> e.getTeacher().getId().equals(teacherId),
                e -> e.getSubject().getCode() + "/" + e.getBatch().getId() + "/" + e.getRoom().getId());
    }

    public void printWeeklyGridForBatch(String batchId) {
        Batch b = batches.get(batchId);
        printGrid("Weekly timetable: " + b.getId() + " - " + b.getName() + "  (SUBJ/TEACHER/ROOM)",
                e -> e.getBatch().getId().equals(batchId),
                e -> e.getSubject().getCode() + "/" + e.getTeacher().getId() + "/" + e.getRoom().getId());
    }

    /** Prints a day-by-period grid of the entries matching the filter. */
    private void printGrid(String title, Predicate<TimetableEntry> filter,
                           Function<TimetableEntry, String> cell) {
        Map<Slot, TimetableEntry> bySlot = new HashMap<>();
        entries.stream().filter(filter).forEach(e -> bySlot.put(e.getSlot(), e));

        String fmt = "%-" + CELL_WIDTH + "s";
        StringBuilder line = new StringBuilder("+-----");
        for (int p = 1; p <= Slot.PERIODS_PER_DAY; p++) line.append("+").append("-".repeat(CELL_WIDTH));
        line.append("+");

        System.out.println(title);
        System.out.println(line);
        System.out.print("| Day ");
        for (int p = 1; p <= Slot.PERIODS_PER_DAY; p++) {
            Slot s = new Slot(Day.MON, p);
            System.out.printf("|" + fmt, " P" + p + " " + s.getStartTime());
        }
        System.out.println("|");
        System.out.println(line);

        for (Day d : Day.values()) {
            System.out.printf("| %-4s", d);
            for (int p = 1; p <= Slot.PERIODS_PER_DAY; p++) {
                TimetableEntry e = bySlot.get(new Slot(d, p));
                System.out.printf("|" + fmt, " " + (e == null ? "-" : cell.apply(e)));
            }
            System.out.println("|");
        }
        System.out.println(line);
        System.out.println(bySlot.size() + " class(es) this week.");
    }
}
