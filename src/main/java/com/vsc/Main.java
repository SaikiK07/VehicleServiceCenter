package com.vsc;

import java.awt.Desktop;
import java.io.IOException;
import java.net.URI;
import java.util.List;

/**
 * Starts the simple Vehicle Service Center backend.
 *
 * Run with: mvn exec:java
 * Stop the browser opening with: mvn exec:java -Dexec.args="--no-open"
 * Use another port with: mvn exec:java -Dvsc.port=9090
 */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        int port = Integer.getInteger("vsc.port", ApiServer.DEFAULT_PORT);

        ApiServer server;
        try {
            server = new ApiServer(port);
        } catch (IOException e) {
            System.err.println("Could not start the server on port " + port + ": " + e.getMessage());
            System.err.println("Another process may already use that port. Try -Dvsc.port=9090.");
            // Stop with an error so the launcher does not report success.
            System.exit(1);
            return;
        }

        server.start();
        Runtime.getRuntime().addShutdownHook(new Thread(server::close, "vsc-shutdown"));

        System.out.println(ApiServer.APP_NAME + " " + ApiServer.VERSION);
        System.out.println("API and UI: " + server.url());
        System.out.println("Frontend dev server: cd frontend && npm run dev");

        if (!List.of(args).contains("--no-open")) {
            openBrowser(server.url());
        }
    }

    private static void openBrowser(String url) {
        if (!Desktop.isDesktopSupported()) {
            return;
        }
        try {
            Desktop.getDesktop().browse(URI.create(url));
        } catch (IOException | RuntimeException ignored) {
            // The link is printed above, so the user can still open it.
        }
    }
}
