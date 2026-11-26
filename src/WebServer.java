import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** HTTP server: serves the web/ folder and a small JSON API. */
public class WebServer {
    private final TimetableManager manager;
    private final Database db;
    private final Path webRoot;

    public WebServer(TimetableManager manager, Database db, Path webRoot) {
        this.manager = manager;
        this.db = db;
        this.webRoot = webRoot.toAbsolutePath().normalize();
    }

    public void start(int port) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/api/", this::handleApi);
        server.createContext("/", this::handleStatic);
        server.start(); // default executor: one request at a time
    }

    /** Thrown for bad user input; becomes a 400 response. */
    private static class BadRequest extends Exception {
        BadRequest(String msg) { super(msg); }
    }

    // ---------- API ----------

    private void handleApi(HttpExchange ex) throws IOException {
        String method = ex.getRequestMethod();
        String path = ex.getRequestURI().getPath();
        try {
            Map<String, String> q = parseForm(ex.getRequestURI().getRawQuery());
            String route = method + " " + path;
            synchronized (manager) {
                switch (route) {
                    case "GET /api/data" -> send(ex, 200, allData());
                    case "POST /api/subjects" -> send(ex, 201, addSubject(body(ex)));
                    case "POST /api/teachers" -> send(ex, 201, addTeacher(body(ex)));
                    case "POST /api/batches" -> send(ex, 201, addBatch(body(ex)));
                    case "POST /api/rooms" -> send(ex, 201, addRoom(body(ex)));
                    case "POST /api/entries" -> send(ex, 201, addEntry(body(ex)));
                    case "DELETE /api/entries" -> send(ex, 200, deleteEntry(q));
                    case "GET /api/conflicts" -> send(ex, 200, Json.array(manager.getConflicts(), Json::conflict));
                    case "DELETE /api/conflicts" -> send(ex, 200, clearConflicts());
                    case "GET /api/free" -> send(ex, 200, freeSlots(q));
                    case "GET /api/search" -> send(ex, 200, search(q));
                    case "GET /api/report" -> sendReport(ex, q);
                    default -> send(ex, 404, Json.error("No such endpoint: " + route));
                }
            }
        } catch (BadRequest e) {
            send(ex, 400, Json.error(e.getMessage()));
        } catch (SQLException e) {
            System.err.println("Database error: " + e.getMessage());
            send(ex, 500, Json.error("Database error: " + e.getMessage()));
        } catch (RuntimeException e) {
            e.printStackTrace();
            send(ex, 500, Json.error("Server error: " + e));
        }
    }

    private String allData() {
        return "{\"subjects\":" + Json.array(manager.getSubjects(), Json::subject)
                + ",\"teachers\":" + Json.array(manager.getTeachers(), Json::teacher)
                + ",\"batches\":" + Json.array(manager.getBatches(), Json::batch)
                + ",\"rooms\":" + Json.array(manager.getRooms(), Json::room)
                + ",\"entries\":" + Json.array(manager.getEntries(), Json::entry)
                + ",\"conflicts\":" + Json.array(manager.getConflicts(), Json::conflict)
                + ",\"periods\":" + Slot.PERIODS_PER_DAY
                + ",\"days\":" + Json.array(Arrays.asList(Day.values()), d -> Json.str(d.name()))
                + "}";
    }

    private String addSubject(Map<String, String> f) throws BadRequest, SQLException {
        String code = required(f, "code").toUpperCase();
        String name = required(f, "name");
        if (manager.getSubject(code) != null) throw new BadRequest("Subject " + code + " already exists.");
        Subject s = new Subject(code, name);
        db.insertSubject(s);
        manager.addSubject(s);
        return Json.subject(s);
    }

    private String addTeacher(Map<String, String> f) throws BadRequest, SQLException {
        String id = required(f, "id");
        String name = required(f, "name");
        List<String> codes = subjectList(f);
        if (manager.getTeacher(id) != null) throw new BadRequest("Teacher " + id + " already exists.");
        Teacher t = new Teacher(id, name, codes);
        db.insertTeacher(t);
        manager.addTeacher(t);
        return Json.teacher(t);
    }

    private String addBatch(Map<String, String> f) throws BadRequest, SQLException {
        String id = required(f, "id");
        String name = required(f, "name");
        int size = positiveInt(f, "size");
        List<String> codes = subjectList(f);
        if (manager.getBatch(id) != null) throw new BadRequest("Batch " + id + " already exists.");
        Batch b = new Batch(id, name, size, codes);
        db.insertBatch(b);
        manager.addBatch(b);
        return Json.batch(b);
    }

    private String addRoom(Map<String, String> f) throws BadRequest, SQLException {
        String id = required(f, "id");
        int capacity = positiveInt(f, "capacity");
        if (manager.getRoom(id) != null) throw new BadRequest("Room " + id + " already exists.");
        Classroom r = new Classroom(id, capacity);
        db.insertRoom(r);
        manager.addRoom(r);
        return Json.room(r);
    }

    private String addEntry(Map<String, String> f) throws BadRequest, SQLException {
        Teacher t = manager.getTeacher(required(f, "teacher"));
        if (t == null) throw new BadRequest("Teacher not found.");
        Subject s = manager.getSubject(required(f, "subject").toUpperCase());
        if (s == null) throw new BadRequest("Subject not found.");
        Classroom r = manager.getRoom(required(f, "room"));
        if (r == null) throw new BadRequest("Room not found.");
        Batch b = manager.getBatch(required(f, "batch"));
        if (b == null) throw new BadRequest("Batch not found.");
        TimetableEntry e = new TimetableEntry(t, s, r, b, slotFrom(f));

        String error = manager.checkEntry(e);
        if (error != null) {
            if (Conflict.isClash(error)) {            // keep a record of every blocked clash
                Conflict c = new Conflict(e, error);
                c.setId(db.insertConflict(c));
                manager.addConflict(c);
            }
            throw new BadRequest(error);
        }
        e.setId(db.insertEntry(e));
        manager.putEntry(e);
        return Json.entry(e);
    }

    private String deleteEntry(Map<String, String> q) throws BadRequest, SQLException {
        int id;
        try {
            id = Integer.parseInt(required(q, "id"));
        } catch (NumberFormatException e) {
            throw new BadRequest("id must be a number.");
        }
        if (!manager.removeEntry(id)) throw new BadRequest("No class with id " + id + ".");
        db.deleteEntry(id);
        return "{\"deleted\":" + id + "}";
    }

    private String clearConflicts() throws SQLException {
        db.clearConflicts();
        return "{\"cleared\":" + manager.clearConflicts() + "}";
    }

    private String freeSlots(Map<String, String> q) throws BadRequest {
        List<Slot> slots;
        if (q.containsKey("teacher")) {
            if (manager.getTeacher(q.get("teacher")) == null) throw new BadRequest("Teacher not found.");
            slots = manager.getFreeSlotsForTeacher(q.get("teacher"));
        } else if (q.containsKey("room")) {
            if (manager.getRoom(q.get("room")) == null) throw new BadRequest("Room not found.");
            slots = manager.getFreeSlotsForRoom(q.get("room"));
        } else {
            throw new BadRequest("Give ?teacher=ID or ?room=ID.");
        }
        return Json.array(slots, Json::slot);
    }

    private String search(Map<String, String> q) throws BadRequest {
        List<TimetableEntry> found;
        if (q.containsKey("teacher")) {
            if (manager.getTeacher(q.get("teacher")) == null) throw new BadRequest("Teacher not found.");
            found = manager.searchByTeacher(q.get("teacher"));
        } else if (q.containsKey("subject")) {
            String code = q.get("subject").toUpperCase();
            if (manager.getSubject(code) == null) throw new BadRequest("Subject not found.");
            found = manager.searchBySubject(code);
        } else if (q.containsKey("batch")) {
            if (manager.getBatch(q.get("batch")) == null) throw new BadRequest("Batch not found.");
            found = manager.searchByBatch(q.get("batch"));
        } else {
            throw new BadRequest("Give ?teacher=, ?subject= or ?batch=.");
        }
        return Json.array(found, Json::entry);
    }

    /** Plain-text weekly report: ?kind=batch|teacher|subject|room&id=X (no id = all). &download=1 saves it as a file. */
    private void sendReport(HttpExchange ex, Map<String, String> q) throws BadRequest, IOException {
        String kind = q.getOrDefault("kind", "batch");
        if (!Report.KINDS.contains(kind)) throw new BadRequest("kind must be batch, teacher, subject or room.");
        String id = q.get("id");
        if (id != null && id.isBlank()) id = null;
        if (id != null && kind.equals("subject")) id = id.toUpperCase();
        boolean known = id == null || switch (kind) {
            case "batch" -> manager.getBatch(id) != null;
            case "teacher" -> manager.getTeacher(id) != null;
            case "subject" -> manager.getSubject(id) != null;
            default -> manager.getRoom(id) != null;
        };
        if (!known) throw new BadRequest("No " + kind + " with id " + id + ".");

        String text = Report.weekly(manager, kind, id);
        if (q.containsKey("download")) {
            String name = "slotify-" + (id == null ? kind + "s" : kind + "-" + id.replaceAll("[^A-Za-z0-9_-]", "_"));
            ex.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"" + name + "-report.txt\"");
        }
        sendBytes(ex, 200, "text/plain; charset=utf-8", text.getBytes(StandardCharsets.UTF_8));
    }

    // ---------- Input helpers ----------

    private static String required(Map<String, String> f, String key) throws BadRequest {
        String v = f.get(key);
        if (v == null || v.isBlank()) throw new BadRequest("Missing field: " + key);
        return v.trim();
    }

    private static int positiveInt(Map<String, String> f, String key) throws BadRequest {
        String v = required(f, key);
        try {
            int n = Integer.parseInt(v);
            if (n <= 0) throw new BadRequest(key + " must be more than 0.");
            return n;
        } catch (NumberFormatException e) {
            throw new BadRequest(key + " must be a number.");
        }
    }

    private List<String> subjectList(Map<String, String> f) throws BadRequest {
        List<String> codes = new ArrayList<>();
        for (String c : f.getOrDefault("subjects", "").split(",")) {
            String code = c.trim().toUpperCase();
            if (!code.isEmpty() && !codes.contains(code)) codes.add(code);
        }
        if (codes.isEmpty()) throw new BadRequest("Pick at least one subject.");
        String error = manager.checkSubjectCodes(codes);
        if (error != null) throw new BadRequest(error);
        return codes;
    }

    private static Slot slotFrom(Map<String, String> f) throws BadRequest {
        Day day;
        try {
            day = Day.valueOf(required(f, "day").toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BadRequest("Day must be one of MON-FRI.");
        }
        int period;
        try {
            period = Integer.parseInt(required(f, "period"));
            return new Slot(day, period);
        } catch (NumberFormatException e) {
            throw new BadRequest("Period must be a number.");
        } catch (IllegalArgumentException e) {
            throw new BadRequest(e.getMessage());
        }
    }

    private static Map<String, String> body(HttpExchange ex) throws IOException {
        String raw = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        return parseForm(raw);
    }

    /** Parses "a=1&b=two" (URL-encoded) into a map. */
    private static Map<String, String> parseForm(String raw) {
        Map<String, String> map = new HashMap<>();
        if (raw == null || raw.isEmpty()) return map;
        for (String pair : raw.split("&")) {
            int eq = pair.indexOf('=');
            String k = eq < 0 ? pair : pair.substring(0, eq);
            String v = eq < 0 ? "" : pair.substring(eq + 1);
            map.put(URLDecoder.decode(k, StandardCharsets.UTF_8), URLDecoder.decode(v, StandardCharsets.UTF_8));
        }
        return map;
    }

    // ---------- Output ----------

    private static void send(HttpExchange ex, int status, String json) throws IOException {
        sendBytes(ex, status, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
    }

    private static void sendBytes(HttpExchange ex, int status, String type, byte[] bytes) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type);
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    // ---------- Static files ----------

    private void handleStatic(HttpExchange ex) throws IOException {
        if (!ex.getRequestMethod().equals("GET")) {
            sendBytes(ex, 405, "text/plain", "Method not allowed".getBytes(StandardCharsets.UTF_8));
            return;
        }
        String p = ex.getRequestURI().getPath();
        if (p.equals("/")) p = "/index.html";
        Path file = webRoot.resolve(p.substring(1)).normalize();
        if (!file.startsWith(webRoot) || !Files.isRegularFile(file)) {
            sendBytes(ex, 404, "text/plain", "Not found".getBytes(StandardCharsets.UTF_8));
            return;
        }
        sendBytes(ex, 200, contentType(file.toString()), Files.readAllBytes(file));
    }

    private static String contentType(String name) {
        if (name.endsWith(".html")) return "text/html; charset=utf-8";
        if (name.endsWith(".css")) return "text/css; charset=utf-8";
        if (name.endsWith(".js")) return "text/javascript; charset=utf-8";
        if (name.endsWith(".svg")) return "image/svg+xml";
        if (name.endsWith(".png")) return "image/png";
        return "application/octet-stream";
    }
}
