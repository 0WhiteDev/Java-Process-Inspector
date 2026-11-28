package dev.whitedev.jpi.mcp;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.concurrent.TimeUnit;

public final class McpLocalBridge implements AutoCloseable {
    private static final String LOOPBACK = "127.0.0.1";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int NONCE_SIZE = 32;
    private static final int HANDSHAKE_TIMEOUT = 3000;
    private final ServerSocket listener;
    private final byte[] key = random();
    private volatile boolean closed;
    private volatile boolean connected;
    private Socket client;

    McpLocalBridge(McpSessionState sessions, McpAuditLog audit, McpSharedCases cases) throws IOException {
        listener = new ServerSocket();
        try {
            listener.bind(new InetSocketAddress(LOOPBACK, 0), 1);
        } catch (IOException error) {
            listener.close();
            throw error;
        }
        Thread.ofVirtual().name("jpi-mcp-local").start(() -> serve(sessions, audit, cases));
    }

    public int port() {
        return listener.getLocalPort();
    }

    public String token() {
        return HexFormat.of().formatHex(key);
    }

    public boolean connected() {
        return connected;
    }

    private void serve(McpSessionState sessions, McpAuditLog audit, McpSharedCases cases) {
        while (!closed) {
            try (Socket socket = listener.accept()) {
                synchronized (this) {
                    if (closed) return;
                    client = socket;
                }
                long deadline = deadline();
                DataInputStream input = input(socket);
                OutputStream output = socket.getOutputStream();
                byte[] peer = readNonce(socket, input, deadline);
                byte[] local = random();
                output.write(local);
                output.write(proof(key, "server", peer, local));
                output.flush();
                verify(socket, input, deadline, proof(key, "client", peer, local));
                socket.setSoTimeout(0);
                connected = true;
                new JpiMcpServer(input, output, sessions, audit, cases).run();
            } catch (IOException ignored) {
            } finally {
                connected = false;
                synchronized (this) {
                    client = null;
                }
            }
        }
    }

    public static void relay(int port, String token, InputStream stdin, OutputStream stdout) throws IOException {
        try (Socket socket = connect(port, token)) {
            Thread.ofPlatform().daemon().name("jpi-mcp-stdin").start(() -> {
                try {
                    stdin.transferTo(socket.getOutputStream());
                    socket.shutdownOutput();
                } catch (IOException ignored) {
                    closeSocket(socket);
                }
            });
            socket.getInputStream().transferTo(stdout);
            stdout.flush();
        }
    }

    static Socket connect(int port, String token) throws IOException {
        if (port < 1 || port > 65535 || token == null || !token.matches("[0-9a-fA-F]{64}"))
            throw new IOException("Use the port from JPI and set JPI_MCP_TOKEN to the instance token.");
        byte[] key = HexFormat.of().parseHex(token);
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(LOOPBACK, port), HANDSHAKE_TIMEOUT);
            long deadline = deadline();
            byte[] local = random();
            OutputStream output = socket.getOutputStream();
            output.write(local);
            output.flush();
            DataInputStream input = new DataInputStream(socket.getInputStream());
            byte[] peer = readNonce(socket, input, deadline);
            verify(socket, input, deadline, proof(key, "server", local, peer));
            output.write(proof(key, "client", local, peer));
            output.flush();
            socket.setSoTimeout(0);
            return socket;
        } catch (IOException error) {
            closeSocket(socket);
            throw error;
        }
    }

    private static DataInputStream input(Socket socket) throws IOException {
        return new DataInputStream(new BufferedInputStream(socket.getInputStream()));
    }

    private static long deadline() {
        return System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(HANDSHAKE_TIMEOUT);
    }

    private static byte[] readNonce(Socket socket, InputStream input, long deadline) throws IOException {
        byte[] bytes = new byte[NONCE_SIZE];
        for (int pos = 0; pos < bytes.length; ) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) throw new IOException("Local MCP handshake timed out.");
            socket.setSoTimeout((int) Math.max(1, TimeUnit.NANOSECONDS.toMillis(remaining)));
            int count = input.read(bytes, pos, bytes.length - pos);
            if (count < 0) throw new IOException("Incomplete local MCP handshake.");
            pos += count;
        }
        return bytes;
    }

    private static void verify(Socket socket, InputStream input, long deadline, byte[] expected) throws IOException {
        if (!MessageDigest.isEqual(expected, readNonce(socket, input, deadline)))
            throw new IOException("Local MCP authentication failed.");
    }

    private static byte[] proof(byte[] key, String role, byte[] client, byte[] server) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            mac.update(("JPI MCP bridge v1:" + role).getBytes(StandardCharsets.US_ASCII));
            mac.update(client);
            return mac.doFinal(server);
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException(error);
        }
    }

    private static byte[] random() {
        byte[] value = new byte[NONCE_SIZE];
        RANDOM.nextBytes(value);
        return value;
    }

    @Override
    public synchronized void close() {
        closed = true;
        closeSocket(client);
        try {
            listener.close();
        } catch (IOException ignored) {
        }
    }

    private static void closeSocket(Socket socket) {
        if (socket == null) return;
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }
}
