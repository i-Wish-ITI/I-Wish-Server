package com.iwish.server.tools;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Console test client for the i-Wish server.
 *
 * <p>This is a demo aid, not graded code: it exists so the server can be tested before the real
 * client app exists. Run it from the IDE or with
 * {@code java -cp target/classes com.iwish.server.tools.TestClient --clients 3}.</p>
 *
 * <p>Every line typed is sent to every open connection. Each received line is printed with a
 * timestamp. An empty line, or closing the console, closes all connections.</p>
 */
public final class TestClient {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private TestClient() {
    }

    public static void main(String[] args) {
        String host = "127.0.0.1";
        int port = 5005;
        int count = 1;

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--clients":
                    count = Integer.parseInt(args[++i]);
                    break;
                case "--host":
                    host = args[++i];
                    break;
                case "--port":
                    port = Integer.parseInt(args[++i]);
                    break;
                default:
                    System.out.println("Unknown option " + args[i]);
                    System.out.println("Usage: TestClient [--clients N] [--host H] [--port P]");
                    return;
            }
        }

        List<Connection> connections = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            Connection connection = new Connection(i, host, port);
            if (connection.open()) {
                connections.add(connection);
            }
        }
        if (connections.isEmpty()) {
            System.out.println("No connection could be opened. Is the server started?");
            return;
        }

        System.out.println("Type a line and press Enter to send it to all " + connections.size()
                + " connection(s). Empty line quits.");
        try (BufferedReader keyboard = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = keyboard.readLine()) != null) {
                if (line.isBlank()) {
                    break;
                }
                for (Connection connection : connections) {
                    connection.send(line);
                }
                System.out.println("  sent to " + connections.size() + " connection(s)");
            }
        } catch (IOException e) {
            System.out.println("Keyboard read failed: " + e.getMessage());
        }

        for (Connection connection : connections) {
            connection.close();
        }
        System.out.println("Closed every connection.");
    }

    /** One socket plus the thread that prints whatever the server sends back. */
    private static final class Connection {

        private final int number;
        private final String host;
        private final int port;
        private final Socket socket = new Socket();
        private BufferedWriter out;
        private volatile boolean closed;

        Connection(int number, String host, int port) {
            this.number = number;
            this.host = host;
            this.port = port;
        }

        boolean open() {
            try {
                socket.connect(new InetSocketAddress(host, port), 3000);
                out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
                System.out.println("[" + number + "] connected to " + host + ":" + port);

                Thread reader = new Thread(this::readLoop, "testclient-reader-" + number);
                reader.setDaemon(true);
                reader.start();
                return true;
            } catch (IOException e) {
                System.out.println("[" + number + "] could not connect: " + e.getMessage());
                return false;
            }
        }

        private void readLoop() {
            try (BufferedReader in = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = in.readLine()) != null) {
                    System.out.println("[" + number + "] " + LocalTime.now().format(TIME) + "  <- " + line);
                }
            } catch (IOException e) {
                if (!closed) {
                    System.out.println("[" + number + "] read failed: " + e.getMessage());
                }
            } finally {
                close();
                System.out.println("[" + number + "] disconnected");
            }
        }

        void send(String line) {
            if (closed || out == null) {
                return;
            }
            try {
                out.write(line);
                out.write('\n');
                out.flush();
            } catch (IOException e) {
                System.out.println("[" + number + "] send failed: " + e.getMessage());
                close();
            }
        }

        void close() {
            if (closed) {
                return;
            }
            closed = true;
            try {
                socket.close();
            } catch (IOException ignored) {
                // closing is best effort
            }
        }
    }
}
