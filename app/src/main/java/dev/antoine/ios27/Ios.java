package dev.antoine.ios27;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/** Icônes dessinées façon iOS 27 (proportions relevées sur la capture fournie). */
final class Ios {
    static final Set<Base> LIVE = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<Base, Boolean>()));
    static volatile int batLevel = 100;
    static volatile boolean charging = false, saver = false;
    private static boolean registered = false;
    private static final Handler UI = new Handler(Looper.getMainLooper());

    static synchronized void ensureReceiver(Context c) {
        if (registered || c == null) return;
        registered = true;
        final PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        BroadcastReceiver r = new BroadcastReceiver() {
            @Override public void onReceive(Context ctx, Intent i) {
                if (Intent.ACTION_BATTERY_CHANGED.equals(i.getAction())) readBattery(i);
                if (pm != null) saver = pm.isPowerSaveMode();
                invalidateAll();
            }
        };
        IntentFilter f = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
        Intent sticky = c.registerReceiver(r, f);
        if (sticky != null) readBattery(sticky);
        if (pm != null) saver = pm.isPowerSaveMode();
    }

    private static void readBattery(Intent i) {
        int l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 100);
        int s = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        batLevel = Math.max(0, Math.min(100, l * 100 / Math.max(1, s)));
        int st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
                || i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
    }

    private static void invalidateAll() {
        final ArrayList<Base> copy;
        synchronized (LIVE) { copy = new ArrayList<>(LIVE); }
        UI.post(new Runnable() { @Override public void run() { for (Base b : copy) b.invalidateSelf(); } });
    }

    abstract static class Base extends Drawable {
        final float d;
        final int iw, ih;
        int color = Color.WHITE;
        int alpha = 255;
        int level = 0;
        ColorFilter filter;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Base(float density, float wDp, float hDp) {
            d = density;
            iw = Math.round(wDp * d);
            ih = Math.round(hDp * d);
            LIVE.add(this);
        }

        @Override public int getIntrinsicWidth() { return iw; }
        @Override public int getIntrinsicHeight() { return ih; }
        @Override public void setAlpha(int a) { alpha = a; invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter cf) { filter = cf; invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        @Override public void setTint(int c) { color = c; invalidateSelf(); }
        @Override public void setTintList(ColorStateList t) {
            if (t != null) color = t.getColorForState(getState(), t.getDefaultColor());
            invalidateSelf();
        }
        @Override protected boolean onLevelChange(int l) { level = l; invalidateSelf(); return true; }

        void paintFor(float a, int c) {
            p.setColor(c);
            p.setAlpha(Math.round(255f * a * alpha / 255f));
            p.setColorFilter(c == color ? filter : null);
        }
    }

    /** Barres de signal : 4 barres arrondies de hauteurs croissantes. */
    static final class Signal extends Base {
        int hint;
        Signal(float d, int hint) { super(d, 18, 12); this.hint = hint; }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            float h = b.height(), w = Math.min(b.width(), h * 1.55f);
            float bw = w * 0.168f, gap = w * 0.11f, r = bw * 0.42f;
            float[] hs = {0.49f, 0.62f, 0.80f, 1f};
            int n = hint >= 0 ? Math.min(4, hint) : Math.min(4, level);
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 4; i++) {
                float x = b.left + i * (bw + gap);
                float bh = h * hs[i];
                paintFor(i < Math.max(n, 0) ? 1f : 0.3f, color);
                c.drawRoundRect(new RectF(x, b.top + h - bh, x + bw, b.top + h), r, r, p);
            }
        }
    }

    /** Wi-Fi : point en pointe arrondie + 2 arcs épais. */
    static final class Wifi extends Base {
        final int hint;
        Wifi(float d, int hint) { super(d, 17, 12.4f); this.hint = hint; }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            float w = Math.min(b.width(), b.height() * 1.37f);
            float cx = b.left + b.width() / 2f;
            float s = 0.16f * w;
            float cy = b.top + b.height() - 0.07f * w;
            float r1 = 0.594f * w, r2 = 0.356f * w, r3 = 0.17f * w;
            int lv = hint >= 0 ? hint : level;
            int n = lv <= 0 ? 0 : Math.min(3, (lv * 3 + 3) / 4);

            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(s);
            paintFor(n >= 3 ? 1f : 0.3f, color);
            c.drawArc(new RectF(cx - r1, cy - r1, cx + r1, cy + r1), 225, 90, false, p);
            paintFor(n >= 2 ? 1f : 0.3f, color);
            c.drawArc(new RectF(cx - r2, cy - r2, cx + r2, cy + r2), 225, 90, false, p);

            Path wedge = new Path();
            wedge.moveTo(cx, cy);
            wedge.arcTo(new RectF(cx - r3, cy - r3, cx + r3, cy + r3), 225, 90);
            wedge.close();
            p.setStyle(Paint.Style.FILL_AND_STROKE);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(s * 0.55f);
            paintFor(n >= 1 ? 1f : 0.3f, color);
            c.drawPath(wedge, p);
            p.setStrokeJoin(Paint.Join.MITER);
        }
    }

    /** Bluetooth : rune à trait arrondi. */
    static final class Bt extends Base {
        Bt(float d) { super(d, 7, 12); }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            float sw = b.height() * 0.1f;
            float h = b.height() - sw, w = Math.min(b.width() - sw, h * 0.62f);
            float x = b.left + (b.width() - w) / 2f, y = b.top + sw / 2f;
            Path q = new Path();
            q.moveTo(x + 0.12f * w, y + 0.27f * h);
            q.lineTo(x + 0.88f * w, y + 0.73f * h);
            q.lineTo(x + 0.5f * w, y + h);
            q.lineTo(x + 0.5f * w, y);
            q.lineTo(x + 0.88f * w, y + 0.27f * h);
            q.lineTo(x + 0.12f * w, y + 0.73f * h);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(sw);
            paintFor(1f, color);
            c.drawPath(q, p);
        }
    }

    /** Localisation : flèche pleine façon iOS. */
    static final class Loc extends Base {
        Loc(float d) { super(d, 10, 11); }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            float sw = b.height() * 0.08f;
            float s = Math.min(b.width(), b.height()) - sw;
            float x = b.left + (b.width() - s) / 2f, y = b.top + (b.height() - s) / 2f;
            Path q = new Path();
            q.moveTo(x + 0.08f * s, y + 0.46f * s);
            q.lineTo(x + 0.94f * s, y + 0.06f * s);
            q.lineTo(x + 0.54f * s, y + 0.92f * s);
            q.lineTo(x + 0.44f * s, y + 0.56f * s);
            q.close();
            p.setStyle(Paint.Style.FILL_AND_STROKE);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(sw);
            paintFor(1f, color);
            c.drawPath(q, p);
        }
    }

    /** Batterie : capsule arrondie, remplissage plein à gauche, sans pourcentage (style iOS 27). */
    static final class Battery extends Base {
        Battery(float d) { super(d, 27, 13); }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            float h = b.height(), w = Math.min(b.width(), h * 2.08f);
            float bodyW = w * 0.899f, r = h * 0.28f;
            int lvl = batLevel;
            int fillColor = color;
            if (charging) fillColor = 0xFF30D158;
            else if (saver) fillColor = 0xFFFFD60A;
            else if (lvl <= 20) fillColor = 0xFFFF3B30;

            RectF body = new RectF(b.left, b.top, b.left + bodyW, b.top + h);
            p.setStyle(Paint.Style.FILL);
            paintFor(0.35f, color);
            c.drawRoundRect(body, r, r, p);

            c.save();
            Path clip = new Path();
            clip.addRoundRect(body, r, r, Path.Direction.CW);
            c.clipPath(clip);
            paintFor(1f, fillColor);
            c.drawRect(b.left, b.top, b.left + bodyW * lvl / 100f, b.top + h, p);
            c.restore();

            float nh = h * 0.32f, nx = b.left + w * 0.934f;
            paintFor(0.35f, color);
            c.drawRoundRect(new RectF(nx, b.top + (h - nh) / 2f, b.left + w, b.top + (h + nh) / 2f), h * 0.1f, h * 0.1f, p);
        }
    }
}
