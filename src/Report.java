import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** Builds plain-text weekly timetable reports for a batch, teacher, subject or room. */
public final class Report {
    public static final List<String> KINDS = List.of("batch", "teacher", "subject", "room");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private Report() {}

    /** Report for one id of the given kind, or for every one of that kind when id is null. */
    public static String weekly(TimetableManager m, String kind, String id) {
        List<String> ids = id != null ? List.of(id) : allIds(m, kind);
        StringBuilder sb = new StringBuilder();
        sb.append("SLOTIFY - WEEKLY TIMETABLE REPORT\n");
        sb.append("Generated ").append(LocalDateTime.now().format(STAMP))
          .append("   Classes scheduled in total: ").append(m.getEntries().size()).append('\n');
        if (ids.isEmpty()) sb.append("\nNothing to report yet.\n");
        for (String x : ids) section(sb, m, kind, x);
        return sb.toString();
    }

    private static void section(StringBuilder sb, TimetableManager m, String kind, String id) {
        List<TimetableEntry> list = entries(m, kind, id);

        // One cell per slot; a subject can have several batches in the same slot.
        Map<Slot, String> cells = new HashMap<>();
        for (TimetableEntry e : list) cells.merge(e.getSlot(), label(kind, e), (a, b) -> a + ", " + b);
        int width = "P1 09:00".length();
        for (String c : cells.values()) width = Math.max(width, c.length());

        List<String> rows = new ArrayList<>();
        StringBuilder head = new StringBuilder("Day");
        for (int p = 1; p <= Slot.PERIODS_PER_DAY; p++) {
            head.append(" | ").append(pad("P" + p + " " + new Slot(Day.MON, p).getStartTime(), width));
        }
        rows.add(head.toString().stripTrailing());
        rows.add("-".repeat(head.length()));
        for (Day d : Day.values()) {
            StringBuilder row = new StringBuilder(pad(d.name(), 3));
            for (int p = 1; p <= Slot.PERIODS_PER_DAY; p++) {
                row.append(" | ").append(pad(cells.getOrDefault(new Slot(d, p), "-"), width));
            }
            rows.add(row.toString().stripTrailing());
        }

        sb.append('\n').append("=".repeat(head.length())).append('\n');
        sb.append(title(m, kind, id)).append("\n\n");
        for (String r : rows) sb.append(r).append('\n');

        int total = Day.values().length * Slot.PERIODS_PER_DAY;
        sb.append("\nClasses this week: ").append(list.size())
          .append("   Busy periods: ").append(cells.size()).append(" of ").append(total)
          .append(" (").append(total - cells.size()).append(" free)\n");
        sb.append("Per day: ").append(Arrays.stream(Day.values())
                .map(d -> d + " " + list.stream().filter(e -> e.getSlot().getDay() == d).count())
                .collect(Collectors.joining(", "))).append('\n');

        boolean bySubject = !kind.equals("subject");
        Map<String, Long> counts = list.stream().collect(Collectors.groupingBy(
                e -> bySubject ? e.getSubject().getCode() : e.getTeacher().getId(),
                TreeMap::new, Collectors.counting()));
        if (!counts.isEmpty()) {
            sb.append(bySubject ? "By subject: " : "By teacher: ").append(counts.entrySet().stream()
                    .map(en -> en.getKey() + " " + en.getValue())
                    .collect(Collectors.joining(", "))).append('\n');
        }
    }

    private static List<String> allIds(TimetableManager m, String kind) {
        return switch (kind) {
            case "batch" -> m.getBatches().stream().map(Batch::getId).toList();
            case "teacher" -> m.getTeachers().stream().map(Teacher::getId).toList();
            case "subject" -> m.getSubjects().stream().map(Subject::getCode).toList();
            case "room" -> m.getRooms().stream().map(Classroom::getId).toList();
            default -> throw new IllegalArgumentException("Unknown report kind: " + kind);
        };
    }

    private static List<TimetableEntry> entries(TimetableManager m, String kind, String id) {
        return switch (kind) {
            case "batch" -> m.searchByBatch(id);
            case "teacher" -> m.searchByTeacher(id);
            case "subject" -> m.searchBySubject(id);
            default -> m.searchByRoom(id);
        };
    }

    private static String title(TimetableManager m, String kind, String id) {
        return switch (kind) {
            case "batch" -> {
                Batch b = m.getBatch(id);
                yield "Batch " + id + " - " + b.getName() + " (" + b.getSize() + " students)";
            }
            case "teacher" -> {
                Teacher t = m.getTeacher(id);
                yield "Teacher " + id + " - " + t.getName() + " (teaches " + String.join(", ", t.getSubjectCodes()) + ")";
            }
            case "subject" -> "Subject " + id + " - " + m.getSubject(id).getName();
            default -> "Room " + id + " (" + m.getRoom(id).getCapacity() + " seats)";
        };
    }

    /** What a cell shows: the details not already given by the report's title. */
    private static String label(String kind, TimetableEntry e) {
        String s = e.getSubject().getCode(), t = e.getTeacher().getId();
        String b = e.getBatch().getId(), r = e.getRoom().getId();
        return switch (kind) {
            case "batch" -> s + " " + t + " " + r;
            case "teacher" -> s + " " + b + " " + r;
            case "subject" -> b + " " + t + " " + r;
            default -> s + " " + b + " " + t;
        };
    }

    private static String pad(String s, int width) {
        return String.format("%-" + width + "s", s);
    }
}
