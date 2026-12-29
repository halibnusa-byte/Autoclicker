package de.klick;

import android.accessibilityservice.*;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import android.widget.*;
import java.util.ArrayList;
import java.util.Random;

public class ClickService extends AccessibilityService {
  // Keep each continuous accessibility stroke comfortably below Android's gesture-duration limit.
  private static final long HOLD_SEGMENT_MS = 10000L;
  static ClickService instance;
  final Handler h = new Handler(Looper.getMainLooper());
  final ArrayList<View> points = new ArrayList<>();
  final Random rnd = new Random();
  WindowManager wm;
  LinearLayout panel;
  TextView play, rate;
  long winStart;
  int winCount;
  boolean running;
  int mode;
  GestureDescription.StrokeDescription heldStroke;
  Path heldPath;
  int cps, effectiveCps, hold, jitter, spread, max, index, done;
  long endAt;

  @Override protected void onServiceConnected() { instance = this; wm = getSystemService(WindowManager.class); }
  @Override public void onAccessibilityEvent(AccessibilityEvent e) { }
  @Override public void onInterrupt() { stop(); }
  @Override public boolean onUnbind(Intent i) { hide(); instance = null; return false; }

  @Override protected boolean onKeyEvent(KeyEvent e) {
    if (running && e.getKeyCode() == KeyEvent.KEYCODE_VOLUME_DOWN) { stop(); return true; }
    return false;
  }

  WindowManager.LayoutParams params(int x, int y) {
    WindowManager.LayoutParams p = new WindowManager.LayoutParams(-2, -2,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT);
    p.gravity = Gravity.TOP | Gravity.START;
    p.x = x;
    p.y = y;
    return p;
  }

  TextView bubble(String text, int color) {
    TextView t = new TextView(this);
    GradientDrawable g = new GradientDrawable();
    g.setShape(GradientDrawable.OVAL);
    g.setColor(color);
    t.setBackground(g);
    t.setText(text);
    t.setTextColor(Color.BLACK);
    t.setTextSize(20);
    t.setGravity(Gravity.CENTER);
    t.setContentDescription(text.equals("▶") ? "Autoclicker starten" :
        text.equals("✕") ? "Steuerung schließen" :
        text.equals("+") ? "Weiteren Punkt hinzufügen" :
        text.equals("−") ? "Letzten Punkt entfernen" :
        text.equals("✥") ? "Steuerung verschieben" : "Statusanzeige");
    int size = (int) (48 * getResources().getDisplayMetrics().density);
    t.setWidth(size);
    t.setHeight(size);
    return t;
  }

  void drag(View handle, View window) {
    handle.setOnTouchListener(new View.OnTouchListener() {
      float dx, dy;
      @Override public boolean onTouch(View v, MotionEvent e) {
        WindowManager.LayoutParams p = (WindowManager.LayoutParams) window.getLayoutParams();
        if (e.getAction() == MotionEvent.ACTION_DOWN) { dx = p.x - e.getRawX(); dy = p.y - e.getRawY(); }
        if (e.getAction() == MotionEvent.ACTION_MOVE) {
          p.x = (int) (e.getRawX() + dx);
          p.y = (int) (e.getRawY() + dy);
          wm.updateViewLayout(window, p);
        }
        return true;
      }
    });
  }

