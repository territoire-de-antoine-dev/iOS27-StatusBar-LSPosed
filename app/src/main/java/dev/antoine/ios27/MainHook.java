package dev.antoine.ios27;

import android.content.res.Resources;
import android.graphics.drawable.Drawable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class MainHook implements IXposedHookLoadPackage {

    /** Logue les noms de ressources d'icônes vues dans SystemUI (LSPosed > Journaux). */
    static final boolean DEBUG_LOG_NAMES = true;

    static final int NONE = 0, SIGNAL = 1, WIFI = 2, BATTERY = 3;
    private static final Pattern DIGITS = Pattern.compile("(\\d+)(?!.*\\d)");
    private final Map<Integer, int[]> cache = new HashMap<>();
    private final Set<String> logged = new HashSet<>();

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpp) {
        if (!"com.android.systemui".equals(lpp.packageName)) return;
        try {
            Class<?> impl = XposedHelpers.findClass("android.content.res.ResourcesImpl", lpp.classLoader);
            XposedBridge.hookAllMethods(impl, "loadDrawable", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        Drawable r = replace(param);
                        if (r != null) param.setResult(r);
                    } catch (Throwable t) {
                        XposedBridge.log("[iOS27] " + t);
                    }
                }
            });
            XposedBridge.log("[iOS27] hook installé dans SystemUI");
        } catch (Throwable t) {
            XposedBridge.log("[iOS27] échec hook: " + t);
        }
    }

    private Drawable replace(XC_MethodHook.MethodHookParam param) {
        Object[] a = param.args;
        Resources res = null;
        Integer id = null;
        for (Object o : a) {
            if (o instanceof Resources && res == null) res = (Resources) o;
            else if (o instanceof Integer && id == null) id = (Integer) o;
        }
        if (res == null || id == null || (id >>> 24) != 0x7f) return null;
        Drawable orig = (Drawable) param.getResult();

        int[] k;
        synchronized (cache) {
            k = cache.get(id);
            if (k == null) {
                String name;
                try { name = res.getResourceEntryName(id); } catch (Throwable t) { name = ""; }
                k = classify(name);
                cache.put(id, k);
                if (DEBUG_LOG_NAMES && name.toLowerCase(Locale.ROOT).matches(".*(stat_sys|signal|wifi|battery|bluetooth|airplane|alarm|location|zen|dnd|hotspot|vpn|nfc|mute|vibrate).*")
                        && logged.add(name)) {
                    int w = orig != null ? orig.getIntrinsicWidth() : -1;
                    int h = orig != null ? orig.getIntrinsicHeight() : -1;
                    XposedBridge.log("[iOS27] res=" + name + " kind=" + k[0] + " hint=" + k[1] + " size=" + w + "x" + h);
                }
            }
        }
        if (k[0] == NONE) return null;

        float d = res.getDisplayMetrics().density;
        if (orig != null && orig.getIntrinsicWidth() > 48 * d) return null; // pas une icône de barre d'état

        Ios.ensureReceiver((android.content.Context) XposedHelpers.callStaticMethod(
                XposedHelpers.findClass("android.app.ActivityThread", null), "currentApplication"));

        switch (k[0]) {
            case SIGNAL: return new Ios.Signal(d, k[1]);
            case WIFI: return new Ios.Wifi(d, k[1]);
            case BATTERY: return new Ios.Battery(d);
        }
        return null;
    }

    private static int[] classify(String name) {
        String s = name.toLowerCase(Locale.ROOT);
        int hint = -1;
        Matcher m = DIGITS.matcher(s);
        if (m.find()) {
            try { hint = Integer.parseInt(m.group(1)); } catch (Exception ignored) { }
        }
        if (s.contains("wifi")) {
            if (s.contains("off") || s.contains("hotspot") || s.contains("tether") || s.contains("calling")
                    || s.contains("slash") || s.contains("qs_") || s.contains("tile")) return new int[]{NONE, -1};
            if (s.startsWith("stat_sys_wifi") || s.contains("wifi_signal")) return new int[]{WIFI, hint};
            return new int[]{NONE, -1};
        }
        if (s.contains("battery")) {
            if (s.startsWith("stat_sys_battery") || s.startsWith("ic_battery") || s.startsWith("battery_")
                    || s.startsWith("stat_sys_charging")) return new int[]{BATTERY, -1};
            return new int[]{NONE, -1};
        }
        if (s.contains("signal")) {
            if (s.contains("airplane") || s.contains("roam") || s.contains("qs_") || s.contains("tile")
                    || s.contains("satellite") || s.contains("sat_")) return new int[]{NONE, -1};
            if (s.startsWith("stat_sys_signal") || s.startsWith("ic_signal") || s.contains("mobile_signal")
                    || s.contains("phone_signal") || s.contains("signal_strength")) return new int[]{SIGNAL, hint};
        }
        return new int[]{NONE, -1};
    }
}
