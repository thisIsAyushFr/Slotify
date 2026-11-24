import java.nio.file.Path;

/** Starts Slotify: opens the SQLite database, loads it, and serves the web app. */
public class Main {
    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 8080;

        Database db = new Database("slotify.db");
        db.init();

        TimetableManager manager = new TimetableManager();
        db.loadInto(manager);
        System.out.println("Loaded " + manager.getEntries().size() + " class(es) from slotify.db");

        new WebServer(manager, db, Path.of("web")).start(port);
        System.out.println("Slotify running at http://localhost:" + port + "  (Ctrl+C to stop)");

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try { db.close(); } catch (Exception ignored) { }
        }));
    }
}