  void show() {
    if (wm == null || panel != null) return;
    panel = new LinearLayout(this);
    panel.setOrientation(LinearLayout.VERTICAL);
    GradientDrawable panelBg = new GradientDrawable();
    panelBg.setColor(0xF0182236);
    panelBg.setCornerRadius(24 * getResources().getDisplayMetrics().density);
    panelBg.setStroke((int)(1 * getResources().getDisplayMetrics().density), 0xFF53627A);
    panel.setBackground(panelBg);
    panel.setPadding(4, 4, 4, 4);
    panel.setElevation(10 * getResources().getDisplayMetrics().density);
    TextView move = bubble("✥", Color.LTGRAY);
    play = bubble("▶", 0xFFFFC21A);
    rate = bubble("0", Color.WHITE);
    rate.setTextSize(10);
    TextView plus = bubble("+", Color.WHITE), minus = bubble("−", Color.WHITE), close = bubble("✕", 0xFFFF7085);
    play.setContentDescription("Autoclicker starten");
    rate.setContentDescription("Aktuelle Status- und Taprate");
    play.setOnClickListener(v -> { if (running) stop(); else start(); });
    plus.setOnClickListener(v -> {
      if (points.size() >= 10) Toast.makeText(this, "Maximal 10 Punkte möglich.", Toast.LENGTH_SHORT).show();
      else addPoint();
    });
    minus.setOnClickListener(v -> {
      if (!running && points.size() > 1) wm.removeView(points.remove(points.size() - 1));
      else if (running) Toast.makeText(this, "Zum Entfernen zuerst stoppen.", Toast.LENGTH_SHORT).show();
    });
    close.setOnClickListener(v -> hide());
    for (View v : new View[]{move, play, rate, plus, minus, close}) {
      LinearLayout.LayoutParams item = new LinearLayout.LayoutParams(-2, -2);
      item.bottomMargin = (int)(3 * getResources().getDisplayMetrics().density);
      panel.addView(v, item);
    }
    drag(move, panel);
    wm.addView(panel, params(0, 300));
    addPoint();
  }

  void hide() {
    stop();
    if (panel == null) return;
    wm.removeView(panel);
    for (View v : points) wm.removeView(v);
    points.clear();
    panel = null;
  }

  void addPoint() {
    if (running || points.size() >= 10) return;
    int n = points.size();
    TextView t = bubble(String.valueOf(n + 1), 0xAAFFC21A);
    drag(t, t);
    wm.addView(t, params(300 + n * 40, 600 + n * 60));
    points.add(t);
  }

  void touchable(boolean on) {
    for (View v : points) {
      WindowManager.LayoutParams p = (WindowManager.LayoutParams) v.getLayoutParams();
      if (on) p.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
      else p.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
      wm.updateViewLayout(v, p);
    }
  }

  void start() {
    SharedPreferences s = getSharedPreferences("s", MODE_PRIVATE);
    cps = Math.max(1, Math.min(1000000, s.getInt("cps", 10)));
    hold = Math.max(1, Math.min(5000, s.getInt("hold", 1)));
    // A gesture cannot produce a completed tap faster than its configured press duration.
    // Cap the scheduler to a physically meaningful target instead of queuing impossible rates.
    effectiveCps = Math.min(cps, Math.max(1, 1000 / (hold + 1)));
    jitter = Math.min(90, s.getInt("jitter", 0));
    spread = Math.min(50, s.getInt("spread", 0));
    max = s.getInt("max", 0);
    mode = s.getInt("mode", 0);
    heldStroke = null;
    int seconds = mode == 1 ? s.getInt("holder_seconds", 0) : s.getInt("seconds", 0);
    int delay = mode == 1 ? s.getInt("holder_delay", 0) : s.getInt("delay", 0);
    long wait = Math.max(0, delay * 1000L);
    endAt = seconds > 0 ? SystemClock.uptimeMillis() + wait + seconds * 1000L : Long.MAX_VALUE;
    if (points.isEmpty()) { Toast.makeText(this, "Setze zuerst einen Punkt.", Toast.LENGTH_SHORT).show(); return; }
    running = true;
    index = 0;
    done = 0;
    winStart = 0;
    winCount = 0;
    play.setText("■");
    play.setContentDescription("Autoclicker stoppen");
    if (rate != null) rate.setText(mode == 1 ? "HOLD" : "Z " + compactRate(cps));
    touchable(false);
    if (mode == 1) h.postDelayed(() -> holdStep(), wait); else h.postDelayed(tick, wait);
  }

  void stop() {
    if (!running) return;
    running = false;
    h.removeCallbacks(tick);
    release();
    play.setText("▶");
    play.setContentDescription("Autoclicker starten");
    if (rate != null && mode == 1) rate.setText("STOP");
    touchable(true);
  }

