package dev.antoine.ios27;

import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.ImageView;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class MainHook implements IXposedHookLoadPackage {

    /** Logue les noms de ressources / classes d'icônes vus dans SystemUI (LSPosed > Journaux). */
    static final boolean DEBUG_LOG_NAMES = true;

    static final int NONE = 0, SIGNAL = 1, WIFI = 2, BATTERY = 3, BT = 4, LOC = 5;
    private static final Pattern DIGITS = Pattern.compile("(\\d+)(?!.*\\d)");
    private final Map<Integer, int[]> cache = new HashMap<>();
    private final Set<String> logged = new HashSet<>();
    private final Set<Class<?>> hookedDraw = new HashSet<>();
    private final Map<Drawable, Integer> kinds = Collections.synchronizedMap(new WeakHashMap<Drawable, Integer>());
    private final Map<Drawable, Ios.Base> mine = Collections.synchronizedMap(new WeakHashMap<Drawable, Ios.Base>());
    private int levelLogs = 0;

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
            XposedHelpers.findAndHookMethod(ImageView.class, "setImageDrawable", Drawable.class, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        onSetDrawable((ImageView) param.thisObject, (Drawable) param.args[0]);
                    } catch (Throwable t) {
                        XposedBridge.log("[iOS27] " + t);
                    }
                }
            });
            XposedBridge.log("[iOS27] hook installé dans SystemUI (v0.2)");
        } catch (Throwable t) {
            XposedBridge.log("[iOS27] échec hook: " + t);
        }
    }

    // ---------- Drawables custom (signal mobile, batterie) ----------

    private static String idName(View v) {
        try {
            if (v.getId() != View.NO_ID) return v.getResources().getResourceEntryName(v.getId());
        } catch (Throwable ignored) { }
        return "";
    }

    private void onSetDrawable(ImageView v, Drawable d) {
        if (d == null) return;
        String cn = d.getClass().getName();
        if (cn.startsWith("android.")) return;
        String lc = cn.toLowerCase(Locale.ROOT);
        String vid = idName(v);
        String lv = vid.toLowerCase(Locale.ROOT);
        boolean bat = lc.contains("battery") || lv.contains("battery");
        boolean sig = !lc.contains("wifi") && !lv.contains("wifi") && (lc.contains("signal") || lv.contains("signal"));
        if (!bat && !sig) return;
        int kind = bat ? BATTERY : SIGNAL;
        if (DEBUG_LOG_NAMES && logged.add(cn + "|" + vid)) {
            XposedBridge.log("[iOS27] drawableClass=" + cn + " view=" + vid + " kind=" + kind
                    + " size=" + d.getIntrinsicWidth() + "x" + d.getIntrinsicHeight());
        }
        kinds.put(d, kind);
        hookDraw(d.getClass());
    }

    private void hookDraw(Class<?> cls) {
        synchronized (hookedDraw) {
            Class<?> c = cls;
            while (c != null && c != Drawable.class && c != Object.class) {
                try {
                    Method m = c.getDeclaredMethod("draw", Canvas.class);
                    if (!hookedDraw.add(c)) return;
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            try {
                                if (drawMine((Drawable) param.thisObject, (Canvas) param.args[0])) param.setResult(null);
                            } catch (Throwable t) {
                                XposedBridge.log("[iOS27] draw: " + t);
                            }
                        }
                    });
                    XposedBridge.log("[iOS27] draw() hooké dans " + c.getName());
                    return;
                } catch (NoSuchMethodException e) {
                    c = c.getSuperclass();
                }
            }
        }
    }

    private boolean drawMine(Drawable orig, Canvas canvas) {
        Integer k = kinds.get(orig);
        if (k == null) return false;
        Ios.Base m = mine.get(orig);
        if (m == null) {
            float dens = Resources.getSystem().getDisplayMetrics().density;
            m = (k == BATTERY) ? new Ios.Battery(dens) : new Ios.Signal(dens, -1);
            mine.put(orig, m);
            Ios.ensureReceiver((android.content.Context) XposedHelpers.callStaticMethod(
                    XposedHelpers.findClass("android.app.ActivityThread", null), "currentApplication"));
        }
        m.setBounds(orig.getBounds());
        m.alpha = orig.getAlpha();
        if (k == SIGNAL) {
            int raw = orig.getLevel();
            int nl = (raw >> 8) & 0xff, l = raw & 0xff;
            int bars;
            if (nl > 1) bars = Math.round(l * 4f / (nl - 1)); else bars = Math.min(4, raw);
            m.level = Math.max(0, Math.min(4, bars));
            if (DEBUG_LOG_NAMES && levelLogs++ < 12) XposedBridge.log("[iOS27] signal rawLevel=" + raw + " -> bars=" + m.level);
        }
        Drawable.Callback cb = orig.getCallback();
        if (cb instanceof ImageView) {
            ImageView iv = (ImageView) cb;
            ColorStateList tl = iv.getImageTintList();
            if (tl != null) m.color = tl.getDefaultColor();
            if (iv.getColorFilter() != null) m.filter = iv.getColorFilter();
        }
        ColorFilter cf = orig.getColorFilter();
        if (cf != null) m.filter = cf;
        m.draw(canvas);
        return true;
    }

    // ---------- Drawables issus de ressources (Wi-Fi, Bluetooth, localisation) ----------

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
            case BT: return new Ios.Bt(d);
            case LOC: return new Ios.Loc(d);
        }
        return null;
    }

    private static int[] classify(String name) {
        String s = name.toLowerCase(Locale.ROOT);
        if (s.startsWith("px_")) s = s.substring(3);
        int hint = -1;
        Matcher m = DIGITS.matcher(s);
        if (m.find()) {
            try { hint = Integer.parseInt(m.group(1)); } catch (Exception ignored) { }
        }
        if (s.contains("quick_panel") || s.contains("qs_") || s.contains("tile") || s.contains("secure")
                || s.contains("airplane")) return new int[]{NONE, -1};
        if (s.contains("wifi")) {
            if (s.contains("off") || s.contains("hotspot") || s.contains("tether") || s.contains("calling")
                    || s.contains("slash") || s.contains("direct")) return new int[]{NONE, -1};
            if (s.startsWith("stat_sys_wifi") || s.startsWith("ic_wifi") || s.contains("wifi_signal"))
                return new int[]{WIFI, hint};
            return new int[]{NONE, -1};
        }
        if (s.startsWith("stat_sys") && s.contains("bluetooth")) return new int[]{BT, -1};
        if (s.startsWith("ic_location") || s.startsWith("stat_sys_location")) return new int[]{LOC, -1};
        if (s.contains("battery")) {
            if (s.startsWith("stat_sys_battery") || s.startsWith("ic_battery") || s.startsWith("battery_"))
                return new int[]{BATTERY, -1};
            return new int[]{NONE, -1};
        }
        if (s.contains("signal")) {
            if (s.contains("roam") || s.contains("satellite") || s.contains("sat_")) return new int[]{NONE, -1};
            if (s.startsWith("stat_sys_signal") || s.startsWith("ic_signal") || s.contains("mobile_signal")
                    || s.contains("phone_signal") || s.contains("signal_strength")) return new int[]{SIGNAL, hint};
        }
        return new int[]{NONE, -1};
    }
}
