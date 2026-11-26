import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** A class that was blocked because of a teacher, room or batch clash. Kept as a record. */
public class Conflict {
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private int id;
    private final Teacher teacher;
    private final Subject subject;
    private final Classroom room;
    private final Batch batch;
    private final Slot slot;
    private final String kind;    // TEACHER, ROOM or BATCH
    private final String reason;  // e.g. "Clash: teacher T1 already teaching ..."
    private final String time;

    public Conflict(TimetableEntry attempt, String reason) {
        this(0, attempt.getTeacher(), attempt.getSubject(), attempt.getRoom(), attempt.getBatch(),
                attempt.getSlot(), reason, LocalDateTime.now().format(FMT));
    }

    public Conflict(int id, Teacher teacher, Subject subject, Classroom room, Batch batch,
                    Slot slot, String reason, String time) {
        this.id = id;
        this.teacher = teacher;
        this.subject = subject;
        this.room = room;
        this.batch = batch;
        this.slot = slot;
        this.reason = reason;
        this.kind = reason.startsWith("Clash: teacher") ? "TEACHER"
                  : reason.startsWith("Clash: room") ? "ROOM" : "BATCH";
        this.time = time;
    }

    /** True if the message from TimetableManager.checkEntry describes a clash (not a validation error). */
    public static boolean isClash(String error) {
        return error != null && error.startsWith("Clash:");
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }
    public Teacher getTeacher() { return teacher; }
    public Subject getSubject() { return subject; }
    public Classroom getRoom() { return room; }
    public Batch getBatch() { return batch; }
    public Slot getSlot() { return slot; }
    public String getKind() { return kind; }
    public String getReason() { return reason; }
    public String getTime() { return time; }
}