  void holdStep() {
    if (!running || points.isEmpty()) return;
    if (SystemClock.uptimeMillis() >= endAt) { stop(); return; }
    View v = points.get(0);
    int[] xy = new int[2];
    v.getLocationOnScreen(xy);
    Path path = new Path();
    path.moveTo(xy[0] + v.getWidth() / 2f, xy[1] + v.getHeight() / 2f);
    heldPath = path;
    try {
      heldStroke = heldStroke == null
          ? new GestureDescription.StrokeDescription(path, 0, HOLD_SEGMENT_MS, true)
          : heldStroke.continueStroke(path, 0, HOLD_SEGMENT_MS, true);
      boolean ok = dispatchGesture(new GestureDescription.Builder().addStroke(heldStroke).build(),
          new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription g) {
              // Continue only after Android confirms that the previous segment completed.
              if (running && mode == 1) holdStep();
            }
            @Override public void onCancelled(GestureDescription g) {
              if (rate != null) rate.setText("ABGEBROCHEN");
              Toast.makeText(ClickService.this,
                  "Android oder die Ziel-App hat die Haltegeste abgebrochen. Prüfe, ob Punkt 1 genau auf dem gewünschten Button liegt.",
                  Toast.LENGTH_LONG).show();
              stop();
            }
          }, null);
      if (!ok) {
        if (rate != null) rate.setText("FEHLER");
        stop();
      }
    } catch (RuntimeException ex) {
      if (rate != null) rate.setText("FEHLER");
      stop();
    }
  }

  void release() {
    if (heldStroke == null) return;
    try {
      dispatchGesture(new GestureDescription.Builder()
          .addStroke(heldStroke.continueStroke(heldPath, 0, 1, false)).build(), null, null);
    } catch (Exception ignored) { }
    heldStroke = null;
  }

  float offset() { return (rnd.nextFloat() * 2 - 1) * spread; }

  final Runnable tick = new Runnable() {
    @Override public void run() {
      if (!running) return;
      long began = SystemClock.uptimeMillis();
      if (began >= endAt) { stop(); return; }
      int batch = Math.max(1, Math.min(20, effectiveCps / 50));
      if (max > 0) batch = Math.min(batch, max - done);
      long gap = Math.max(hold + 1, 1000 / effectiveCps);
      GestureDescription.Builder b = new GestureDescription.Builder();
      for (int i = 0; i < batch; i++) {
        View v = points.get(index++ % points.size());
        int[] xy = new int[2];
        v.getLocationOnScreen(xy);
        Path path = new Path();
        float px = xy[0] + v.getWidth() / 2f + offset();
        float py = xy[1] + v.getHeight() / 2f + offset();
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        path.moveTo(Math.max(0, Math.min(dm.widthPixels - 1, px)),
            Math.max(0, Math.min(dm.heightPixels - 1, py)));
        b.addStroke(new GestureDescription.StrokeDescription(path, i * gap, hold));
      }
      final int count = batch;
      boolean ok = dispatchGesture(b.build(), new GestureResultCallback() {
        @Override public void onCompleted(GestureDescription g) { done += count; measure(count); next(began, count); }
        @Override public void onCancelled(GestureDescription g) { stop(); }
      }, null);
      if (!ok) stop();
    }
  };

  String compactRate(long value) {
    if (value >= 1000000) return String.format(java.util.Locale.US, "%.1fM", value / 1000000.0);
    if (value >= 1000) return String.format(java.util.Locale.US, "%.1fK", value / 1000.0);
    return String.valueOf(value);
  }

  void measure(int count) {
    long now = SystemClock.uptimeMillis();
    if (winStart == 0) winStart = now;
    winCount += count;
    if (now - winStart >= 1000) {
      rate.setText("IST " + compactRate(winCount * 1000L / (now - winStart)));
      winStart = now;
      winCount = 0;
    }
  }

  void next(long began, int count) {
    if (!running) return;
    if (max > 0 && done >= max) { stop(); return; }
    double random = 1 + (rnd.nextDouble() * 2 - 1) * jitter / 100.0;
    long wait = (long) (count * 1000.0 / effectiveCps * random) - (SystemClock.uptimeMillis() - began);
    h.removeCallbacks(tick);
    if (wait <= 0) h.post(tick); else h.postDelayed(tick, wait);
  }
}
