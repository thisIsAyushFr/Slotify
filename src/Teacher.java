import java.util.ArrayList;
import java.util.List;

public class Teacher {
    private final String id;
    private final String name;
    private final List<String> subjectCodes;

    public Teacher(String id, String name, List<String> subjectCodes) {
        this.id = id;
        this.name = name;
        this.subjectCodes = new ArrayList<>(subjectCodes);
    }

    public String getId() { return id; }
    public String getName() { return name; }
    public List<String> getSubjectCodes() { return subjectCodes; }

    @Override
    public String toString() {
        return id + " - " + name + " " + subjectCodes;
    }
}
