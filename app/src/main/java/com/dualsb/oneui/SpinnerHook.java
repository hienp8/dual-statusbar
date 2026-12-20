package com.dualsb.oneui;

import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.widget.ProgressBar;

import java.io.File;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XSharedPreferences;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * Thay vòng xoay "đang tải" (ProgressBar kiểu indeterminate hình tròn) bằng LogoSpinnerDrawable
 * trong mọi tiến trình nằm trong scope của module.
 *
 * Chỉ bắt được ProgressBar của framework. Vòng xoay do ứng dụng tự vẽ (Compose, Lottie, Material
 * CircularProgressIndicator, view tuỳ biến...) thì không can thiệp được.
 */
public final class SpinnerHook {
    private SpinnerHook() {}

    private static final String TAG = "[DualSB] spinner: ";
    private static final String PREF_FILE =
            "/data/user_de/0/com.dualsb.oneui/shared_prefs/com.dualsb.oneui_preferences.xml";

    private static boolean installed;
    private static String modulePath;
    private static XSharedPreferences xsp;
    private static long lastReload;
    private static boolean loggedPrefs;
    /** View đã xử lý (đã thay, hoặc không thay được) để khỏi thử lại mỗi lần đo lại. */
    private static final Map<ProgressBar, Boolean> DONE =
            Collections.synchronizedMap(new WeakHashMap<ProgressBar, Boolean>());

    static void setModulePath(String path) { modulePath = path; }

    public static synchronized void install() {
        if (installed) return;
        installed = true;
        if (modulePath == null) {
            XposedBridge.log(TAG + "không biết đường dẫn module, bỏ qua");
            return;
        }
        try {
            XposedHelpers.findAndHookMethod(ProgressBar.class, "onSizeChanged",
                    int.class, int.class, int.class, int.class, new XC_MethodHook() {
                        @Override protected void afterHookedMethod(MethodHookParam p) {
                            tryReplace((ProgressBar) p.thisObject);
                        }
                    });
            XposedHelpers.findAndHookMethod(ProgressBar.class, "setIndeterminate",
                    boolean.class, new XC_MethodHook() {
                        @Override protected void afterHookedMethod(MethodHookParam p) {
                            if (Boolean.TRUE.equals(p.args[0])) tryReplace((ProgressBar) p.thisObject);
                        }
                    });
            XposedHelpers.findAndHookMethod(ProgressBar.class, "setIndeterminateDrawable",
                    Drawable.class, new XC_MethodHook() {
                        @Override protected void afterHookedMethod(MethodHookParam p) {
                            Object d = p.args[0];
                            if (d == null || d instanceof LogoSpinnerDrawable) return;
                            ProgressBar pb = (ProgressBar) p.thisObject;
                            DONE.remove(pb);                       // ứng dụng vừa đặt drawable mới: xét lại
                            tryReplace(pb);
                        }
                    });
            XposedBridge.log(TAG + "đã hook ProgressBar");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "install: " + t);
        }
    }

    private static boolean enabled(int[] msOut) {
        try {
            long now = System.currentTimeMillis();
            if (xsp == null) {
                xsp = new XSharedPreferences(new File(PREF_FILE));
                lastReload = now;
            } else if (now - lastReload > 3000) {                  // đổi cài đặt có hiệu lực sau vài giây
                lastReload = now;
                if (xsp.hasFileChanged()) xsp.reload();
            }
            if (!loggedPrefs) {
                loggedPrefs = true;
                XposedBridge.log(TAG + "đọc cài đặt: " + (xsp.getFile().canRead()
                        ? "được" : "KHÔNG đọc được (dùng mặc định: bật)"));
            }
            msOut[0] = xsp.getInt(Config.SPIN_MS, 45);
            return xsp.getBoolean(Config.ENABLED, true) && xsp.getBoolean(Config.SPIN_ENABLED, true);
        } catch (Throwable t) {
            msOut[0] = 45;
            return true;
        }
    }

    private static void tryReplace(ProgressBar pb) {
        try {
            if (DONE.containsKey(pb)) return;
            if (!pb.isIndeterminate()) return;
            int w = pb.getWidth(), h = pb.getHeight();
            if (w <= 0 || h <= 0) return;
            // vòng xoay gần như vuông; thanh ngang (indeterminate horizontal) rất dẹt thì bỏ qua
            if (Math.max(w, h) > 1.6f * Math.min(w, h)) { DONE.put(pb, Boolean.TRUE); return; }
            Drawable old = pb.getIndeterminateDrawable();
            if (old == null || old instanceof LogoSpinnerDrawable) { DONE.put(pb, Boolean.TRUE); return; }

            int[] ms = new int[1];
            if (!enabled(ms)) return;                               // đang tắt: để nguyên, xét lại lần sau
            if (!LogoSpinnerDrawable.load(modulePath)) { DONE.put(pb, Boolean.TRUE); return; }

            DONE.put(pb, Boolean.TRUE);                             // đặt trước để không lặp qua hook setIndeterminateDrawable
            int iw = old.getIntrinsicWidth(), ih = old.getIntrinsicHeight();
            if (iw <= 0) iw = w;
            if (ih <= 0) ih = h;
            LogoSpinnerDrawable d = new LogoSpinnerDrawable(iw, ih, ms[0]);
            pb.setIndeterminateDrawable(d);
            // setIndeterminateDrawable không tự đặt lại khung vẽ và không tự chạy drawable mới
            d.setBounds(pb.getPaddingLeft(), pb.getPaddingTop(),
                    Math.max(pb.getPaddingLeft(), w - pb.getPaddingRight()),
                    Math.max(pb.getPaddingTop(), h - pb.getPaddingBottom()));
            if (old instanceof Animatable) { try { ((Animatable) old).stop(); } catch (Throwable ignored) {} }
            if (pb.isShown()) d.start();
            pb.invalidate();
        } catch (Throwable t) {
            // ví dụ Material CircularProgressIndicator từ chối drawable lạ: bỏ qua view này
            DONE.put(pb, Boolean.TRUE);
        }
    }
}
