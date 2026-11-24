public class TimetableEntry {
    private int id; // database id, set after saving
    private final Teacher teacher;
    private final Subject subject;
    private final Classroom room;
    private final Batch batch;
    private final Slot slot;

    public TimetableEntry(Teacher teacher, Subject subject, Classroom room, Batch batch, Slot slot) {
        this.teacher = teacher;
        this.subject = subject;
        this.room = room;
        this.batch = batch;
        this.slot = slot;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public Teacher getTeacher() { return teacher; }
    public Subject getSubject() { return subject; }
    public Classroom getRoom() { return room; }
    public Batch getBatch() { return batch; }
    public Slot getSlot() { return slot; }

    @Override
    public String toString() {
        return slot + " | " + subject.getCode() + " | " + teacher.getName()
                + " | " + batch.getId() + " | " + room.getId();
    }
}
