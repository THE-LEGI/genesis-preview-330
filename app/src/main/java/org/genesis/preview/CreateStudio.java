package org.genesis.preview;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.List;
import org.json.JSONObject;

/**
 * The "Create" tab (Update 31): start a creation, watch running jobs with live previews, browse the encrypted gallery
 * and manage picture models. Everything is built in code like the rest of GENESIS. The activity supplies the look
 * (colours, buttons, dialogs) and the creation flows that need the language model.
 */
final class CreateStudio {
    interface Host {
        int dp(int n); int bg(); int surface(); int text(); int secondary(); int accent(); int problem();
        Button button(String text, View.OnClickListener l); Button primary(String text, View.OnClickListener l);
        TextView label(String text, int size); android.graphics.drawable.Drawable card();
        AlertDialog.Builder dialog();
        EditText input(String hint);
        void problem(String message);
        void createDocument(); void createGame(); void createVideo(); void createTool(); void createApp();
        /** Update 77: change a program or app of hers by a wish, and read its code. */
        void improve(MediaVault.Item item); void showCode(MediaVault.Item item);
        void export(MediaVault.Item item);
        void openGame(MediaVault.Item item);
        void runTool(MediaVault.Item item);
        void importPictureModel();
        long totalRamMb();
    }

    private final Activity a; private final Host h;
    private final LinearLayout page; private final LinearLayout jobsBox, galleryBox, modelsBox;
    private MediaVault vault;
    private final StudioJobs.Listener listener;
    private boolean attached;
    private String galleryFilter = null;

    CreateStudio(Activity activity, Host host) {
        a = activity; h = host;
        page = new LinearLayout(a); page.setOrientation(LinearLayout.VERTICAL); page.setPadding(0, h.dp(4), 0, h.dp(24));
        TextView title = h.label(Lang.t("Create", "Erstellen"), 24); title.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        page.addView(title);
        TextView sub = h.label(Lang.t("Everything is made on this phone. Results are stored encrypted.", "Alles entsteht auf diesem Handy. Ergebnisse werden verschlüsselt gespeichert."), 13);
        sub.setTextColor(h.secondary()); page.addView(sub);

        GridLayout tiles = new GridLayout(a); tiles.setColumnCount(2); tiles.setUseDefaultMargins(false);
        tile(tiles, "🖼", Lang.t("Picture", "Bild"), Lang.t("Photo, art, anime", "Foto, Kunst, Anime"), v -> pictureDialog(null));
        tile(tiles, "📄", Lang.t("Document", "Dokument"), "Word · Excel · PowerPoint · PDF", v -> h.createDocument());
        tile(tiles, "🎮", Lang.t("Game", "Spiel"), Lang.t("Playable HTML5 game", "Spielbares HTML5-Spiel"), v -> h.createGame());
        tile(tiles, "♟", Lang.t("Chess", "Schach"), Lang.t("Play against Gen, offline", "Gegen Gen spielen, offline"), v -> ChessScreen.open(a));
        tile(tiles, "🎬", Lang.t("Video", "Video"), Lang.t("Slides, text, narration", "Folien, Text, Sprecher"), v -> h.createVideo());
        tile(tiles, "🛠", Lang.t("Program", "Programm"), Lang.t("She writes, tests and fixes it", "Sie schreibt, testet und repariert es"), v -> h.createTool());
        tile(tiles, "📱", Lang.t("Mini app", "Mini-App"), Lang.t("A page with its own interface", "Eine Seite mit eigener Oberfläche"), v -> h.createApp());
        tile(tiles, "⬇", Lang.t("Picture models", "Bildmodelle"), Lang.t("Download or import", Veil.text("0b242a203d693c491317490540435b35312720212c3d")), v -> modelsDialog());
        page.addView(tiles);

        page.addView(section(Lang.t("In progress", "In Arbeit")));
        jobsBox = new LinearLayout(a); jobsBox.setOrientation(LinearLayout.VERTICAL); page.addView(jobsBox);

        LinearLayout galleryHead = new LinearLayout(a); galleryHead.setGravity(Gravity.CENTER_VERTICAL);
        galleryHead.addView(section(Lang.t("Gallery", "Galerie")), new LinearLayout.LayoutParams(0, -2, 1));
        Button filter = h.button(Lang.t("All", "Alle"), null);
        filter.setOnClickListener(v -> {
            String[] kinds = {null, MediaVault.PICTURE, MediaVault.DOCUMENT, MediaVault.GAME, MediaVault.VIDEO, MediaVault.TOOL};
            String[] names = {Lang.t("All", "Alle"), Lang.t("Pictures", "Bilder"), Lang.t("Documents", "Dokumente"), Lang.t("Games", "Spiele"), "Videos", Lang.t("Tools", "Werkzeuge")};
            h.dialog().setTitle(Lang.t("Show", "Zeigen")).setItems(names, (d, i) -> { galleryFilter = kinds[i]; filter.setText(names[i]); refreshGallery(); }).show();
        });
        filter.setContentDescription(Lang.t("Filter gallery", "Galerie filtern"));
        galleryHead.addView(filter);
        page.addView(galleryHead);
        galleryBox = new LinearLayout(a); galleryBox.setOrientation(LinearLayout.VERTICAL); page.addView(galleryBox);
        modelsBox = new LinearLayout(a); modelsBox.setOrientation(LinearLayout.VERTICAL);

        listener = j -> a.runOnUiThread(() -> { if (attached) { refreshJobs(); if (j.finished()) refreshGallery(); } });
    }

