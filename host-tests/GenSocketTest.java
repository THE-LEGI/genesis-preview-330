package org.genesis.preview;

import java.io.DataInputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/** Update 73: the WebSocket client against a small server on this machine: handshake, masking, lengths, split messages, ping, close. */
public final class GenSocketTest {
    static int n;
    static void ok(boolean c, String name) { if (!c) throw new AssertionError(name); n++; }
    static void frame(OutputStream o, int first, byte[] d) throws Exception {
        o.write(first);
        if (d.length < 126) o.write(d.length); else if (d.length < 65536) { o.write(126); o.write(d.length >> 8); o.write(d.length); } else { o.write(127); for (int s = 56; s >= 0; s -= 8) o.write((int) (((long) d.length) >> s)); }
        o.write(d); o.flush();
    }
    /** Reads one client frame; returns {opcode, payload}. A client frame must be masked. */
    static Object[] take(DataInputStream in) throws Exception {
        int first = in.readUnsignedByte(), second = in.readUnsignedByte(); if ((second & 0x80) == 0) throw new AssertionError("client frame not masked");
        long len = second & 127; if (len == 126) len = in.readUnsignedShort(); else if (len == 127) len = in.readLong();
        byte[] mask = new byte[4]; in.readFully(mask); byte[] d = new byte[(int) len]; in.readFully(d); for (int i = 0; i < d.length; i++) d[i] ^= mask[i & 3];
        return new Object[]{first & 15, d};
    }
    public static void main(String[] a) throws Exception {
        ok(GenSocket.accept("dGhlIHNhbXBsZSBub25jZQ==").equals("s3pPLMBiTxaQ9kYGzzhZRbK+xOo="), "the accept value of the standard's own example");
        for (String w : new String[]{"", "f", "fo", "foo", "foob", "fooba", "foobar", "\u00ff\u00fe\u00fd\u0001"}) ok(GenSocket.b64(w.getBytes(StandardCharsets.ISO_8859_1)).equals(java.util.Base64.getEncoder().encodeToString(w.getBytes(StandardCharsets.ISO_8859_1))), "base64 of " + w.length() + " bytes");
        final ServerSocket server = new ServerSocket(0); final String big = "x".repeat(70000), mid = "ä".repeat(300);
        final String[] got = new String[4]; final boolean[] pong = {false}; final Throwable[] failed = {null};
        Thread t = new Thread(() -> {
            try (Socket s = server.accept()) {
                DataInputStream in = new DataInputStream(s.getInputStream()); OutputStream o = s.getOutputStream();
                StringBuilder head = new StringBuilder(); int c; while ((c = in.read()) >= 0) { head.append((char) c); if (head.toString().endsWith("\r\n\r\n")) break; }
                String key = null; for (String l : head.toString().split("\r\n")) if (l.toLowerCase().startsWith("sec-websocket-key:")) key = l.substring(18).trim();
                got[3] = head.toString();
                o.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: " + GenSocket.accept(key) + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII)); o.flush();
                frame(o, 0x81, "hello".getBytes(StandardCharsets.UTF_8));
                frame(o, 0x01, "split ".getBytes(StandardCharsets.UTF_8)); frame(o, 0x89, "p".getBytes()); frame(o, 0x00, "in ".getBytes()); frame(o, 0x80, "three".getBytes());
                Object[] f = take(in); pong[0] = (int) f[0] == 10 && new String((byte[]) f[1]).equals("p");
                frame(o, 0x81, mid.getBytes(StandardCharsets.UTF_8)); frame(o, 0x81, big.getBytes(StandardCharsets.UTF_8));
                for (int i = 0; i < 3; i++) { f = take(in); got[i] = new String((byte[]) f[1], StandardCharsets.UTF_8); }
                frame(o, 0x88, new byte[]{(byte) (4004 >> 8), (byte) 4004, 'n', 'o'});
                take(in);
            } catch (Throwable e) { failed[0] = e; }
        });
        t.start();
        try (GenSocket ws = new GenSocket("127.0.0.1", server.getLocalPort(), "/?v=10&encoding=json", false)) {
            ws.connect(5000);
            ok("hello".equals(ws.read()), "a short message");
            ok("split in three".equals(ws.read()), "a split message with a ping in the middle");
            ok(mid.equals(ws.read()), "a medium message with umlauts"); ok(big.equals(ws.read()), "a long message");
            ws.send("one"); ws.send(mid); ws.send(big);
            ok(ws.read() == null && ws.closeCode == 4004 && ws.closeReason.equals("no"), "close with code and reason");
        }
        t.join(5000); if (failed[0] != null) throw new AssertionError(failed[0]);
        ok(pong[0], "a ping is answered with the same bytes");
        ok("one".equals(got[0]) && mid.equals(got[1]) && big.equals(got[2]), "what the client sends arrives, masked, in all three length forms");
        ok(got[3].startsWith("GET /?v=10&encoding=json HTTP/1.1\r\n") && got[3].contains("Sec-WebSocket-Version: 13") && got[3].contains("Host: 127.0.0.1:" + server.getLocalPort()), "the request");
        // A server that answers with the wrong accept value is refused.
        final ServerSocket bad = new ServerSocket(0);
        new Thread(() -> { try (Socket s = bad.accept()) { s.getInputStream().read(new byte[2048]); s.getOutputStream().write("HTTP/1.1 101 X\r\nSec-WebSocket-Accept: wrong\r\n\r\n".getBytes()); s.getOutputStream().flush(); Thread.sleep(300); } catch (Exception ignored) {} }).start();
        boolean refused = false; try (GenSocket ws = new GenSocket("127.0.0.1", bad.getLocalPort(), "/", false)) { ws.connect(3000); } catch (java.io.IOException e) { refused = true; }
        ok(refused, "a wrong handshake answer is refused");
        final ServerSocket not = new ServerSocket(0);
        new Thread(() -> { try (Socket s = not.accept()) { s.getInputStream().read(new byte[2048]); s.getOutputStream().write("HTTP/1.1 403 Forbidden\r\n\r\n".getBytes()); s.getOutputStream().flush(); Thread.sleep(300); } catch (Exception ignored) {} }).start();
        refused = false; try (GenSocket ws = new GenSocket("127.0.0.1", not.getLocalPort(), "/", false)) { ws.connect(3000); } catch (java.io.IOException e) { refused = true; }
        ok(refused, "a server that says no is not treated as connected");
        // Update 78: another thread can end a waiting connection at once, and nothing stays open when the start fails.
        final ServerSocket quiet = new ServerSocket(0); final boolean[] ended = {false};
        Thread q = new Thread(() -> { try (Socket s = quiet.accept()) {
            StringBuilder head = new StringBuilder(); int c; while ((c = s.getInputStream().read()) >= 0) { head.append((char) c); if (head.toString().endsWith("\r\n\r\n")) break; }
            String key = null; for (String l : head.toString().split("\r\n")) if (l.startsWith("Sec-WebSocket-Key:")) key = l.substring(18).trim();
            s.getOutputStream().write(("HTTP/1.1 101 X\r\nSec-WebSocket-Accept: " + GenSocket.accept(key) + "\r\n\r\n").getBytes()); s.getOutputStream().flush(); s.setSoTimeout(5000); ended[0] = s.getInputStream().read() < 0;
        } catch (Exception ignored) {} }); q.start();
        final GenSocket waiting = new GenSocket("127.0.0.1", quiet.getLocalPort(), "/", false); waiting.connect(3000); waiting.timeout(20000);
        final long begin = System.nanoTime(); new Thread(() -> { try { Thread.sleep(200); } catch (InterruptedException ignored) {} waiting.cut(); }).start();
        boolean woke = false; try { waiting.read(); } catch (java.io.IOException e) { woke = true; } long took = (System.nanoTime() - begin) / 1000000L; waiting.close(); q.join(6000);
        ok(woke && took < 3000, "cut() wakes a waiting read (" + took + " ms)"); ok(ended[0], "the other side sees the end");
        final ServerSocket plain = new ServerSocket(0); final boolean[] gone = {false};
        Thread p = new Thread(() -> { try (Socket s = plain.accept()) { s.setSoTimeout(5000); byte[] b = new byte[4096]; int k = s.getInputStream().read(b); s.getOutputStream().write("this is no certificate".getBytes()); s.getOutputStream().flush(); while (k >= 0) k = s.getInputStream().read(b); gone[0] = true; } catch (Exception e) { gone[0] = e instanceof java.net.SocketException; } }); p.start();
        refused = false; GenSocket tls = new GenSocket("127.0.0.1", plain.getLocalPort(), "/", true); try { tls.connect(3000); } catch (java.io.IOException e) { refused = true; }
        p.join(6000); ok(refused && gone[0], "a failed start of the encryption closes the connection");
        refused = false; GenSocket early = new GenSocket("127.0.0.1", quiet.getLocalPort(), "/", false); early.cut(); try { early.connect(3000); } catch (java.io.IOException e) { refused = true; } ok(refused, "stopped before it began: no connection is made");
        System.out.println("PASS GenSocket " + n + " checks");
    }
}
