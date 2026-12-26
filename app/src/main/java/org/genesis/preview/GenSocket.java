package org.genesis.preview;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

/**
 * Update 73: a small WebSocket client (RFC 6455) for the Discord bot. Gen has no outside libraries, so this is written by hand and kept small:
 * text messages, ping and pong, split messages, close. TLS with the phone's normal certificate check and host name check; nothing is switched off.
 */
final class GenSocket implements AutoCloseable {
    static final int MAX_MESSAGE = 4 * 1024 * 1024;
    private final String host, path; private final int port; private final boolean tls;
    /** {@code line} is the bare TCP connection; with TLS {@code socket} lies on top of it. */
    private volatile Socket line, socket; private volatile boolean closed; private DataInputStream in; private OutputStream out;
    private final SecureRandom random = new SecureRandom();
    private final Object writing = new Object();
    /** The close code the other side gave, or -1. */
    volatile int closeCode = -1; volatile String closeReason = "";

    GenSocket(String host, int port, String path, boolean tls) { this.host = host; this.port = port; this.path = path; this.tls = tls; }

    /** Opens the connection. When anything goes wrong on the way (also a certificate that does not fit), nothing stays open. */
    void connect(int timeoutMillis) throws IOException {
        try { open(timeoutMillis); } catch (IOException | RuntimeException e) { close(); throw e; }
    }
    private void open(int timeoutMillis) throws IOException {
        Socket plain = new Socket(); line = plain; if (closed) throw new IOException("Closed.");      // close() may come before or while the connection is made
        plain.connect(new InetSocketAddress(host, port), timeoutMillis); plain.setSoTimeout(timeoutMillis);
        if (tls) {
            javax.net.ssl.SSLSocket s = (javax.net.ssl.SSLSocket) ((javax.net.ssl.SSLSocketFactory) javax.net.ssl.SSLSocketFactory.getDefault()).createSocket(plain, host, port, true);
            javax.net.ssl.SSLParameters p = s.getSSLParameters(); p.setEndpointIdentificationAlgorithm("HTTPS"); s.setSSLParameters(p);      // the certificate must belong to this host
            socket = s; s.startHandshake();
        } else socket = plain;
        in = new DataInputStream(new java.io.BufferedInputStream(socket.getInputStream())); out = socket.getOutputStream();
        byte[] nonce = new byte[16]; random.nextBytes(nonce); String key = b64(nonce);
        String request = "GET " + path + " HTTP/1.1\r\nHost: " + host + (port == 443 || port == 80 ? "" : ":" + port) + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: " + key + "\r\nSec-WebSocket-Version: 13\r\nUser-Agent: Gen\r\n\r\n";
        out.write(request.getBytes(StandardCharsets.US_ASCII)); out.flush();
        String status = line(); if (!status.startsWith("HTTP/1.1 101")) throw new IOException("The server did not open the connection: " + (status.length() > 60 ? status.substring(0, 60) : status));
        String accept = null; for (int i = 0; i < 100; i++) { String l = line(); if (l.isEmpty()) break; int c = l.indexOf(':'); if (c > 0 && l.substring(0, c).trim().equalsIgnoreCase("Sec-WebSocket-Accept")) accept = l.substring(c + 1).trim(); }
        if (!accept(key).equals(accept)) throw new IOException("The server answered the connection request wrongly.");
    }

    /** Base64, written out because java.util.Base64 needs Android 8 and Gen also runs on Android 7. */
    static String b64(byte[] d) {
        final String abc = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"; StringBuilder o = new StringBuilder((d.length + 2) / 3 * 4);
        for (int i = 0; i < d.length; i += 3) {
            int n = (d[i] & 255) << 16 | (i + 1 < d.length ? (d[i + 1] & 255) << 8 : 0) | (i + 2 < d.length ? d[i + 2] & 255 : 0);
            o.append(abc.charAt(n >> 18 & 63)).append(abc.charAt(n >> 12 & 63)).append(i + 1 < d.length ? abc.charAt(n >> 6 & 63) : '=').append(i + 2 < d.length ? abc.charAt(n & 63) : '=');
        }
        return o.toString();
    }

