#!/usr/bin/env python3
"""Update 71: pages stay clear of the phone's bars, drawn keys, look before saving, the largest picture, the pen for a new chat."""
import os
ROOT=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
def read(*parts): return open(os.path.join(ROOT,*parts),encoding='utf-8').read()
J=('app','src','main','java','org','genesis','preview')
VIEW=read(*J,'Viewer.java');VR=read(*J,'ViewerRules.java');MAIN=read(*J,'MainActivity.java');KEY=read(*J,'GenKey.java');ICON=read(*J,'GenIcon.java');GAL=read(*J,'GalleryScreen.java');BOX=read(*J,'Sandbox.java');CI=read('.github','workflows','android-build.yml')
n=0
def ok(c,name):
    global n
    assert c,name
    n+=1
ok('static void clear(final View content) {' in VIEW and 'android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout() | android.view.WindowInsets.Type.ime()' in VIEW,'full-screen pages keep clear of the navigation keys, the status bar, the camera cut-out and the keyboard')
ok('        immerse(w);\n        clear(content);' in VIEW,'every page of the viewer gets this, the video player included')
ok('v.setPadding(l0 + l, t0 + t, r0 + r, b0 + b); return in;' in VIEW,'the page keeps its own padding as well')
ok('Viewer.clear(box);' in BOX,'the game window too')
ok('GenKey v = new GenKey(a); v.setText(text);' in VIEW and 'case "✕": return GenIcon.CLOSE;' in KEY and 'case "⬇": return GenIcon.DOWNLOAD;' in KEY and 'case "📁": return GenIcon.FOLDER;' in KEY,'the keys of the viewer are drawn signs')
for word in ('DOWNLOAD = 22','FOLDER = 23','READ = 24','SHARE = 25','INFO = 26','EYE = 27'):
    ok(word in ICON,'the sign set has: '+word)
ok('TextView t = new GenKey(a); t.setText(text);' in GAL and '"🖼' not in GAL,'the gallery uses the drawn signs')
ok('@Override public void setSingleLine(boolean one) { int s = sign; boolean a = alone; super.setSingleLine(one); sign = s; alone = a; }' in KEY,'a key keeps its drawn sign when it becomes a single line (Android sets the text again then)')
ok('if (media && !k.isEmpty() && ViewerRules.fresh(touched[0], android.os.SystemClock.elapsedRealtime())) {' in VIEW and 'if ("image".equals(k)) picture(a, h, fileUrl, shown, save); else watch(a, h, fileUrl, k, shown, page, save);' in VIEW,'a tapped site download opens first; its download key saves')
ok('} else askSave(a, h, fileUrl, m, length, agent, page, media);' in VIEW and 'preview && !k.isEmpty() ? Lang.t("Open first", "Erst ansehen") : null, look);' in VIEW,'any other file still asks, with "Open first" for media')
STUDIO=read(*J,'StudioService.java')
ok('final TextView sharp = chip(a, h, "4K", Color.WHITE);' in VIEW and 'sharp.setOnClickListener(v -> sharpen(a, h, showing[0], title, agent));' in VIEW,'the picture view has a 4K key')
ok('static void sharpen(final Activity a, final Host h, final String url, final String title, final String agent) {' in VIEW and 'ImageCatalog.find(factor == 4 ? "upscaler-x4" : "upscaler-x2")' in VIEW and 'if (models.installed(pack)) { start(false); return; }' in VIEW and VIEW.index('if (models.installed(pack)) { start(false); return; }')<VIEW.index('w.ask(pack.label, '),'it uses the module the studio already has and asks before the one download')
ok(VIEW.index('load = StudioService.submit(a, StudioJobs.DOWNLOAD, pack.label, dl);')<VIEW.index('StudioService.submit(a, StudioJobs.UPSCALE, t.name, t);'),'the module download and the sharpening are queued one after the other')
ok('byte[] data; String name, from;' in STUDIO and 'byte[] png = web ? t.data : vault.readBytes(t.itemId, 64L * 1024 * 1024); t.data = null;' in STUDIO,'the studio job takes a website picture')
ok('if (!allowed(at)) return null;' in VIEW and 'if (code != 200) return null;' in VIEW,'the fetch keeps the guards: HTTPS, no home network, no walls')
ok('PictureSaver.Saved kept = PictureSaver.save(this, tmp, base + "-" + out.width + "x" + out.height + ".png", "image/png", String.valueOf(t.from));' in STUDIO and 'Create → Gallery' not in VIEW,'the sharpened picture is saved like a download, not in the Create gallery')
ok('static int sharpenFactor(int width, int height) {' in VR,'the factor is a tested rule')
ok('row.setOnClickListener(v -> {' in VIEW and 'else watch(a, h, u, kind, shown, page, download, listen, sound);' in VIEW,'a listed video or sound opens in the player first; only the arrow saves')
ok('static String largest(String url, String agent, String page) {' in VIEW and 'if (size > 0 && size >= own) { best = guess; break; }' in VIEW,'a larger version is used only when the website really has it and it is not smaller')
ok('String at = largest(fileUrl, agent, page); int hops = 0;' in VIEW and 'final String big = largest(url, agent, null);' in VIEW,'the largest version is shown and saved')
ok('static java.util.List<String> bigger(String url) {' in VR,'the guesses are plain rules that are tested')
ok('fresh=button("✒️",v->newChat());fresh.setContentDescription("New chat");' in MAIN and '✎' not in MAIN,'the new-chat key carries the pen of the chess name key')
ok('if (code == 402) problem' in VIEW and 'else if (code == 401 || code == 403) problem' in VIEW,'payment and sign-in walls stay respected')
JS=read('app','src','main','assets','viewer_files.js')
ok('function DLICON(names){' in JS and "else if(ICON||a.hasAttribute('download')||" in JS,'a download icon counts like the word download')
ok('more_vert' not in JS and 'ellipsis' not in JS,'three dots alone are a menu, not a download sign')
ok('node host-tests/download_icon_test.js' in CI,'the icon names are tested on GitHub')
ok('scripts/host-tests.sh' in CI,'this test runs on GitHub')
print('PASS update71',n,'checks')
