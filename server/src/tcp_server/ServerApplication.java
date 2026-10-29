package tcp_server;

import jakarta.annotation.PreDestroy;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
public class ServerApplication {
    private static final Logger log = LoggerFactory.getLogger(ServerApplication.class);
    private static final int MAX_LINE_LENGTH = 4096;

    private final String host;
    private final int port;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final Set<Socket> clients = ConcurrentHashMap.newKeySet();
    private final ExecutorService clientExecutor = Executors.newVirtualThreadPerTaskExecutor();
    private ServerSocket serverSocket;

    public ServerApplication(
            @Value("${tcp.server.host:${SERVER_HOST:0.0.0.0}}") String host,
            @Value("${tcp.server.port:${SERVER_PORT:5000}}") int port) {
        this.host = host;
        this.port = port;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        Thread.ofPlatform().name("tcp-acceptor").start(this::acceptLoop);
    }

    private void acceptLoop() {
        try (ServerSocket listener = new ServerSocket()) {
            serverSocket = listener;
            listener.bind(new InetSocketAddress(host, port));
            log.info("Manual TCP server listening on {}:{}", host, port);
            while (running.get()) {
                Socket client = listener.accept();
                clients.add(client);
                clientExecutor.submit(() -> handleClient(client));
            }
        } catch (SocketException exception) {
            if (running.get()) {
                log.error("TCP listener stopped unexpectedly", exception);
            }
        } catch (IOException exception) {
            log.error("Cannot run TCP server on {}:{}", host, port, exception);
        } finally {
            running.set(false);
        }
    }

    @PreDestroy
    public void stop() {
        running.set(false);
        closeQuietly(serverSocket);
        clients.forEach(ServerApplication::closeQuietly);
        clientExecutor.shutdownNow();
    }

    public int getPort() {
        return port;
    }

    public int getActiveClientCount() {
        return clients.size();
    }

    private void handleClient(Socket client) {
        try (client;
             Reader reader = new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8);
             BufferedWriter writer = new BufferedWriter(
                     new OutputStreamWriter(client.getOutputStream(), StandardCharsets.UTF_8))) {
            writeLine(writer, "200 CONNECTED");
            LineResult result;
            while ((result = readLine(reader)) != null) {
                if (result.tooLarge()) {
                    writeLine(writer, "413 TOO_LARGE");
                    continue;
                }
                String command = result.value().trim();
                if (command.equalsIgnoreCase("PING")) {
                    writeLine(writer, "200 PONG");
                } else if (command.equalsIgnoreCase("QUIT")) {
                    writeLine(writer, "200 BYE");
                    return;
                } else if (command.isEmpty()) {
                    writeLine(writer, "400 EMPTY_COMMAND");
                } else {
                    writeLine(writer, "400 UNKNOWN_COMMAND");
                }
            }
        } catch (IOException ignored) {
            // A reset/abrupt disconnect only ends this client session.
        } finally {
            clients.remove(client);
        }
    }

    private static void writeLine(BufferedWriter writer, String response) throws IOException {
        writer.write(response);
        writer.write("\r\n");
        writer.flush();
    }

    private static LineResult readLine(Reader reader) throws IOException {
        StringBuilder value = new StringBuilder();
        boolean tooLarge = false;
        int character;
        while ((character = reader.read()) != -1) {
            if (character == '\n') {
                return new LineResult(value.toString(), tooLarge);
            }
            if (character == '\r') {
                continue;
            }
            if (value.length() < MAX_LINE_LENGTH) {
                value.append((char) character);
            } else {
                tooLarge = true;
            }
        }
        return value.isEmpty() && !tooLarge ? null : new LineResult(value.toString(), tooLarge);
    }

    private static void closeQuietly(java.io.Closeable resource) {
        if (resource == null) {
            return;
        }
        try {
            resource.close();
        } catch (IOException ignored) {
            // Best-effort cleanup during shutdown.
        }
    }

    private record LineResult(String value, boolean tooLarge) {
    }
}
