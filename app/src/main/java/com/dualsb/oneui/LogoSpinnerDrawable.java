package com.dualsb.oneui;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Vòng xoay "đang tải" bằng chuỗi ảnh logo. Ảnh nằm trong assets/spin/ của chính APK module và được nạp
 * một lần cho mỗi tiến trình (các Drawable chia sẻ chung bitmap, mỗi cái chỉ giữ chỉ số khung hình riêng).
 * Implements Animatable nên ProgressBar tự gọi start()/stop() khi hiện/ẩn.
 */
public final class LogoSpinnerDrawable extends Drawable implements Animatable, Runnable {
    /** Thứ tự phát 20 bước, trỏ vào 10 ảnh duy nhất f00..f09 (giữ đúng thứ tự của bộ semc_spinner gốc). */
    private static final int[] SEQ = {0, 1, 2, 3, 4, 5, 6, 7, 8, 0, 9, 1, 2, 9, 3, 4, 5, 6, 7, 8};
    private static final int UNIQUE = 10;

    private static volatile Bitmap[] frames;
    private static boolean loadFailed;

    /** Nạp ảnh từ APK module. Trả về false nếu không đọc được (khi đó không thay gì cả). */
    static synchronized boolean load(String modulePath) {
        if (frames != null) return true;
        if (loadFailed || modulePath == null) return false;
        Bitmap[] out = new Bitmap[UNIQUE];
        try (ZipFile zip = new ZipFile(modulePath)) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            for (int i = 0; i < UNIQUE; i++) {
                ZipEntry e = zip.getEntry(String.format("assets/spin/f%02d.png", i));
                if (e == null) throw new java.io.FileNotFoundException("f" + i);
                try (InputStream in = zip.getInputStream(e)) {
                    out[i] = BitmapFactory.decodeStream(in, null, o);
                }
                if (out[i] == null) throw new java.io.IOException("decode f" + i);
            }
        } catch (Throwable t) {
            loadFailed = true;
            de.robv.android.xposed.XposedBridge.log("[DualSB] spinner: không nạp được ảnh: " + t);
            return false;
        }
        frames = out;
        return true;
    }

    static boolean ready() { return frames != null; }

    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final RectF dst = new RectF();
    private final int iw, ih;
    private final long frameMs;
    private int step;
    private boolean running;

    /** iw/ih: kích thước mặc định của vòng xoay gốc (để bố cục của ứng dụng không bị thay đổi). */
    LogoSpinnerDrawable(int iw, int ih, int frameMs) {
        this.iw = iw;
        this.ih = ih;
        this.frameMs = Math.max(15, Math.min(200, frameMs));
    }

    @Override public int getIntrinsicWidth() { return iw; }
    @Override public int getIntrinsicHeight() { return ih; }

    @Override
    public void draw(Canvas c) {
        Bitmap[] f = frames;
        if (f == null) return;
        Rect b = getBounds();
        if (b.isEmpty()) return;
        float side = Math.min(b.width(), b.height());           // giữ ảnh vuông, căn giữa
        float cx = b.exactCenterX(), cy = b.exactCenterY();
        dst.set(cx - side / 2f, cy - side / 2f, cx + side / 2f, cy + side / 2f);
        c.drawBitmap(f[SEQ[step]], null, dst, paint);
    }

    // ------------------------------------------------------------------ Animatable
    @Override public void start() {
        if (running) return;
        running = true;
        scheduleSelf(this, SystemClock.uptimeMillis() + frameMs);
    }

    @Override public void stop() {
        running = false;
        unscheduleSelf(this);
    }

    @Override public boolean isRunning() { return running; }

    @Override public void run() {
        if (!running) return;
        step = (step + 1) % SEQ.length;
        invalidateSelf();
        scheduleSelf(this, SystemClock.uptimeMillis() + frameMs);
    }

    @Override public boolean setVisible(boolean visible, boolean restart) {
        boolean changed = super.setVisible(visible, restart);
        if (!visible) unscheduleSelf(this);
        else if (running) {
            unscheduleSelf(this);
            scheduleSelf(this, SystemClock.uptimeMillis() + frameMs);
        }
        return changed;
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
