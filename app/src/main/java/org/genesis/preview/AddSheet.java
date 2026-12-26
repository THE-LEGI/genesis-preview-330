package org.genesis.preview;

import android.annotation.SuppressLint;
import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Update 78: what the + beside the message field offers. Fifteen tiles in three groups, all seen at once: what Gen can
 * look at, what she can work on, and what she opens. Making new things lives on the Create page only.
 */
@SuppressLint("ViewConstructor")
final class AddSheet extends LinearLayout {
    static final int CAMERA = 0, PICTURE = 1, DOCUMENT = 2, RECORDING = 3, WEBSITE = 4, TOOLS = 5, TASKS = 6, JOB = 7, GOALS = 8, GALLERY = 9, MUSIC = 10, YOUTUBE = 11, GAMES = 12, FILES = 13, FOLDERS = 14;
    interface Pick { void pick(int what, View tile); }
    private static final int ACROSS = 3;
    private final Motion.Look k; private final Pick pick; private final boolean low;
    private LinearLayout line; private int inLine;

    AddSheet(Context c, Motion.Look k, Pick pick) {
        super(c); this.k = k; this.pick = pick; low = c.getResources().getConfiguration().screenHeightDp < 720;
        setOrientation(VERTICAL); setPadding(px(12), 0, px(12), 0);
        group(Lang.t("Show me something", "Zeig mir etwas"));
        tile(CAMERA, R.drawable.ic_camera, Lang.t("Camera", "Kamera"), Lang.t("I look at a photo you take now", "Ich sehe mir ein Foto an, das du jetzt machst"));
        tile(PICTURE, R.drawable.ic_image, Lang.t("Picture", "Bild"), Lang.t("I look at a picture of your phone", "Ich sehe mir ein Bild von deinem Handy an"));
        tile(DOCUMENT, R.drawable.ic_file_text, Lang.t("Document", "Dokument"), Lang.t("I read a document", "Ich lese ein Dokument"));
        tile(RECORDING, R.drawable.ic_ear, Lang.t("Recording", "Aufnahme"), Lang.t("I write down what is said in a sound or a video", "Ich schreibe auf, was in einem Ton oder Video gesagt wird"));
        tile(WEBSITE, R.drawable.ic_globe_simple, "Website", Lang.t("I open a website", "Ich öffne eine Website"));
        tile(TOOLS, R.drawable.ic_wrench, Lang.t("Media tools", "Medien"), Lang.t("Change a picture, a sound or a video", "Ein Bild, einen Ton oder ein Video ändern"));
        group(Lang.t("Give me work", "Gib mir Arbeit"));
        tile(TASKS, R.drawable.ic_list_checks, Lang.t("Task list", "Aufgaben"), Lang.t("I work through a list on my own", "Ich arbeite eine Liste allein ab"));
        tile(JOB, R.drawable.ic_hammer, Lang.t("Big job", "Großer Auftrag"), Lang.t("I split a big goal into steps", "Ich teile ein großes Ziel in Schritte"));
        tile(GOALS, R.drawable.ic_target, Lang.t("Learning goal", "Lernziel"), Lang.t("I learn about it by myself", "Ich lerne selbst etwas darüber"));
        group(Lang.t("Open", "Öffnen"));
        tile(GALLERY, R.drawable.ic_images, Lang.t("Gallery", "Galerie"), Lang.t("Pictures and videos of your phone", "Bilder und Videos deines Handys"));
        tile(MUSIC, R.drawable.ic_music_notes, Lang.t("Music", "Musik"), Lang.t("The songs on your phone", "Die Lieder auf deinem Handy"));
        tile(YOUTUBE, R.drawable.ic_youtube, "YouTube", "");
        tile(GAMES, R.drawable.ic_game_controller, Lang.t("Games", "Spiele"), Lang.t("Chess and Tic-Tac-Toe", "Schach und Tic-Tac-Toe"));
        tile(FILES, R.drawable.ic_folder, Lang.t("My files", "Meine Dateien"), Lang.t("What I have saved for you", "Was ich für dich gespeichert habe"));
        tile(FOLDERS, R.drawable.ic_folder_open, Lang.t("Folders", "Ordner"), Lang.t("The file app of your phone", "Die Datei-App deines Handys"));
    }
    private int px(float dp) { return Cards.px(getContext(), dp); }

    private void group(String name) { TextView t = Cards.group(getContext(), k, name); t.setPadding(px(6), px(getChildCount() == 0 ? low ? 2 : 6 : low ? 6 : 14), px(6), px(low ? 4 : 6)); addView(t); inLine = ACROSS; }

    private void tile(int what, int sign, String name, String more) {
        if (inLine == ACROSS) { line = new LinearLayout(getContext()); line.setBaselineAligned(false); addView(line, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)); inLine = 0; }
        LinearLayout v = new LinearLayout(getContext()); v.setOrientation(VERTICAL); v.setGravity(Gravity.CENTER); v.setMinimumHeight(px(low ? 60 : 74)); v.setPadding(px(4), px(low ? 6 : 10), px(4), px(low ? 6 : 8)); v.setBackground(Cards.touch(getContext(), k, k.raised, Cards.CARD));
        ImageView i;
        if (sign == R.drawable.ic_youtube) { i = new ImageView(getContext()); i.setImageResource(sign); i.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }      // the owner's wish: YouTube keeps its own red sign
        else i = Icons.view(getContext(), sign, k.accent, Icons.BIG);
        v.addView(i, new LayoutParams(px(Icons.BIG), px(Icons.BIG)));
        TextView t = Cards.text(getContext(), name, 13, k.text); t.setGravity(Gravity.CENTER); t.setMaxLines(2); t.setEllipsize(TextUtils.TruncateAt.END); t.setPadding(0, px(low ? 3 : 6), 0, 0); v.addView(t, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        v.setContentDescription(more.isEmpty() ? name : name + ". " + more); v.setFocusable(true); v.setTag(what); v.setOnClickListener(x -> pick.pick(what, x));
        LayoutParams lp = new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f); lp.setMargins(px(4), px(4), px(4), px(4)); line.addView(v, lp); inLine++;
    }
}