    static String accept(String key) {
        try { return b64(MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.US_ASCII))); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private String line() throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(); int c;
        while ((c = in.read()) >= 0) { if (c == '\n') break; if (c != '\r') b.write(c); if (b.size() > 8192) throw new IOException("Header too long."); }
        if (c < 0 && b.size() == 0) throw new IOException("The connection closed while it was opened.");
        return b.toString("ISO-8859-1");
    }

    /** How long read() waits for the next message; 0 waits for ever. A timeout throws java.net.SocketTimeoutException and the connection stays usable only between messages. */
    void timeout(int millis) throws IOException { socket.setSoTimeout(millis); }

    void send(String text) throws IOException { frame(1, text.getBytes(StandardCharsets.UTF_8)); }

    private void frame(int opcode, byte[] data) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(data.length + 14); b.write(0x80 | opcode);
        if (data.length < 126) b.write(0x80 | data.length);
        else if (data.length < 65536) { b.write(0x80 | 126); b.write(data.length >> 8); b.write(data.length); }
        else { b.write(0x80 | 127); for (int s = 56; s >= 0; s -= 8) b.write((int) (((long) data.length) >> s)); }
        byte[] mask = new byte[4]; random.nextBytes(mask); b.write(mask, 0, 4);      // a client must mask what it sends
        for (int i = 0; i < data.length; i++) b.write(data[i] ^ mask[i & 3]);
        synchronized (writing) { out.write(b.toByteArray()); out.flush(); }
    }

    /** The next text message, or null when the other side closed (closeCode then says why). Pings are answered here. */
    String read() throws IOException {
        ByteArrayOutputStream whole = null; int kind = 0;
        while (true) {
            int first = in.readUnsignedByte(), second = in.readUnsignedByte(); boolean last = (first & 0x80) != 0; int opcode = first & 15;
            if ((first & 0x70) != 0) throw new IOException("Unknown extension bits.");
            long length = second & 127; if (length == 126) length = in.readUnsignedShort(); else if (length == 127) length = in.readLong();
            if (length < 0 || length > MAX_MESSAGE) throw new IOException("Message too large.");
            byte[] mask = null; if ((second & 0x80) != 0) { mask = new byte[4]; in.readFully(mask); }
            byte[] data = new byte[(int) length]; in.readFully(data); if (mask != null) for (int i = 0; i < data.length; i++) data[i] ^= mask[i & 3];
            if (opcode >= 8) {      // control frames may come in the middle of a split message
                if (!last || data.length > 125) throw new IOException("Bad control frame.");
                if (opcode == 9) { frame(10, data); continue; }
                if (opcode == 10) continue;
                if (opcode == 8) { closeCode = data.length >= 2 ? ((data[0] & 255) << 8 | (data[1] & 255)) : 1005; closeReason = data.length > 2 ? new String(data, 2, data.length - 2, StandardCharsets.UTF_8) : ""; try { frame(8, data.length >= 2 ? new byte[]{data[0], data[1]} : new byte[0]); } catch (IOException ignored) {} return null; }
                throw new IOException("Unknown control frame.");
            }
            if (opcode == 0) { if (whole == null) throw new IOException("A continuation without a start."); }
            else if (opcode == 1 || opcode == 2) { if (whole != null) throw new IOException("A new message inside a split one."); whole = new ByteArrayOutputStream(); kind = opcode; }
            else throw new IOException("Unknown frame.");
            if (whole.size() + data.length > MAX_MESSAGE) throw new IOException("Message too large.");
            whole.write(data, 0, data.length);
            if (last) { byte[] all = whole.toByteArray(); whole = null; if (kind == 1) return new String(all, StandardCharsets.UTF_8); }      // binary messages are not used here and are skipped
        }
    }

    void close(int code) { try { frame(8, new byte[]{(byte) (code >> 8), (byte) code}); } catch (IOException | RuntimeException ignored) {} close(); }
    /** Ends the connection at once, from any thread: a waiting read() or connect() of the other thread stops. Closing the TLS layer writes to the network,
     *  which Android forbids on the main thread, so only the bare connection is closed here; the thread that uses the socket calls close() itself. */
    void cut() { closed = true; Socket s = line; try { if (s != null) s.close(); } catch (IOException | RuntimeException ignored) {} }
    /** Ends the connection and frees everything. The bare connection goes first, so nothing waits for the other side. */
    @Override public void close() { cut(); Socket s = socket; try { if (s != null && s != line) s.close(); } catch (IOException | RuntimeException ignored) {} }
}