    View view() { return page; }

    void attach(MediaVault vault) {
        this.vault = vault;
        if (!attached) { attached = true; StudioService.JOBS.listen(listener); }
        refreshJobs(); refreshGallery();
    }

    void detach() { attached = false; StudioService.JOBS.unlisten(listener); }

    private TextView section(String text) {
        TextView t = h.label(text, 17); t.setPadding(0, h.dp(18), 0, h.dp(6));
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        t.setAccessibilityHeading(true);
        return t;
    }

    private void tile(GridLayout grid, String icon, String title, String detail, View.OnClickListener l) {
        LinearLayout t = new LinearLayout(a); t.setOrientation(LinearLayout.VERTICAL); t.setPadding(h.dp(14), h.dp(12), h.dp(14), h.dp(12));
        t.setBackground(h.card()); t.setMinimumHeight(h.dp(88)); t.setClickable(true); t.setFocusable(true); t.setOnClickListener(l);
        TextView i = h.label(icon, 22); i.setPadding(0, 0, 0, 0); t.addView(i);
        TextView n = h.label(title, 15); n.setPadding(0, h.dp(2), 0, 0); t.addView(n);
        TextView d = h.label(detail, 12); d.setTextColor(h.secondary()); d.setPadding(0, 0, 0, 0); t.addView(d);
        t.setContentDescription(title + ". " + detail);
        GridLayout.LayoutParams p = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED, 1f), GridLayout.spec(GridLayout.UNDEFINED, 1f));
        p.width = 0; p.setMargins(h.dp(4), h.dp(4), h.dp(4), h.dp(4));
        grid.addView(t, p);
    }

    // ------------------------------------------------------------------------------------------ jobs

    void refreshJobs() {
        jobsBox.removeAllViews();
        List<StudioJobs.Job> jobs = StudioService.JOBS.snapshot();
        boolean any = false;
        for (int i = jobs.size() - 1; i >= 0; i--) {
            StudioJobs.Job j = jobs.get(i);
            if (j.finished() && System.currentTimeMillis() - j.finishedAt > 10 * 60 * 1000) continue;
            any = true; jobsBox.addView(jobCard(j));
        }
        if (!any) {
            TextView empty = h.label(Lang.t("Nothing is running. Pick something to create above.", "Gerade läuft nichts. Wähle oben, was entstehen soll."), 13);
            empty.setTextColor(h.secondary()); jobsBox.addView(empty);
        }
    }

    private View jobCard(StudioJobs.Job j) {
        LinearLayout c = new LinearLayout(a); c.setOrientation(LinearLayout.VERTICAL); c.setPadding(h.dp(12), h.dp(10), h.dp(12), h.dp(10)); c.setBackground(h.card());
        LinearLayout row = new LinearLayout(a); row.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = h.label(StudioService.kindLabel(j.kind) + (j.title.isEmpty() ? "" : " · " + j.title), 14);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        if (!j.finished()) {
            Button cancel = h.button(Lang.t("Cancel", "Abbrechen"), v -> StudioService.cancel(j.id));
            cancel.setMinWidth(0); cancel.setMinimumWidth(0); row.addView(cancel, new LinearLayout.LayoutParams(-2, -2));
        } else if (j.state == StudioJobs.State.DONE && !j.resultId.isEmpty()) {
            row.addView(h.button(Lang.t("Open", "Öffnen"), v -> open(j.resultId)), new LinearLayout.LayoutParams(-2, -2));
        }
        c.addView(row);
        if (j.state == StudioJobs.State.RUNNING) {
            ProgressBar bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
            bar.setIndeterminate(j.progress < 0); bar.setMax(1000); bar.setProgress(Math.round(Math.max(0, j.progress) * 1000));
            bar.setProgressTintList(android.content.res.ColorStateList.valueOf(h.accent()));
            c.addView(bar, new LinearLayout.LayoutParams(-1, h.dp(8)));
            long eta = j.etaSeconds(System.currentTimeMillis());
            TextView s = h.label(j.stage + (eta >= 0 ? Lang.t(" · about ", " · noch etwa ") + StudioJobs.duration(eta) : ""), 12);
            s.setTextColor(h.secondary()); s.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); c.addView(s);
            byte[] rgb = j.previewRgb;
            if (rgb != null) {
                Bitmap b = Bitmap.createBitmap(ImageEngine.argb(rgb, j.previewWidth, j.previewHeight), j.previewWidth, j.previewHeight, Bitmap.Config.ARGB_8888);
                ImageView img = new ImageView(a); img.setImageBitmap(b); img.setAdjustViewBounds(true); img.setScaleType(ImageView.ScaleType.FIT_CENTER);
                img.setContentDescription(Lang.t("Live preview of the picture", "Live-Vorschau des Bildes"));
                c.addView(img, new LinearLayout.LayoutParams(-1, h.dp(220)));
            }
        } else if (j.state == StudioJobs.State.QUEUED) {
            TextView s = h.label(Lang.t("Waiting…", "Wartet…"), 12); s.setTextColor(h.secondary()); c.addView(s);
        } else if (j.state == StudioJobs.State.FAILED) {
            TextView s = h.label(j.error, 13); s.setTextColor(h.problem()); c.addView(s);
            c.setBackground(problemCard());
        } else if (j.state == StudioJobs.State.CANCELLED) {
            TextView s = h.label(Lang.t("Cancelled.", "Abgebrochen."), 12); s.setTextColor(h.secondary()); c.addView(s);
        } else {
            TextView s = h.label(Lang.t("Ready", "Fertig") + " · " + StudioJobs.duration((j.finishedAt - j.startedAt) / 1000), 12); s.setTextColor(h.secondary()); c.addView(s);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.setMargins(0, h.dp(4), 0, h.dp(4)); c.setLayoutParams(lp);
        return c;
    }

    private android.graphics.drawable.Drawable problemCard() {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(0x262A1A4A); d.setCornerRadius(h.dp(14)); d.setStroke(h.dp(1), h.problem());
        return d;
    }

    // ------------------------------------------------------------------------------------------ gallery

    void refreshGallery() {
        galleryBox.removeAllViews();
        if (vault == null) return;
        List<MediaVault.Item> items;
        try { items = vault.list(galleryFilter); } catch (RuntimeException e) { h.problem(Lang.t("The gallery could not be opened.", "Die Galerie konnte nicht geöffnet werden.")); return; }
        if (items.isEmpty()) {
            TextView empty = h.label(Lang.t("Your creations will appear here.", "Deine Werke erscheinen hier."), 13);
            empty.setTextColor(h.secondary()); galleryBox.addView(empty); return;
        }
        GridLayout grid = new GridLayout(a); grid.setColumnCount(3);
        int shown = 0;
        for (MediaVault.Item it : items) {
            if (shown++ >= 60) break;
            grid.addView(thumb(it), thumbParams());
        }
        galleryBox.addView(grid);
    }

    private GridLayout.LayoutParams thumbParams() {
        GridLayout.LayoutParams p = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED, 1f), GridLayout.spec(GridLayout.UNDEFINED, 1f));
        p.width = 0; p.height = h.dp(116); p.setMargins(h.dp(3), h.dp(3), h.dp(3), h.dp(3));
        return p;
    }

    private View thumb(MediaVault.Item it) {
        FrameLayout f = new FrameLayout(a); f.setBackground(h.card()); f.setClickable(true); f.setFocusable(true);
        f.setContentDescription(kindName(it.kind) + ": " + it.title);
        String thumb = it.extra == null ? "" : it.extra.optString("thumb", "");
        if (!thumb.isEmpty()) {
            try {
                byte[] jpg = android.util.Base64.decode(thumb, android.util.Base64.DEFAULT);
                Bitmap b = BitmapFactory.decodeByteArray(jpg, 0, jpg.length);
                ImageView img = new ImageView(a); img.setImageBitmap(b); img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                img.setClipToOutline(true); img.setBackground(h.card());
                f.addView(img, new FrameLayout.LayoutParams(-1, -1));
            } catch (IllegalArgumentException ignored) {}
        } else {
            LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); box.setGravity(Gravity.CENTER); box.setPadding(h.dp(6), h.dp(6), h.dp(6), h.dp(6));
            box.addView(centered(h.label(icon(it.kind), 26)));
            TextView n = h.label(it.title, 12); n.setMaxLines(2); n.setEllipsize(android.text.TextUtils.TruncateAt.END); box.addView(centered(n));
            f.addView(box, new FrameLayout.LayoutParams(-1, -1));
        }
        f.setOnClickListener(v -> open(it.id));
        return f;
    }

    private TextView centered(TextView t) { t.setGravity(Gravity.CENTER); return t; }

    static String icon(String kind) {
        switch (kind) { case MediaVault.PICTURE: return "🖼"; case MediaVault.DOCUMENT: return "📄"; case MediaVault.GAME: return "🎮"; case MediaVault.VIDEO: return "🎬"; default: return "🧰"; }
    }

    static String kindName(String kind) {
        switch (kind) {
            case MediaVault.PICTURE: return Lang.t("Picture", "Bild"); case MediaVault.DOCUMENT: return Lang.t("Document", "Dokument");
            case MediaVault.GAME: return Lang.t("Game", "Spiel"); case MediaVault.VIDEO: return "Video"; default: return Lang.t("Tool", "Werkzeug");
        }
    }

    void open(String id) {
        if (vault == null) return;
        MediaVault.Item it;
        try { it = vault.meta(id); } catch (java.io.IOException e) { h.problem(Lang.t("This item is damaged or missing.", "Dieser Eintrag ist beschädigt oder fehlt.")); return; }
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(h.dp(16), h.dp(8), h.dp(16), 0);
        if (MediaVault.PICTURE.equals(it.kind)) {
            try {
                byte[] png = vault.readBytes(id, 64L * 1024 * 1024);
                BitmapFactory.Options o = new BitmapFactory.Options(); o.inSampleSize = 1;
                BitmapFactory.Options bounds = new BitmapFactory.Options(); bounds.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(png, 0, png.length, bounds);
                while (bounds.outWidth / o.inSampleSize > 2048 || bounds.outHeight / o.inSampleSize > 2048) o.inSampleSize *= 2;
                Bitmap b = BitmapFactory.decodeByteArray(png, 0, png.length, o);
                ImageView img = new ImageView(a); img.setImageBitmap(b); img.setAdjustViewBounds(true);
                img.setContentDescription(it.title);
                box.addView(img, new LinearLayout.LayoutParams(-1, -2));
            } catch (java.io.IOException | OutOfMemoryError e) { h.problem(Lang.t("The picture could not be opened.", "Das Bild konnte nicht geöffnet werden.")); return; }
        }
        JSONObject x = it.extra == null ? new JSONObject() : it.extra;
        StringBuilder info = new StringBuilder();
        if (!it.prompt.isEmpty()) info.append(it.prompt).append("\n\n");
        if (x.has("width")) info.append(x.optInt("width")).append(" × ").append(x.optInt("height")).append(" px");
        if (x.has("seed")) info.append(" · Seed ").append(x.optLong("seed"));
        if (x.has("seconds")) info.append(" · ").append(StudioJobs.duration(x.optLong("seconds")));
        info.append("\n").append(java.text.DateFormat.getDateTimeInstance().format(new java.util.Date(it.created))).append(" · ").append(size(it.bytes));
        TextView t = h.label(info.toString().trim(), 13); t.setTextIsSelectable(true); t.setTextColor(h.secondary()); box.addView(t);
        ScrollView sv = new ScrollView(a); sv.addView(box);

        AlertDialog.Builder d = h.dialog().setTitle(it.title).setView(sv);
        java.util.List<String> actions = new java.util.ArrayList<>(); java.util.List<Runnable> runs = new java.util.ArrayList<>();
        if (MediaVault.GAME.equals(it.kind)) { actions.add(Lang.t("Play", "Spielen")); runs.add(() -> h.openGame(it)); }
        if (MediaVault.TOOL.equals(it.kind)) { actions.add(Lang.t("Use", "Benutzen")); runs.add(() -> h.runTool(it)); }
        if (MediaVault.TOOL.equals(it.kind) || MediaVault.GAME.equals(it.kind) && it.extra != null && it.extra.optBoolean("app")) {
            actions.add(Lang.t("Change it…", "Ändern…")); runs.add(() -> h.improve(it));
            actions.add(Lang.t("Show the code", "Code zeigen")); runs.add(() -> h.showCode(it));
        }
        actions.add(Lang.t("Save to phone…", "Auf dem Handy speichern…")); runs.add(() -> h.export(it));
        if (MediaVault.PICTURE.equals(it.kind)) {
            actions.add(Lang.t("Upscale 2×", "2× vergrößern")); runs.add(() -> upscale(it, 2));
            actions.add(Lang.t("Same again (new seed)", "Nochmal (neuer Seed)")); runs.add(() -> again(it, false));
            actions.add(Lang.t("Change description…", "Beschreibung ändern…")); runs.add(() -> again(it, true));
        }
        actions.add(Lang.t("Rename…", "Umbenennen…")); runs.add(() -> rename(it));
        actions.add(Lang.t("Delete", "Löschen")); runs.add(() -> delete(it));
        AlertDialog dlg = d.setNegativeButton(Lang.t("Close", "Schließen"), null).create();
        LinearLayout acts = new LinearLayout(a); acts.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < actions.size(); i++) { final Runnable r = runs.get(i); acts.addView(h.button(actions.get(i), v -> { dlg.dismiss(); r.run(); })); }
        box.addView(acts);
        dlg.show();
    }

    static String size(long bytes) {
        if (bytes < 1024 * 1024) return Math.max(1, bytes / 1024) + " KB";
        return String.format(java.util.Locale.ROOT, "%.1f MB", bytes / 1048576.0);
    }

    private void rename(MediaVault.Item it) {
        EditText e = h.input(Lang.t("Name", "Name")); e.setText(it.title);
        h.dialog().setTitle(Lang.t("Rename", "Umbenennen")).setView(pad(e)).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null)
            .setPositiveButton(Lang.t("Save", "Speichern"), (d, w) -> {
                String name = e.getText().toString().trim();
                if (name.isEmpty()) return;
                try { vault.rename(it.id, name); refreshGallery(); } catch (java.io.IOException ex) { h.problem(Lang.t("Renaming failed.", "Umbenennen fehlgeschlagen.")); }
            }).show();
    }

    /** Deleting is immediate; a short undo window keeps a copy until it closes. */
    private void delete(MediaVault.Item it) {
        h.dialog().setTitle(Lang.t("Delete \u201c", "\u201e") + it.title + Lang.t("\u201d?", "\u201c löschen?"))
            .setMessage(Lang.t("It is removed from this phone for good.", "Es wird endgültig von diesem Handy entfernt."))
            .setNegativeButton(Lang.t("Cancel", "Abbrechen"), null)
            .setPositiveButton(Lang.t("Delete", "Löschen"), (d, w) -> { vault.delete(it.id); refreshGallery(); }).show();
    }

    private View pad(View v) { FrameLayout f = new FrameLayout(a); f.setPadding(h.dp(20), h.dp(8), h.dp(20), 0); f.addView(v); return f; }

    private void upscale(MediaVault.Item it, int factor) {
        ImageCatalog.Pack up = ImageCatalog.find(factor == 4 ? "upscaler-x4" : "upscaler-x2");
        if (!new ImageModels(StudioService.modelDir(a)).installed(up)) { offerDownload(up); return; }
        StudioService.UpscaleTask t = new StudioService.UpscaleTask(); t.itemId = it.id; t.factor = factor;
        started(StudioService.submit(a, StudioJobs.UPSCALE, it.title, t));
    }

    private void again(MediaVault.Item it, boolean edit) {
        JSONObject x = it.extra == null ? new JSONObject() : it.extra;
        StudioService.PictureTask t = new StudioService.PictureTask();
        t.prompt = it.prompt; t.packId = x.optString("pack", t.packId); t.modeId = x.optString("mode", t.modeId); t.styleId = x.optString("style", t.styleId); t.hires = x.optBoolean("hires");
        if (edit) pictureDialog(t); else started(StudioService.submit(a, StudioJobs.PICTURE, StudioService.title(t.prompt), t));
    }

    private void started(StudioJobs.Job j) {
        if (j == null) h.problem(Lang.t("Too many jobs are waiting. Let some finish first.", "Zu viele Aufträge warten. Lass erst einige fertig werden."));
        refreshJobs();
    }

    // ------------------------------------------------------------------------------------------ picture

    private static final String[] SIZES_EN = {"Portrait", "Square", "Landscape"}, SIZES_DE = {"Hochformat", "Quadrat", "Querformat"};

    void pictureDialog(StudioService.PictureTask preset) {
        ImageModels models = new ImageModels(StudioService.modelDir(a));
        java.util.List<ImageCatalog.Pack> packs = new java.util.ArrayList<>();
        for (ImageCatalog.Pack p : ImageCatalog.generators()) if (models.installed(p)) packs.add(p);
        for (ImageModels.Custom c : models.list()) { ImageCatalog.Pack p = models.packFor(c); if (p != null) packs.add(p); }
        if (packs.isEmpty()) {
            h.dialog().setTitle(Lang.t("First, a picture model", "Zuerst ein Bildmodell"))
                .setMessage(Lang.t("GENESIS paints pictures on this phone and needs a picture model once (2–8 GB, over Wi-Fi recommended).",
                    "GENESIS malt Bilder auf diesem Handy und braucht dafür einmal ein Bildmodell (2–8 GB, am besten über WLAN)."))
                .setNegativeButton(Lang.t("Later", "Später"), null).setPositiveButton(Lang.t("Choose model", "Modell wählen"), (d, w) -> modelsDialog()).show();
            return;
        }
        StudioService.PictureTask t = preset != null ? preset : new StudioService.PictureTask();
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(h.dp(20), h.dp(4), h.dp(20), 0);
        EditText prompt = h.input(Lang.t("Describe the picture", "Beschreibe das Bild")); prompt.setMinLines(3); prompt.setMaxLines(6); prompt.setText(t.prompt);
        prompt.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        box.addView(prompt);

        final ImageStyles.Style[] style = {ImageStyles.find(t.styleId)};
        Button styleButton = h.button(Lang.t("Style: ", "Stil: ") + style[0].label(), null);
        styleButton.setOnClickListener(v -> styleChooser(s -> { style[0] = s; styleButton.setText(Lang.t("Style: ", "Stil: ") + s.label()); }));
        box.addView(styleButton);

        String[] packNames = new String[packs.size()]; int packIndex = 0;
        for (int i = 0; i < packs.size(); i++) { packNames[i] = packs.get(i).label; if (packs.get(i).id.equals(t.packId)) packIndex = i; }
        final int[] pi = {packIndex};
        Button packButton = h.button(Lang.t("Model: ", "Modell: ") + packNames[pi[0]], null);
        packButton.setOnClickListener(v -> h.dialog().setTitle(Lang.t("Picture model", "Bildmodell")).setSingleChoiceItems(packNames, pi[0], (d, i) -> {
            pi[0] = i; packButton.setText(Lang.t("Model: ", "Modell: ") + packNames[i]); d.dismiss(); }).show());
        box.addView(packButton);

        final boolean[] quality = {"quality".equals(t.modeId)};
        Button mode = h.button("", null);
        Runnable modeText = () -> mode.setText(quality[0] ? Lang.t("Quality · slower, more detail", "Qualität · langsamer, mehr Details") : Lang.t("Fast · fewer steps", "Schnell · weniger Schritte"));
        modeText.run(); mode.setOnClickListener(v -> { quality[0] = !quality[0]; modeText.run(); }); box.addView(mode);

        final int[] size = {0};
        Button sizeButton = h.button(Lang.t("Format: ", "Format: ") + (Lang.german() ? SIZES_DE : SIZES_EN)[0], null);
        sizeButton.setOnClickListener(v -> { size[0] = (size[0] + 1) % 3; sizeButton.setText(Lang.t("Format: ", "Format: ") + (Lang.german() ? SIZES_DE : SIZES_EN)[size[0]]); });
        box.addView(sizeButton);

        // Resolution: 0 standard, 1 high (2× with new detail, "hires fix"), 2 / 4 sharpen with the ESRGAN upscaler.
        final int[] up = {t.hires ? 1 : t.upscale};
        Button upButton = h.button("", null);
        Runnable upText = () -> upButton.setText(Lang.t("Resolution: ", "Auflösung: ") + (up[0] == 0 ? Lang.t("standard", "Standard")
            : up[0] == 1 ? Lang.t("high · 2× with new detail (about 5× longer)", "hoch · 2× mit neuen Details (ca. 5× länger)")
            : Lang.t("sharpen ", "schärfen ") + up[0] + "×" + (up[0] == 2 ? Lang.t(" (fast way to high resolution)", " (schneller Weg zu hoher Auflösung)") : "")));
        upText.run(); upButton.setOnClickListener(v -> { up[0] = up[0] == 0 ? 1 : up[0] == 1 ? 2 : up[0] == 2 ? 4 : 0; upText.run(); }); box.addView(upButton);

        EditText avoid = h.input(Lang.t("Avoid (optional)", "Vermeiden (optional)")); avoid.setText(t.negative); box.addView(avoid);
        // Update 34: plain guidance for someone who has never used the app.
        TextView note = h.label(Lang.t(
            Veil.text("102d2f31733e3c5f1d16534c5d565b37292b69732a3b4c04040a184841476b652d373628275804001a400d435826262b3673283d49560a0b064850403465272b733d3b48560601035e565a67363a3c3f2c7f0d1f0b0a0058575d29226e2021262744154519054e474135203d653c2f734418130c0259565067242a303f3d200d5e161d1541564767282f37382c370d475d424503393e")
            + Veil.text("102d2f31732d3c48054507035913432837257f73283d54020d00024a13432e3126653e203d420416454c5e564c322422652320305903170c1f0d5c5267372b243f693c5f5603080142464767352b2a2325360156160c1458525867202a2c273a73421045190442475b34696e243d203e4c1a164905431347223d3b243f69234415111c1e48401867242021732f364e1316454c58415d29206e2a21693141190a0d422739")
            + "Tip: say who or what, where, the light and the mood. Write under \u201cAvoid\u201d what you do not want to see. A picture can take several minutes; you may leave the app meanwhile.",
            Veil.text("03243d65342c3b594c4524094340572f202069730f3a4a03170c0201136322362b2b7f691c5f02004919435714002029203d3a27eed20b0d090d5a5967222b3290ed3b410200074c7e475d2b696e24262a3b0d131706184440572f206e073a25374804450c1e4b465a232020202169165f01040a045e565a22376e6d003d3a41134504055913057f6e676b5943")
            + Veil.text("03243d65342c3b59560b000f45470e67242229363a73401f114921445d5022372486f7212144110007400d40513f302b293f2c736f1f090d095f1351242d3a2021693c491317490e4841f7fb2d2331363b737d13171a0343565a6b653d202b3c36411a00492e485246252027312627344818451f03431372283121367f69074413170c4c445d143420363036253f4818452b05415751352b6e363c3e3a48562e0618011361352c20653c2d365f56270519591d3e4d")
            + "Tipp: Schreib, wer oder was, wo, welches Licht und welche Stimmung. Unter \u201eVermeiden\u201c steht, was du nicht sehen willst. Ein Bild kann mehrere Minuten dauern; du kannst die App solange verlassen."), 12);
        note.setTextColor(h.secondary()); box.addView(note);
        TextView problem = h.label("", 13); problem.setTextColor(h.problem()); problem.setVisibility(View.GONE); box.addView(problem);
        ScrollView sv = new ScrollView(a); sv.addView(box);

        AlertDialog dlg = h.dialog().setTitle(Lang.t("New picture", "Neues Bild")).setView(sv)
            .setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).setPositiveButton(Lang.t("Create", "Erstellen"), null).create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            ImageCatalog.Pack p = packs.get(pi[0]);
            ImageStyles.Recipe r = ImageStyles.recipe(p, style[0], prompt.getText().toString(), avoid.getText().toString(), false);
            if (!r.allowed()) { problem.setText(r.refusal); problem.setVisibility(View.VISIBLE); return; }
            StudioService.PictureTask task = new StudioService.PictureTask();
            task.prompt = prompt.getText().toString().trim(); task.negative = avoid.getText().toString().trim(); task.styleId = style[0].id;
            task.packId = p.id; task.modeId = quality[0] ? "quality" : "fast";
            if (p.mode(task.modeId).id.equals(task.modeId) == false) task.modeId = p.modes.get(0).id;
            ImageCatalog.Mode m = p.mode(task.modeId);
            int longSide = Math.max(m.width, m.height), shortSide = Math.min(m.width, m.height);
            if (size[0] == 1) { int s = ((longSide + shortSide) / 2) / 64 * 64; task.width = s; task.height = s; }
            else if (size[0] == 2) { task.width = longSide; task.height = shortSide; }
            task.hires = up[0] == 1; task.upscale = up[0] == 1 ? 0 : up[0];
            if (task.hires && p.sdxl()) {
                // Not measured for SDXL on an 8 GB phone yet: offer the tested ESRGAN path instead.
                problem.setText(Lang.t("For SDXL models use \u201csharpen 2×\u201d; high resolution with new detail is available for SD 1.5 models.",
                    "Für SDXL-Modelle nimm \u201eschärfen 2×\u201c; hohe Auflösung mit neuen Details gibt es für SD-1.5-Modelle."));
                problem.setVisibility(View.VISIBLE); return;
            }
            // Update 34: a missing sharpener is fetched automatically; jobs run in order, so it is ready before the picture needs it.
            ImageCatalog.Pack sharpener = task.upscale > 0 ? ImageCatalog.find(task.upscale == 4 ? "upscaler-x4" : "upscaler-x2") : null;
            boolean fetch = sharpener != null && !models.installed(sharpener) && !downloading(sharpener);
            dlg.dismiss();
            if (fetch) {
                download(sharpener);
                android.widget.Toast.makeText(a, Lang.t("Downloading the sharpener first (", "Lade zuerst den Schärfer (") + ImageModels.gb(models.missingBytes(sharpener))
                    + Lang.t("), then the picture starts.", "), danach startet das Bild."), android.widget.Toast.LENGTH_LONG).show();
            }
            started(StudioService.submit(a, StudioJobs.PICTURE, StudioService.title(task.prompt), task));
        }));
        dlg.show();
    }

    interface StylePick { void picked(ImageStyles.Style s); }

    private void styleChooser(StylePick pick) {
        String[] groups = {ImageStyles.GENERAL, ImageStyles.CLASSICAL, ImageStyles.DARK, ImageStyles.MODERN, ImageStyles.ANIME};
        String[] names = {Lang.t("General", "Allgemein"), Lang.t(Veil.text("04292f362020304c1a454f4c48415b332c2d65323b27"), Veil.text("0c292f362020204e1e454f4c48415b332c3d263b2c7366030b1a18")), Lang.t("Dark & surreal", "Dunkel & surreal"),
            Lang.t(Veil.text("0a2a2a202127730b56040d194147142e292230203d214c020c0602"), Veil.text("0a2a2a202127730b56201b1b4c505c342020203d641a411a101a185f52402e2a20")), "Anime · Manga · Webtoon"};
        h.dialog().setTitle(Lang.t("Style group", "Stilgruppe")).setItems(names, (d, g) -> {
            List<ImageStyles.Style> list = ImageStyles.group(groups[g]);
            String[] labels = new String[list.size()];
            for (int i = 0; i < labels.length; i++) labels[i] = list.get(i).label() + (list.get(i).adult ? Veil.text("6787f965627178") : "");
            h.dialog().setTitle(names[g]).setItems(labels, (d2, i) -> pick.picked(list.get(i))).show();
        }).show();
    }

    // ------------------------------------------------------------------------------------------ models

    void modelsDialog() {
        ImageModels models = new ImageModels(StudioService.modelDir(a));
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(h.dp(16), h.dp(4), h.dp(16), 0);
        long ram = h.totalRamMb();
        AlertDialog[] holder = new AlertDialog[1];
        for (ImageCatalog.Pack p : ImageCatalog.PACKS) {
            LinearLayout c = new LinearLayout(a); c.setOrientation(LinearLayout.VERTICAL); c.setPadding(h.dp(12), h.dp(10), h.dp(12), h.dp(10)); c.setBackground(h.card());
            boolean installed = models.installed(p);
            c.addView(h.label(p.label, 15));
            TextView d = h.label(Lang.t(p.noteEn, p.noteDe) + "\n" + p.sizeText() + " · " + p.license
                + (installed ? Lang.t(" · installed", " · installiert") : ""), 12);
            d.setTextColor(h.secondary()); c.addView(d);
            if (ram > 0 && p.minRamMb > ram + 600) {
                TextView w = h.label(Lang.t("Needs more RAM than this phone has.", "Braucht mehr RAM, als dieses Handy hat."), 12); w.setTextColor(h.problem()); c.addView(w);
            } else if (installed) {
                c.addView(h.button(Lang.t("Remove", "Entfernen"), v -> h.dialog().setTitle(Lang.t("Remove ", "Entfernen: ") + p.label + "?")
                    .setNegativeButton(Lang.t("Cancel", "Abbrechen"), null)
                    .setPositiveButton(Lang.t("Remove", "Entfernen"), (x, y) -> { models.remove(p); if (holder[0] != null) holder[0].dismiss(); modelsDialog(); }).show()));
            } else {
                long missing = models.missingBytes(p);
                c.addView(h.primary(Lang.t("Download ", "Laden ") + ImageModels.gb(missing), v -> { if (holder[0] != null) holder[0].dismiss(); download(p); }));
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.setMargins(0, h.dp(4), 0, h.dp(4));
            box.addView(c, lp);
        }
        for (ImageModels.Custom own : models.list()) {
            LinearLayout c = new LinearLayout(a); c.setOrientation(LinearLayout.VERTICAL); c.setPadding(h.dp(12), h.dp(10), h.dp(12), h.dp(10)); c.setBackground(h.card());
            c.addView(h.label(own.label, 15));
            TextView d = h.label((own.family.equals("sdxl") ? "SDXL" : "SD 1.5") + " · " + ImageModels.gb(own.size) + Lang.t(" · own model", " · eigenes Modell")
                + (models.packFor(own) == null ? Lang.t("\nNeeds the matching built-in pack for its support files.", "\nBraucht das passende eingebaute Paket für die Zusatzdateien.") : ""), 12);
            d.setTextColor(h.secondary()); c.addView(d);
            c.addView(h.button(Lang.t("Remove", "Entfernen"), v -> { models.removeCustom(own.id); if (holder[0] != null) holder[0].dismiss(); modelsDialog(); }));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.setMargins(0, h.dp(4), 0, h.dp(4));
            box.addView(c, lp);
        }
        box.addView(h.button(Lang.t("Import own model (.safetensors)…", Veil.text("022c29203d2c200d3b0a0d09415f142e283e2a213d3a480400074c051d4726232b31362720420416408ead95")), v -> { if (holder[0] != null) holder[0].dismiss(); h.importPictureModel(); }));
        TextView note = h.label(Lang.t("Downloads come only from Hugging Face and are kept only when size and SHA-256 match exactly.",
            "Downloads kommen nur von Hugging Face und werden nur behalten, wenn Größe und SHA-256 genau stimmen."), 12);
        note.setTextColor(h.secondary()); box.addView(note);
        ScrollView sv = new ScrollView(a); sv.addView(box);
        holder[0] = h.dialog().setTitle(Lang.t("Picture models", "Bildmodelle")).setView(sv).setNegativeButton(Lang.t("Close", "Schließen"), null).create();
        holder[0].show();
    }

    private void offerDownload(ImageCatalog.Pack p) {
        h.dialog().setTitle(p.label).setMessage(Lang.t("Download now? ", "Jetzt laden? ") + ImageModels.gb(new ImageModels(StudioService.modelDir(a)).missingBytes(p)))
            .setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).setPositiveButton(Lang.t("Download", "Laden"), (d, w) -> download(p)).show();
    }

    /** True while a download of this pack is already waiting or running, so it is not queued twice. */
    private boolean downloading(ImageCatalog.Pack p) {
        for (StudioJobs.Job j : StudioService.JOBS.snapshot()) if (!j.finished() && StudioJobs.DOWNLOAD.equals(j.kind) && p.label.equals(j.title)) return true;
        return false;
    }

    private void download(ImageCatalog.Pack p) {
        StudioService.DownloadTask t = new StudioService.DownloadTask(); t.packId = p.id;
        started(StudioService.submit(a, StudioJobs.DOWNLOAD, p.label, t));
    }

    static int color(String hex) { return Color.parseColor(hex); }
}
