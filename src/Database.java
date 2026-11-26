import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** SQLite storage for Slotify (file: slotify.db). */
public class Database implements AutoCloseable {
    private final Connection conn;

    public Database(String file) throws SQLException {
        conn = DriverManager.getConnection("jdbc:sqlite:" + file);
        try (Statement st = conn.createStatement()) {
            st.execute("PRAGMA foreign_keys = ON");
        }
    }

    /** Creates tables if missing; starts empty. */
    public void init() throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.execute("""
                CREATE TABLE IF NOT EXISTS subjects (
                    code TEXT PRIMARY KEY,
                    name TEXT NOT NULL)""");
            st.execute("""
                CREATE TABLE IF NOT EXISTS teachers (
                    id   TEXT PRIMARY KEY,
                    name TEXT NOT NULL)""");
            st.execute("""
                CREATE TABLE IF NOT EXISTS teacher_subjects (
                    teacher_id   TEXT NOT NULL REFERENCES teachers(id),
                    subject_code TEXT NOT NULL REFERENCES subjects(code),
                    PRIMARY KEY (teacher_id, subject_code))""");
            st.execute("""
                CREATE TABLE IF NOT EXISTS batches (
                    id   TEXT PRIMARY KEY,
                    name TEXT NOT NULL,
                    size INTEGER NOT NULL)""");
            st.execute("""
                CREATE TABLE IF NOT EXISTS batch_subjects (
                    batch_id     TEXT NOT NULL REFERENCES batches(id),
                    subject_code TEXT NOT NULL REFERENCES subjects(code),
                    PRIMARY KEY (batch_id, subject_code))""");
            st.execute("""
                CREATE TABLE IF NOT EXISTS rooms (
                    id       TEXT PRIMARY KEY,
                    capacity INTEGER NOT NULL)""");
            st.execute("""
                CREATE TABLE IF NOT EXISTS entries (
                    id           INTEGER PRIMARY KEY AUTOINCREMENT,
                    teacher_id   TEXT NOT NULL REFERENCES teachers(id),
                    subject_code TEXT NOT NULL REFERENCES subjects(code),
                    room_id      TEXT NOT NULL REFERENCES rooms(id),
                    batch_id     TEXT NOT NULL REFERENCES batches(id),
                    day          TEXT NOT NULL,
                    period       INTEGER NOT NULL,
                    UNIQUE (teacher_id, day, period),
                    UNIQUE (room_id, day, period),
                    UNIQUE (batch_id, day, period))""");

            st.execute("""
                CREATE TABLE IF NOT EXISTS conflicts (
                    id           INTEGER PRIMARY KEY AUTOINCREMENT,
                    teacher_id   TEXT NOT NULL REFERENCES teachers(id),
                    subject_code TEXT NOT NULL REFERENCES subjects(code),
                    room_id      TEXT NOT NULL REFERENCES rooms(id),
                    batch_id     TEXT NOT NULL REFERENCES batches(id),
                    day          TEXT NOT NULL,
                    period       INTEGER NOT NULL,
                    reason       TEXT NOT NULL,
                    created_at   TEXT NOT NULL)""");

