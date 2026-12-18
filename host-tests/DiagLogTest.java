package org.genesis.preview;

import java.io.File;

/** Update 41: the local error log. */
public final class DiagLogTest {
    static int n;
    static void ok(boolean value, String label) { if (!value) throw new AssertionError(label); n++; System.out.println("PASS " + label); }
    public static void main(String[] x) throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("diag").toFile();
        DiagLog.add("error", "before start");
        ok(DiagLog.read().isEmpty(), "nothing is written before the log is started");
        DiagLog.start(dir, "41.0.0");
        DiagLog.add("error", "The download failed: https://files.example.org/private/path/clip.mp4?token=abc was refused\nsecond line");
        String log = DiagLog.read();
        ok(log.contains(" v41.0.0 error: The download failed: [files.example.org] was refused second line") && !log.contains("token") && !log.contains("/private/"), "a line has time, version and kind; links are shortened to their site");
        ok(log.split("\n").length == 1 && log.matches("(?s)\\d{4}-\\d\\d-\\d\\d \\d\\d:\\d\\d:\\d\\d .*"), "one entry is one line");
        DiagLog.add("error", "x".repeat(900));
        ok(DiagLog.read().split("\n")[1].length() < 480, "long messages are cut");
        try { Integer.parseInt("secret words of the owner"); } catch (NumberFormatException e) { DiagLog.crash("test", new IllegalStateException("outer with private text", e)); }
        log = DiagLog.read();
        ok(log.contains("crash test: java.lang.IllegalStateException") && log.contains("org.genesis.preview.DiagLogTest.main") && !log.contains("private text") && log.contains("Caused by: java.lang.NumberFormatException"), "a crash keeps its kind and place inside GENESIS, not its message text");
        for (int i = 0; i < 4000; i++) DiagLog.add("note", "line " + i + " " + "y".repeat(80));
        long size = new File(dir, "diagnostics.log").length(); log = DiagLog.read();
        ok(size <= DiagLog.MAX_BYTES + 1024 && log.contains("line 3999 ") && !log.contains("line 0 ") && log.startsWith("20"), "a full log keeps the newest entries and stays small");
        DiagLog.clear();
        ok(DiagLog.read().isEmpty(), "clearing empties it");
        System.out.println(n + " error log checks passed");
    }
}
