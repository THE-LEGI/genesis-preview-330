package org.genesis.preview;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Set;
import java.util.zip.CRC32;

/**
 * Update 78: what the music player needs to go on where it stopped, also after the app was closed: the songs of the list by the numbers Android gives them
 * (no names), the order they play in, the place in that order and the time in the song. The list is written when it changes, the place often. So there are
 * two files, and the place says which list it belongs to. A damaged or half-written file counts as nothing. Plain files, tested on the build computer.
 */
final class MusicMemory {
    static final class State {
        final long[] songs; final int[] order; /** Next: how many songs the owner has put directly after the running one; at: the time in the song in milliseconds. */ final int pos, next, at;
        State(long[] songs, int[] order, int pos, int next, int at) { this.songs = songs; this.order = order; this.pos = pos; this.next = next; this.at = at; }
    }

    private static final int LIST = 0x474D4C31, PLACE = 0x474D5031, MOST = 100_000;
    private final File list, place; private int stamp;
    MusicMemory(File folder) { list = new File(folder, "music-list"); place = new File(folder, "music-place"); }

    /** Keeps a new list and the place in it. */
    void keep(State s) throws IOException {
        if (s.songs.length > MOST || s.order.length > MOST) { forget(); return; }
        ByteArrayOutputStream b = new ByteArrayOutputStream(16 + 8 * s.songs.length + 4 * s.order.length); DataOutputStream out = new DataOutputStream(b);
        out.writeInt(LIST); out.writeInt(s.songs.length); out.writeInt(s.order.length); for (long id : s.songs) out.writeLong(id); for (int i : s.order) out.writeInt(i);
        stamp = write(list, b, true); place(s.pos, s.next, s.at);
    }
    /** Only the place in the list has changed. */
    void place(int pos, int next, int at) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(24); DataOutputStream out = new DataOutputStream(b);
        out.writeInt(PLACE); out.writeInt(stamp); out.writeInt(pos); out.writeInt(next); out.writeInt(at); write(place, b, false);
    }
    void forget() { place.delete(); list.delete(); }

    /** What was kept, or null. When only the place is damaged or belongs to an older list, the list starts from its beginning. */
    State read() {
        try {
            byte[] l = bytes(list, 16 + 12L * MOST); DataInputStream in = new DataInputStream(new ByteArrayInputStream(l)); if (in.readInt() != LIST) return null;
            int n = in.readInt(), m = in.readInt(); if (n < 1 || n > MOST || m < 1 || m > MOST || l.length != 16 + 8L * n + 4L * m) return null;
            long[] songs = new long[n]; for (int i = 0; i < n; i++) songs[i] = in.readLong(); int[] order = new int[m];
            for (int i = 0; i < m; i++) { order[i] = in.readInt(); if (order[i] < 0 || order[i] >= n) return null; }
            stamp = in.readInt(); int pos = 0, next = 0, at = 0;
            try {
                DataInputStream p = new DataInputStream(new ByteArrayInputStream(bytes(place, 24)));
                if (p.readInt() == PLACE && p.readInt() == stamp) { int a = p.readInt(), b = p.readInt(), c = p.readInt(); if (a >= 0 && a < m && b >= 0 && b < m - a && c >= 0) { pos = a; next = b; at = c; } }
            } catch (IOException noPlace) { }      // the list alone is worth something, too
            return new State(songs, order, pos, next, at);
        } catch (IOException e) { return null; }
    }

    /**
     * The same list without the songs that are no longer on the phone, or null when none is left. When the song it stopped at is gone, the next one that is
     * there begins from its start; when none comes after it, the list begins again.
     */
    static State without(State s, Set<Long> there) {
        int[] now = new int[s.songs.length]; long[] songs = new long[s.songs.length]; int n = 0; for (int i = 0; i < songs.length; i++) if (there.contains(s.songs[i])) { songs[n] = s.songs[i]; now[i] = n++; } else now[i] = -1;
        int[] order = new int[s.order.length]; int m = 0, pos = -1, next = 0; for (int k = 0; k < s.order.length; k++) {
            if (now[s.order[k]] < 0) continue; if (pos < 0 && k >= s.pos) pos = m; else if (pos >= 0 && k <= s.pos + s.next) next++; order[m++] = now[s.order[k]];
        }
        return m == 0 ? null : new State(Arrays.copyOf(songs, n), Arrays.copyOf(order, m), Math.max(0, pos), next, now[s.order[s.pos]] >= 0 ? s.at : 0);
    }

    /** Writes a new file with its check number at the end and only then puts it in the place of the old one. @param sure waits until the phone's storage has it */
    private static int write(File target, ByteArrayOutputStream b, boolean sure) throws IOException {
        int check = check(b.toByteArray(), b.size()); new DataOutputStream(b).writeInt(check); File fresh = new File(target.getPath() + ".new"); File folder = target.getParentFile(); if (folder != null) folder.mkdirs();
        try (FileOutputStream out = new FileOutputStream(fresh)) { b.writeTo(out); if (sure) out.getFD().sync(); }
        if (!fresh.renameTo(target)) { fresh.delete(); throw new IOException("Cannot keep the music list."); } return check;
    }
    private static byte[] bytes(File f, long most) throws IOException {
        long n = f.length(); if (n < 8 || n > most) throw new IOException("nothing kept"); byte[] b = new byte[(int) n]; try (DataInputStream in = new DataInputStream(new FileInputStream(f))) { in.readFully(b); }
        if (new DataInputStream(new ByteArrayInputStream(b, b.length - 4, 4)).readInt() != check(b, b.length - 4)) throw new IOException("damaged"); return b;
    }
    private static int check(byte[] b, int length) { CRC32 c = new CRC32(); c.update(b, 0, length); return (int) c.getValue(); }
}
