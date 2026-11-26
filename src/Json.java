import java.util.Collection;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Tiny hand-written JSON builder (no library needed). */
public final class Json {
    private Json() {}

    public static String str(String s) {
        if (s == null) return "null";
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        return sb.append('"').toString();
    }

    public static <T> String array(Collection<T> items, Function<T, String> toJson) {
        return items.stream().map(toJson).collect(Collectors.joining(",", "[", "]"));
    }

    private static String strings(List<String> list) {
        return array(list, Json::str);
    }

    public static String error(String msg) {
        return "{\"error\":" + str(msg) + "}";
    }

    public static String subject(Subject s) {
        return "{\"code\":" + str(s.getCode()) + ",\"name\":" + str(s.getName()) + "}";
    }

    public static String teacher(Teacher t) {
        return "{\"id\":" + str(t.getId()) + ",\"name\":" + str(t.getName())
                + ",\"subjects\":" + strings(t.getSubjectCodes()) + "}";
    }

    public static String batch(Batch b) {
        return "{\"id\":" + str(b.getId()) + ",\"name\":" + str(b.getName()) + ",\"size\":" + b.getSize()
                + ",\"subjects\":" + strings(b.getSubjectCodes()) + "}";
    }

    public static String room(Classroom r) {
        return "{\"id\":" + str(r.getId()) + ",\"capacity\":" + r.getCapacity() + "}";
    }

    public static String slot(Slot s) {
        return "{\"day\":" + str(s.getDay().name()) + ",\"period\":" + s.getPeriod()
                + ",\"start\":" + str(s.getStartTime().toString())
                + ",\"end\":" + str(s.getEndTime().toString()) + "}";
    }

    public static String conflict(Conflict c) {
        return "{\"id\":" + c.getId()
                + ",\"teacher\":" + str(c.getTeacher().getId())
                + ",\"teacherName\":" + str(c.getTeacher().getName())
                + ",\"subject\":" + str(c.getSubject().getCode())
                + ",\"room\":" + str(c.getRoom().getId())
                + ",\"batch\":" + str(c.getBatch().getId())
                + ",\"kind\":" + str(c.getKind())
                + ",\"reason\":" + str(c.getReason())
                + ",\"time\":" + str(c.getTime())
                + ",\"slot\":" + slot(c.getSlot()) + "}";
    }

    public static String entry(TimetableEntry e) {
        return "{\"id\":" + e.getId()
                + ",\"teacher\":" + str(e.getTeacher().getId())
                + ",\"teacherName\":" + str(e.getTeacher().getName())
                + ",\"subject\":" + str(e.getSubject().getCode())
                + ",\"subjectName\":" + str(e.getSubject().getName())
                + ",\"room\":" + str(e.getRoom().getId())
                + ",\"batch\":" + str(e.getBatch().getId())
                + ",\"batchName\":" + str(e.getBatch().getName())
                + ",\"slot\":" + slot(e.getSlot()) + "}";
    }
}
