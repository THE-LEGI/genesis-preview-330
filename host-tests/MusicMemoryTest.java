package org.genesis.preview;

import java.io.*;
import java.nio.file.Files;
import java.util.*;

/** Update 78: the music goes on where it stopped: what is kept, what a damaged file does, and a list whose songs are partly gone. */
public final class MusicMemoryTest {
    static int n;
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); n++; }
    static String text(MusicMemory.State s) { return s == null ? "null" : Arrays.toString(s.songs) + Arrays.toString(s.order) + " pos " + s.pos + " next " + s.next + " at " + s.at; }
    static MusicMemory.State state(long[] songs, int[] order, int pos, int next, int at) { return new MusicMemory.State(songs, order, pos, next, at); }

    /** The same as MusicMemory.without, written the slow and obvious way: a list of songs with marks. */
    static String slow(MusicMemory.State s, Set<Long> there) {
        List<Long> songs = new ArrayList<>(); List<Integer> names = new ArrayList<>(); for (int i = 0; i < s.songs.length; i++) if (there.contains(s.songs[i])) { songs.add(s.songs[i]); names.add(i); }
        List<Integer> order = new ArrayList<>(), old = new ArrayList<>(); for (int k = 0; k < s.order.length; k++) if (names.contains(s.order[k])) { order.add(names.indexOf(s.order[k])); old.add(k); }
        if (order.isEmpty()) return "null"; int pos = 0, at = 0; boolean found = false; for (int m = 0; m < old.size() && !found; m++) if (old.get(m) >= s.pos) { pos = m; found = true; if (old.get(m) == s.pos) at = s.at; }
        int next = 0; if (found) for (int m = pos + 1; m < old.size(); m++) if (old.get(m) <= s.pos + s.next) next++;
        long[] a = new long[songs.size()]; for (int i = 0; i < a.length; i++) a[i] = songs.get(i); int[] b = new int[order.size()]; for (int i = 0; i < b.length; i++) b[i] = order.get(i); return text(state(a, b, pos, next, at));
    }

    public static void main(String[] args) throws Exception {
        File folder = new File(Files.createTempDirectory("music").toFile(), "not there yet"), list = new File(folder, "music-list"), place = new File(folder, "music-place"); MusicMemory m = new MusicMemory(folder);
        check(m.read() == null, "nothing was kept yet");
        MusicMemory.State one = state(new long[]{70, 71, 72, 1L << 40}, new int[]{2, 0, 3}, 1, 1, 83_000); m.keep(one); check(text(m.read()).equals(text(one)), "kept: " + text(m.read()));
        check(text(new MusicMemory(folder).read()).equals(text(one)), "also after the app was closed"); long before = list.lastModified(); byte[] same = Files.readAllBytes(list.toPath());
        m.place(2, 0, 5); check(text(m.read()).equals(text(state(one.songs, one.order, 2, 0, 5))) && Arrays.equals(same, Files.readAllBytes(list.toPath())) && list.lastModified() == before, "the place alone; the list is not written again");
        MusicMemory later = new MusicMemory(folder); later.read(); later.place(0, 2, 9); check(text(new MusicMemory(folder).read()).equals(text(state(one.songs, one.order, 0, 2, 9))), "the next start goes on keeping the place of the same list");
        check(folder.list().length == 2, "no half files stay behind");
        // The place of an older list says nothing about the new one: the app was ended between the two files
        byte[] old = Files.readAllBytes(place.toPath()); MusicMemory.State two = state(new long[]{5, 6}, new int[]{0, 1}, 1, 0, 700); m.keep(two); Files.write(place.toPath(), old); check(text(m.read()).equals(text(state(two.songs, two.order, 0, 0, 0))), "an old place does not count");
        check(place.delete() && text(m.read()).equals(text(state(two.songs, two.order, 0, 0, 0))), "a list without a place begins at its start");
        // Every damaged byte and every cut is noticed: never a wrong song, never a crash
        m.keep(one); byte[] l = Files.readAllBytes(list.toPath()), p = Files.readAllBytes(place.toPath()); String start = text(state(one.songs, one.order, 0, 0, 0));
        for (int i = 0; i < l.length; i++) { byte[] bad = l.clone(); bad[i] ^= 1 << i % 8; Files.write(list.toPath(), bad); check(m.read() == null, "damaged list, byte " + i); Files.write(list.toPath(), Arrays.copyOf(l, i)); check(m.read() == null, "cut list, " + i); }
        Files.write(list.toPath(), l); for (int i = 0; i < p.length; i++) { byte[] bad = p.clone(); bad[i] ^= 1 << i % 8; Files.write(place.toPath(), bad); check(text(m.read()).equals(start), "damaged place, byte " + i); Files.write(place.toPath(), Arrays.copyOf(p, i)); check(text(m.read()).equals(start), "cut place, " + i); }
        for (int[] wrong : new int[][]{{3, 0, 0}, {-1, 0, 0}, {1, 2, 0}, {0, -1, 0}, {0, 0, -5}}) { m.read(); m.place(wrong[0], wrong[1], wrong[2]); check(text(m.read()).equals(start), "a place that is not in the list: " + Arrays.toString(wrong)); }
        m.keep(state(new long[]{1}, new int[]{4}, 0, 0, 0)); check(m.read() == null, "an order that points beside the list"); m.keep(state(new long[]{}, new int[]{}, 0, 0, 0)); check(m.read() == null, "an empty list");
        m.keep(one); m.forget(); check(m.read() == null && folder.list().length == 0, "forgotten"); m.keep(one); m.keep(state(new long[100_001], new int[1], 0, 0, 0)); check(m.read() == null, "a list without end is not kept, and the old one does not come back");
        // A long list: 20,000 songs
        long[] many = new long[20_000]; for (int i = 0; i < many.length; i++) many[i] = 1000 + i * 3L; int[] mixed = MusicRules.order(many.length, true, 77, 5); MusicMemory.State big = state(many, mixed, 12_345, 3, 1); long t = System.nanoTime(); m.keep(big); check(text(m.read()).equals(text(big)), "20,000 songs"); long ms = (System.nanoTime() - t) / 1_000_000; check(ms < 2000, "written and read in " + ms + " ms");
        // Songs that left the phone
        check(text(MusicMemory.without(one, new HashSet<>(Arrays.asList(70L, 71L, 72L, 1L << 40)))).equals(text(one)), "all there"); check(MusicMemory.without(one, new HashSet<>()) == null, "all gone");
        check(text(MusicMemory.without(one, new HashSet<>(Arrays.asList(70L, 72L)))).equals("[70, 72][1, 0] pos 1 next 0 at 83000"), "one beside it is gone: " + text(MusicMemory.without(one, new HashSet<>(Arrays.asList(70L, 72L)))));
        check(text(MusicMemory.without(one, new HashSet<>(Arrays.asList(72L, 1L << 40)))).equals("[72, " + (1L << 40) + "][0, 1] pos 1 next 0 at 0"), "the song itself is gone: the next one from its start"); check(text(MusicMemory.without(one, new HashSet<>(Arrays.asList(72L)))).equals("[72][0] pos 0 next 0 at 0"), "nothing after it is left: from the beginning");
        Random r = new Random(4); for (int round = 0; round < 20_000; round++) {
            int count = 1 + r.nextInt(7); long[] songs = new long[count]; for (int i = 0; i < count; i++) songs[i] = r.nextInt(9); int[] order = MusicRules.order(count, r.nextBoolean(), 0, round); order = Arrays.copyOf(order, 1 + r.nextInt(count));
            int pos = r.nextInt(order.length), next = r.nextInt(order.length - pos); MusicMemory.State s = state(songs, order, pos, next, 1 + r.nextInt(99)); Set<Long> there = new HashSet<>(); for (long i = 0; i < 9; i++) if (r.nextInt(3) > 0) there.add(i);
            String fast = text(MusicMemory.without(s, there)), slow = slow(s, there); if (!fast.equals(slow)) throw new AssertionError(text(s) + " with " + there + ": " + fast + " instead of " + slow);
        }
        n++; System.out.println(n + " music memory checks passed");
    }
}
