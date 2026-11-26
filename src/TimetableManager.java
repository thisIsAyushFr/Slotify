import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * In-memory timetable: holds all data and the scheduling rules.
 * The web server saves changes to the database, then mirrors them here.
 */
public class TimetableManager {
    private final HashMap<String, Teacher> teachers = new LinkedHashMap<>();
    private final HashMap<String, Subject> subjects = new LinkedHashMap<>();
    private final HashMap<String, Batch> batches = new LinkedHashMap<>();
    private final HashMap<String, Classroom> rooms = new LinkedHashMap<>();
    private final ArrayList<TimetableEntry> entries = new ArrayList<>();
    private final ArrayList<Conflict> conflicts = new ArrayList<>();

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

    /** Returns an error message if any listed subject code doesn't exist, else null. */
    public String checkSubjectCodes(List<String> codes) {
        for (String c : codes) {
            if (!subjects.containsKey(c)) return "Unknown subject code: " + c;
        }
        return null;
    }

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

    /** Full check for a new entry: validation rules, then clashes. Null means OK. */
    public String checkEntry(TimetableEntry e) {
        String error = validate(e);
        return error != null ? error : hasConflict(e);
    }

    /** Adds an entry that has already been checked (and saved). */
    public void putEntry(TimetableEntry e) {
        entries.add(e);
    }

    // ---------- Recorded clashes ----------

    public void addConflict(Conflict c) { conflicts.add(c); }
    public List<Conflict> getConflicts() { return conflicts; }

    public List<Conflict> getConflictsForTeacher(String teacherId) {
        return conflicts.stream().filter(c -> c.getTeacher().getId().equals(teacherId)).collect(Collectors.toList());
    }

    /** Removes every recorded clash; returns how many there were. */
    public int clearConflicts() {
        int n = conflicts.size();
        conflicts.clear();
        return n;
    }

    public boolean removeEntry(int id) {
        return entries.removeIf(e -> e.getId() == id);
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

    // ---------- Member 3: search ----------

    /** Sorts entries by day, then period. */
    private static final Comparator<TimetableEntry> BY_SLOT =
            Comparator.comparing((TimetableEntry e) -> e.getSlot().getDay())
                      .thenComparingInt(e -> e.getSlot().getPeriod());

    public List<TimetableEntry> searchByTeacher(String teacherId) {
        return search(e -> e.getTeacher().getId().equals(teacherId));
    }

    public List<TimetableEntry> searchBySubject(String subjectCode) {
        return search(e -> e.getSubject().getCode().equals(subjectCode));
    }

    public List<TimetableEntry> searchByBatch(String batchId) {
        return search(e -> e.getBatch().getId().equals(batchId));
    }

    public List<TimetableEntry> searchByRoom(String roomId) {
        return search(e -> e.getRoom().getId().equals(roomId));
    }

    private List<TimetableEntry> search(Predicate<TimetableEntry> filter) {
        return entries.stream().filter(filter).sorted(BY_SLOT).collect(Collectors.toList());
    }
}
