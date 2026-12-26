package org.genesis.preview;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Bitmap;
import android.view.Display;
import java.io.ByteArrayOutputStream;

/**
 * Update 35: one small picture of the screen for the on-device vision model, only when the owner switched
 * "screen pictures" on. Android 11 or newer. Apps that protect their windows (banking and similar) come out
 * black by Android's own rule. The picture is scaled down, encrypted at once and never leaves the phone.
 */
@android.annotation.TargetApi(30)
final class ScreenShots {
    private ScreenShots() {}

    /** @param still asked when the picture is there, before it is kept: the owner may have gone on to a page that is none of her business */
    static void take(final AccessibilityService service, final String app, final java.util.function.BooleanSupplier still) {
        try {
            service.takeScreenshot(Display.DEFAULT_DISPLAY, service.getMainExecutor(), new AccessibilityService.TakeScreenshotCallback() {
                @Override public void onSuccess(AccessibilityService.ScreenshotResult result) {
                    android.hardware.HardwareBuffer buffer = result.getHardwareBuffer();
                    try {
                        Bitmap hard = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                        if (hard == null) return;
                        Bitmap soft = hard.copy(Bitmap.Config.ARGB_8888, false);
                        hard.recycle();
                        if (soft == null) return;
                        int[] size = VisionPolicy.fit(soft.getWidth(), soft.getHeight(), ScreenPolicy.PICTURE_SIDE);
                        Bitmap small = Bitmap.createScaledBitmap(soft, size[0], size[1], true);
                        if (small != soft) soft.recycle();
                        if (!still.getAsBoolean()) { small.recycle(); return; }
                        ByteArrayOutputStream out = new ByteArrayOutputStream();
                        small.compress(Bitmap.CompressFormat.JPEG, 78, out);
                        small.recycle();
                        ScreenInbox.addPicture(service, app, System.currentTimeMillis() / 1000, out.toByteArray());
                    } catch (RuntimeException | OutOfMemoryError ignored) {
                    } finally { buffer.close(); }
                }
                @Override public void onFailure(int errorCode) {}
            });
        } catch (RuntimeException ignored) {}
    }
}