            try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM subjects")) {
                if (rs.next() && rs.getInt(1) == 0) loadDemoData();
            }
        }
    }

    /** Fills an empty database from data/demo.sql (committed to git, unlike slotify.db). */
    private void loadDemoData() throws SQLException {
        java.nio.file.Path file = java.nio.file.Path.of("data", "demo.sql");
        if (!java.nio.file.Files.isRegularFile(file)) return;
        String sql;
        try {
            sql = java.nio.file.Files.readString(file);
        } catch (java.io.IOException e) {
            System.err.println("Could not read " + file + ": " + e.getMessage());
            return;
        }
        System.out.println("Empty database: loading demo data from " + file);
        boolean auto = conn.getAutoCommit();
        conn.setAutoCommit(false);
        try (Statement st = conn.createStatement()) {
            for (String line : sql.split("\\R")) {
                String s = line.trim();
                if (!s.isEmpty() && !s.startsWith("--")) st.execute(s);
            }
            conn.commit();
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(auto);
        }
    }

    /** Reads every table into the manager. */
    public void loadInto(TimetableManager m) throws SQLException {
        try (Statement st = conn.createStatement()) {
            try (ResultSet rs = st.executeQuery("SELECT code, name FROM subjects ORDER BY code")) {
                while (rs.next()) m.addSubject(new Subject(rs.getString(1), rs.getString(2)));
            }

            Map<String, List<String>> teacherSubjects = subjectLinks(st, "teacher_subjects", "teacher_id");
            try (ResultSet rs = st.executeQuery("SELECT id, name FROM teachers ORDER BY id")) {
                while (rs.next()) {
                    String id = rs.getString(1);
                    m.addTeacher(new Teacher(id, rs.getString(2), teacherSubjects.getOrDefault(id, List.of())));
                }
            }

            Map<String, List<String>> batchSubjects = subjectLinks(st, "batch_subjects", "batch_id");
            try (ResultSet rs = st.executeQuery("SELECT id, name, size FROM batches ORDER BY id")) {
                while (rs.next()) {
                    String id = rs.getString(1);
                    m.addBatch(new Batch(id, rs.getString(2), rs.getInt(3), batchSubjects.getOrDefault(id, List.of())));
                }
            }

            try (ResultSet rs = st.executeQuery("SELECT id, capacity FROM rooms ORDER BY id")) {
                while (rs.next()) m.addRoom(new Classroom(rs.getString(1), rs.getInt(2)));
            }

            try (ResultSet rs = st.executeQuery(
                    "SELECT id, teacher_id, subject_code, room_id, batch_id, day, period FROM entries ORDER BY id")) {
                while (rs.next()) {
                    TimetableEntry e = new TimetableEntry(
                            m.getTeacher(rs.getString(2)), m.getSubject(rs.getString(3)),
                            m.getRoom(rs.getString(4)), m.getBatch(rs.getString(5)),
                            new Slot(Day.valueOf(rs.getString(6)), rs.getInt(7)));
                    e.setId(rs.getInt(1));
                    m.putEntry(e);
                }
            }

            try (ResultSet rs = st.executeQuery(
                    "SELECT id, teacher_id, subject_code, room_id, batch_id, day, period, reason, created_at "
                    + "FROM conflicts ORDER BY id")) {
                while (rs.next()) {
                    m.addConflict(new Conflict(rs.getInt(1),
                            m.getTeacher(rs.getString(2)), m.getSubject(rs.getString(3)),
                            m.getRoom(rs.getString(4)), m.getBatch(rs.getString(5)),
                            new Slot(Day.valueOf(rs.getString(6)), rs.getInt(7)),
                            rs.getString(8), rs.getString(9)));
                }
            }
        }
    }

    private Map<String, List<String>> subjectLinks(Statement st, String table, String ownerCol) throws SQLException {
        Map<String, List<String>> map = new HashMap<>();
        try (ResultSet rs = st.executeQuery("SELECT " + ownerCol + ", subject_code FROM " + table)) {
            while (rs.next()) map.computeIfAbsent(rs.getString(1), k -> new ArrayList<>()).add(rs.getString(2));
        }
        return map;
    }

    // ---------- Writes ----------

    public void insertSubject(Subject s) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO subjects(code, name) VALUES (?, ?)")) {
            ps.setString(1, s.getCode());
            ps.setString(2, s.getName());
            ps.executeUpdate();
        }
    }

    public void insertTeacher(Teacher t) throws SQLException {
        inTransaction(() -> {
            try (PreparedStatement ps = conn.prepareStatement("INSERT INTO teachers(id, name) VALUES (?, ?)")) {
                ps.setString(1, t.getId());
                ps.setString(2, t.getName());
                ps.executeUpdate();
            }
            insertLinks("teacher_subjects", "teacher_id", t.getId(), t.getSubjectCodes());
        });
    }

    public void insertBatch(Batch b) throws SQLException {
        inTransaction(() -> {
            try (PreparedStatement ps = conn.prepareStatement("INSERT INTO batches(id, name, size) VALUES (?, ?, ?)")) {
                ps.setString(1, b.getId());
                ps.setString(2, b.getName());
                ps.setInt(3, b.getSize());
                ps.executeUpdate();
            }
            insertLinks("batch_subjects", "batch_id", b.getId(), b.getSubjectCodes());
        });
    }

    public void insertRoom(Classroom r) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO rooms(id, capacity) VALUES (?, ?)")) {
            ps.setString(1, r.getId());
            ps.setInt(2, r.getCapacity());
            ps.executeUpdate();
        }
    }

    /** Saves the entry and returns its new id. */
    public int insertEntry(TimetableEntry e) throws SQLException {
        String sql = "INSERT INTO entries(teacher_id, subject_code, room_id, batch_id, day, period) VALUES (?,?,?,?,?,?)";
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, e.getTeacher().getId());
            ps.setString(2, e.getSubject().getCode());
            ps.setString(3, e.getRoom().getId());
            ps.setString(4, e.getBatch().getId());
            ps.setString(5, e.getSlot().getDay().name());
            ps.setInt(6, e.getSlot().getPeriod());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getInt(1);
            }
        }
    }

    /** Saves a recorded clash and returns its new id. */
    public int insertConflict(Conflict c) throws SQLException {
        String sql = "INSERT INTO conflicts(teacher_id, subject_code, room_id, batch_id, day, period, reason, created_at) "
                + "VALUES (?,?,?,?,?,?,?,?)";
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, c.getTeacher().getId());
            ps.setString(2, c.getSubject().getCode());
            ps.setString(3, c.getRoom().getId());
            ps.setString(4, c.getBatch().getId());
            ps.setString(5, c.getSlot().getDay().name());
            ps.setInt(6, c.getSlot().getPeriod());
            ps.setString(7, c.getReason());
            ps.setString(8, c.getTime());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getInt(1);
            }
        }
    }

    public void clearConflicts() throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.executeUpdate("DELETE FROM conflicts");
        }
    }

    public boolean deleteEntry(int id) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM entries WHERE id = ?")) {
            ps.setInt(1, id);
            return ps.executeUpdate() > 0;
        }
    }

    private void insertLinks(String table, String ownerCol, String ownerId, List<String> codes) throws SQLException {
        String sql = "INSERT INTO " + table + "(" + ownerCol + ", subject_code) VALUES (?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (String code : codes) {
                ps.setString(1, ownerId);
                ps.setString(2, code);
                ps.executeUpdate();
            }
        }
    }

    private interface SqlWork { void run() throws SQLException; }

    private void inTransaction(SqlWork work) throws SQLException {
        conn.setAutoCommit(false);
        try {
            work.run();
            conn.commit();
        } catch (SQLException ex) {
            conn.rollback();
            throw ex;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    @Override
    public void close() throws SQLException {
        conn.close();
    }
}
