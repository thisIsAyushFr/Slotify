import java.nio.file.Path;

/**
 * Starts Slotify. Both modes use the same slotify.db:
 *   java Main            -> web app on http://localhost:8080
 *   java Main 9000       -> web app on another port
 *   java Main console    -> terminal menu
 */
public class Main {
    public static void main(String[] args) throws Exception {
        boolean console = args.length > 0 && args[0].equalsIgnoreCase("console");
        int port = (!console && args.length > 0) ? Integer.parseInt(args[0]) : 8080;

        Database db = new Database("slotify.db");
        db.init();

        TimetableManager manager = new TimetableManager();
        db.loadInto(manager);

        if (console) {
            new ConsoleApp(manager, db).run();
            db.close();
            return;
        }

        System.out.println("Loaded " + manager.getEntries().size() + " class(es) from slotify.db");
        new WebServer(manager, db, Path.of("web")).start(port);
        System.out.println("Slotify running at http://localhost:" + port + "  (Ctrl+C to stop)");

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try { db.close(); } catch (Exception ignored) { }
        }));
    }
}
