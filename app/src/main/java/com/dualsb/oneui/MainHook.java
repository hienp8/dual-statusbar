package com.dualsb.oneui;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.IXposedHookZygoteInit;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class MainHook implements IXposedHookLoadPackage, IXposedHookZygoteInit {
    @Override
    public void initZygote(StartupParam startupParam) {
        SpinnerHook.setModulePath(startupParam.modulePath);   // đường dẫn APK module, để nạp ảnh vòng xoay
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpp) {
        try {
            XposedBridge.log("[DualSB] nạp vào " + lpp.packageName + " | " + SysUiHook.frameworkInfo());
            if ("com.android.systemui".equals(lpp.packageName)) {
                SpinnerHook.install();                  // vòng xoay loading của chính SystemUI
                SysUiHook.install(lpp);
            } else if ("android".equals(lpp.packageName)) {
                HeightHook.install(lpp.classLoader);   // system_server: chỉnh inset thanh trạng thái
            } else if (!"com.dualsb.oneui".equals(lpp.packageName)) {
                SpinnerHook.install();                  // mọi ứng dụng khác được chọn trong scope LSPosed
            }
        } catch (Throwable t) {
            XposedBridge.log("[DualSB] handleLoadPackage: " + t);
        }
    }
}
