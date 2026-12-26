package org.genesis.preview;

import android.app.Activity;
import android.app.Fragment;
import android.app.FragmentManager;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.SystemClock;
import android.webkit.MimeTypeMap;
import android.webkit.ValueCallback;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Update 78: a website asks for a file ("Choose file"). The phone's own picker opens, and only what the owner picks there
 * goes to that page. It needs no permission. An invisible part of the activity waits for the answer.
 */
@SuppressWarnings("deprecation")
public final class WebUpload extends Fragment {
    private static final int REQUEST = 4078; private static final String TAG = "gen-web-upload"; private static final long LONGEST = 300_000L;
    private static ValueCallback<Uri[]> waiting; private static long since;

    /** True while the picker is open (for five minutes at most): the web window waits for it and must not be closed. */
    static boolean picking() { return waiting != null && SystemClock.elapsedRealtime() - since < LONGEST; }
    /** The page gets its answer; nothing chosen is an answer, too (without one the page could never ask again). */
    static void answer(Uri[] files) { ValueCallback<Uri[]> w = waiting; waiting = null; if (w != null) try { w.onReceiveValue(files); } catch (RuntimeException ignored) {} }

    static boolean ask(Activity a, ValueCallback<Uri[]> then, String[] accept, boolean many) {
        answer(null); waiting = then; since = SystemClock.elapsedRealtime();
        try {
            FragmentManager m = a.getFragmentManager(); Fragment f = m.findFragmentByTag(TAG);
            if (f == null) { f = new WebUpload(); m.beginTransaction().add(f, TAG).commitAllowingStateLoss(); m.executePendingTransactions(); }
            String[] types = types(accept); Intent i = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType(types.length == 1 ? types[0] : "*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, many);
            if (types.length > 1) i.putExtra(Intent.EXTRA_MIME_TYPES, types);
            f.startActivityForResult(i, REQUEST); return true;
        } catch (RuntimeException e) { answer(null); return false; }
    }
    /** What a page accepts ("image/*", ".pdf,.docx") as types the picker knows; anything unclear means every file. */
    static String[] types(String[] accept) {
        Set<String> out = new LinkedHashSet<>();
        if (accept != null) for (String all : accept) if (all != null) for (String one : all.split(",")) {
            String t = one.trim().toLowerCase(Locale.ROOT); if (t.isEmpty()) continue;
            if (t.startsWith(".")) t = MimeTypeMap.getSingleton().getMimeTypeFromExtension(t.substring(1));
            if (t == null || !t.matches("[a-z0-9.+*-]+/[a-z0-9.+*-]+")) return new String[] {"*/*"}; out.add(t);
        }
        return out.isEmpty() ? new String[] {"*/*"} : out.toArray(new String[0]);
    }

    @Override public void onActivityResult(int request, int result, Intent data) {
        if (request != REQUEST) return; if (result != Activity.RESULT_OK || data == null) { answer(null); return; }
        List<Uri> files = new ArrayList<>(); ClipData clip = data.getClipData();
        if (clip != null) for (int i = 0; i < clip.getItemCount(); i++) { Uri u = clip.getItemAt(i).getUri(); if (u != null) files.add(u); }
        if (files.isEmpty() && data.getData() != null) files.add(data.getData());
        files.removeIf(u -> !"content".equals(u.getScheme()));        // never a path into Gen's own files
        answer(files.isEmpty() ? null : files.toArray(new Uri[0]));
    }
}
