package de.klick;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.app.PendingIntent;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONArray;
import org.json.JSONObject;

public class MainActivity extends Activity {
  private static final int BG = 0xFF0B1020;
  private static final int CARD = 0xFF151E33;
  private static final int ACCENT = 0xFFFFC857;
  private static final int MUTED = 0xFF9AA8C2;
  private final String[] keys = {"cps", "hold", "jitter", "spread", "delay", "max", "seconds"};
  private final String[] names = {"Zielrate (Taps/s; tatsächliche Rate im Overlay)", "Dauer pro Tipp (ms)", "Tempo-Variation (%)",
      "Positions-Variation (px)", "Startverzögerung (s)", "Automatisch stoppen nach Klicks (0 = aus)",
      "Automatisch stoppen nach Sekunden (0 = aus)"};
  private final int[] defaults = {10, 30, 0, 0, 0, 0, 0};
  private final EditText[] fields = new EditText[7];
  private final Handler handler = new Handler(Looper.getMainLooper());
  private LinearLayout root, content, tabs;
  private int selected = 0;
  private boolean fingerDown = false;
  private long pressStarted = 0L;
  private long longestHold = 0L;
  private int taps = 0, holds = 0, touches = 0;
  private TextView liveState, tapValue, holdValue, totalValue, longestValue, lastValue;
  private Runnable liveTicker;
  private boolean localTestRunning = false;
  private int simulatedClicks = 0;
  private long simulationStarted = 0L;
  private long simulationDuration = 5000L;
  private long simulationInterval = 100L;
  private int simulationLimit = 0;
  private TextView simulationValue, simulationStatus;
  private View testPad;
  private Button simulationButton;
  private Runnable simulationTick;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    getWindow().setStatusBarColor(BG);
    getWindow().setNavigationBarColor(BG);
    getWindow().getDecorView().setSystemUiVisibility(0);
    root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setBackgroundColor(BG);
    root.setPadding(dp(16), dp(12), dp(16), dp(8));

    TextView brand = new TextView(this);
    brand.setText("KLICK  /  CONTROL");
    brand.setTextColor(ACCENT);
    brand.setTextSize(12);
    brand.setLetterSpacing(0.16f);
    brand.setTypeface(null, 1);
    brand.setPadding(dp(4), dp(8), dp(4), dp(4));
    root.addView(brand);

    TextView title = new TextView(this);
    title.setText("AutoClicker");
    title.setTextColor(Color.WHITE);
    title.setTextSize(28);
    title.setTypeface(null, 1);
    title.setPadding(dp(4), 0, dp(4), dp(2));
    root.addView(title);

    TextView tagline = text("GESTENSTEUERUNG  ·  TESTLABOR", 10, MUTED, true);
    tagline.setLetterSpacing(0.12f);
    tagline.setPadding(dp(4), 0, dp(4), dp(12));
    root.addView(tagline);

    LinearLayout overview = new LinearLayout(this);
    overview.setOrientation(LinearLayout.HORIZONTAL);
    overview.setGravity(Gravity.CENTER_VERTICAL);
    overview.setPadding(dp(14), dp(12), dp(14), dp(12));
    overview.setBackground(round(0xFF182640, 16));
    LinearLayout overviewText = new LinearLayout(this);
    overviewText.setOrientation(LinearLayout.VERTICAL);
    TextView overviewTitle = text("CONTROL CENTER", 11, ACCENT, true);
    overviewTitle.setLetterSpacing(0.1f);
    overviewText.addView(overviewTitle);
    TextView overviewSub = text("3 Bereiche  ·  1 schwebende Steuerung", 12, 0xFFD4DCEC, false);
    overviewSub.setPadding(0, dp(4), 0, 0);
    overviewText.addView(overviewSub);
    overview.addView(overviewText, new LinearLayout.LayoutParams(0, -2, 1));
    TextView ready = text("BEREIT", 10, 0xFF8FE0B2, true);
    ready.setGravity(Gravity.CENTER);
    ready.setPadding(dp(10), dp(7), dp(10), dp(7));
    ready.setBackground(round(0xFF203D3A, 20));
    overview.addView(ready);
    LinearLayout.LayoutParams overviewLp = new LinearLayout.LayoutParams(-1, -2);
    overviewLp.bottomMargin = dp(12);
    root.addView(overview, overviewLp);

    tabs = new LinearLayout(this);
    tabs.setOrientation(LinearLayout.HORIZONTAL);
    tabs.setPadding(dp(4), dp(4), dp(4), dp(4));
    tabs.setBackground(round(0xFF111A2D, 18));
    root.addView(tabs, new LinearLayout.LayoutParams(-1, dp(54)));

    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    content = new LinearLayout(this);
    content.setOrientation(LinearLayout.VERTICAL);
    content.setPadding(0, dp(12), 0, dp(28));
    scroll.addView(content);
    root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    setContentView(root);
    showTab(0);
  }

  private int dp(float v) { return (int)(v * getResources().getDisplayMetrics().density + 0.5f); }

  private GradientDrawable round(int color, int radius) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(dp(radius));
    return d;
  }

  private TextView text(String value, int size, int color, boolean bold) {
    TextView t = new TextView(this);
    t.setText(value);
    t.setTextSize(size);
    t.setTextColor(color);
    if (bold) t.setTypeface(null, 1);
    return t;
  }

  private LinearLayout card() {
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setPadding(dp(16), dp(16), dp(16), dp(16));
    box.setBackground(round(CARD, 20));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
    lp.bottomMargin = dp(12);
    content.addView(box, lp);
    return box;
  }

  private Button action(String title, boolean primary, Runnable click) {
    Button b = new Button(this);
    b.setText(title);
    b.setAllCaps(false);
    b.setTextSize(14);
    b.setTypeface(null, 1);
    b.setTextColor(primary ? 0xFF101522 : Color.WHITE);
    b.setBackground(round(primary ? ACCENT : 0xFF26334D, 14));
    b.setPadding(dp(12), dp(8), dp(12), dp(8));
    b.setOnClickListener(v -> click.run());
    return b;
  }

  private void showTab(int tab) {
    if (tab != 2) stopLocalSimulation();
    selected = tab;
    tabs.removeAllViews();
    String[] labels = {"Clicker", "AutoHolder", "Test Area"};
    for (int i = 0; i < labels.length; i++) {
      final int target = i;
      TextView t = text(labels[i], 13, i == tab ? ACCENT : MUTED, i == tab);
      t.setGravity(Gravity.CENTER);
      t.setBackground(i == tab ? round(0xFF26334D, 13) : round(0x00151E33, 13));
      t.setOnClickListener(v -> showTab(target));
      LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
      p.setMargins(dp(2), dp(2), dp(2), dp(2));
      tabs.addView(t, p);
    }
    content.removeAllViews();
    if (tab == 0) buildClicker();
    else if (tab == 1) buildHolder();
    else buildLab();
  }

  private void sectionTitle(String title, String subtitle) {
    LinearLayout c = card();
    c.addView(text(title, 20, Color.WHITE, true));
    TextView sub = text(subtitle, 13, MUTED, false);
    sub.setPadding(0, dp(6), 0, 0);
    c.addView(sub);
  }

  private EditText numberField(LinearLayout parent, String label, int value) {
    TextView l = text(label, 12, MUTED, true);
    l.setPadding(0, dp(12), 0, dp(4));
    parent.addView(l);
    EditText e = new EditText(this);
    e.setSingleLine(true);
    e.setTextSize(16);
    e.setTextColor(Color.WHITE);
    e.setHintTextColor(MUTED);
    e.setInputType(InputType.TYPE_CLASS_NUMBER);
    e.setText(String.valueOf(value));
    e.setPadding(dp(12), dp(8), dp(12), dp(8));
    e.setBackground(round(0xFF0D1527, 12));
    parent.addView(e, new LinearLayout.LayoutParams(-1, dp(48)));
    return e;
  }

  private void buildClicker() {
    sectionTitle("Autoclicker", "Einstellungen für wiederholte Gesten. Bitte nur in eigenen Tests oder dort verwenden, wo Automatisierung erlaubt ist.");
    LinearLayout c = card();
    SharedPreferences s = getSharedPreferences("s", MODE_PRIVATE);
    c.addView(text("SCHNELLPROFILE", 11, ACCENT, true));
    TextView presetHint = text("Wähle einen Startwert und passe ihn danach einzeln an.", 12, MUTED, false);
    presetHint.setPadding(0, dp(5), 0, dp(8));
    c.addView(presetHint);
    LinearLayout presets = new LinearLayout(this);
    presets.setOrientation(LinearLayout.HORIZONTAL);
    presets.addView(action("Schonend · 5", false, () -> applyPreset(5, 60)), new LinearLayout.LayoutParams(0, dp(48), 1));
    View presetGap = new Space(this);
    presets.addView(presetGap, new LinearLayout.LayoutParams(dp(6), 1));
    presets.addView(action("Standard · 10", true, () -> applyPreset(10, 30)), new LinearLayout.LayoutParams(0, dp(48), 1));
    View presetGap2 = new Space(this);
    presets.addView(presetGap2, new LinearLayout.LayoutParams(dp(6), 1));
    presets.addView(action("Schnell · 20", false, () -> applyPreset(20, 20)), new LinearLayout.LayoutParams(0, dp(48), 1));
    c.addView(presets);
    for (int i = 0; i < names.length; i++) fields[i] = numberField(c, names[i], s.getInt(keys[i], defaults[i]));
    LinearLayout buttons = card();
    buttons.addView(action("Bedienungshilfe öffnen", false,
        () -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));
    Space gap = new Space(this); buttons.addView(gap, new LinearLayout.LayoutParams(1, dp(8)));
    buttons.addView(action("Speichern & Steuerung öffnen", true, () -> launchOverlay(0)));
    LinearLayout update = card();
    update.addView(text("APP-UPDATE", 11, ACCENT, true));
    TextView updateHint = text("Prüft die neueste veröffentlichte Version und installiert Updates über den Android-Systemdialog.", 12, MUTED, false);
    updateHint.setPadding(0, dp(6), 0, dp(10));
    update.addView(updateHint);
    update.addView(action("Nach Updates suchen", false, () -> checkForUpdates()));
  }

  private void applyPreset(int targetCps, int targetHold) {
    if (fields[0] != null) fields[0].setText(String.valueOf(targetCps));
    if (fields[1] != null) fields[1].setText(String.valueOf(targetHold));
    Toast.makeText(this, "Profil übernommen – mit „Speichern“ sichern.", Toast.LENGTH_SHORT).show();
  }

  private void buildHolder() {
    sectionTitle("AutoHolder", "Einfach halten statt tippen. Die Einstellungen hier sind unabhängig vom Autoclicker.");
    SharedPreferences s = getSharedPreferences("s", MODE_PRIVATE);
    LinearLayout c = card();
    c.addView(text("HALTE-STEUERUNG", 11, ACCENT, true));
    EditText delay = numberField(c, "Startverzögerung (Sekunden)", s.getInt("holder_delay", 0));
    c.addView(text("STARTVERZÖGERUNG", 11, ACCENT, true));
    LinearLayout starts = new LinearLayout(this);
    starts.setOrientation(LinearLayout.HORIZONTAL);
    starts.addView(action("Sofort", false, () -> delay.setText("0")), new LinearLayout.LayoutParams(0, dp(44), 1));
    Space startGap = new Space(this);
    starts.addView(startGap, new LinearLayout.LayoutParams(dp(6), 1));
    starts.addView(action("5 Sek.", false, () -> delay.setText("5")), new LinearLayout.LayoutParams(0, dp(44), 1));
    Space startGap2 = new Space(this);
    starts.addView(startGap2, new LinearLayout.LayoutParams(dp(6), 1));
    starts.addView(action("10 Sek.", false, () -> delay.setText("10")), new LinearLayout.LayoutParams(0, dp(44), 1));
    c.addView(starts);
    EditText duration = numberField(c, "Automatisch stoppen nach (Sekunden, 0 = manuell)", s.getInt("holder_seconds", 0));
    c.addView(text("HALTE-DAUER", 11, ACCENT, true));
    LinearLayout durations = new LinearLayout(this);
    durations.setOrientation(LinearLayout.HORIZONTAL);
    durations.addView(action("10 Min.", false, () -> duration.setText("600")), new LinearLayout.LayoutParams(0, dp(46), 1));
    Space durationGap = new Space(this);
    durations.addView(durationGap, new LinearLayout.LayoutParams(dp(6), 1));
    durations.addView(action("30 Min.", false, () -> duration.setText("1800")), new LinearLayout.LayoutParams(0, dp(46), 1));
    Space durationGap2 = new Space(this);
    durations.addView(durationGap2, new LinearLayout.LayoutParams(dp(6), 1));
    durations.addView(action("Unbegrenzt", false, () -> duration.setText("0")), new LinearLayout.LayoutParams(0, dp(46), 1));
    c.addView(durations);
    TextView hint = text("Der AutoHolder hält den ersten markierten Punkt. Während er läuft, kannst du ihn über die schwebende Steuerung oder die Lautstärke-Leiser-Taste stoppen. Android kann lange Haltegesten je nach App oder System trotzdem abbrechen.", 12, MUTED, false);
    hint.setPadding(0, dp(12), 0, 0);
    c.addView(hint);
    LinearLayout buttons = card();
    buttons.addView(action("Bedienungshilfe öffnen", false,
        () -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));
    Space gap = new Space(this); buttons.addView(gap, new LinearLayout.LayoutParams(1, dp(8)));
    buttons.addView(action("AutoHolder speichern & öffnen", true, () -> {
      int d = parse(delay, 0, 3600);
      int sec = parse(duration, 0, 86400);
      s.edit().putInt("holder_delay", d).putInt("holder_seconds", sec)
          .putInt("mode", 1).apply();
      launchOverlay(1);
    }));
  }

  private int parse(EditText e, int fallback, int max) {
    try { return Math.max(0, Math.min(max, Integer.parseInt(e.getText().toString().trim()))); }
    catch (Exception ex) { return fallback; }
  }

  private void buildLab() {
    sectionTitle("Touch Test Area", "Teste echte Berührungen direkt auf dieser Fläche – Tippen, Gedrückthalten und Loslassen werden live erkannt.");
    LinearLayout stats = card();
    LinearLayout row1 = new LinearLayout(this);
    row1.setOrientation(LinearLayout.HORIZONTAL);
    tapValue = statBox(row1, "TAPS", "0");
    holdValue = statBox(row1, "HOLDS", "0");
    totalValue = statBox(row1, "TOUCHES", "0");
    stats.addView(row1);

    liveState = text("BEREIT  ·  Berühre die Testfläche", 13, ACCENT, true);
    liveState.setPadding(0, dp(4), 0, dp(12));
    stats.addView(liveState);

    TextView pad = text("BERÜHREN & HALTEN", 17, Color.WHITE, true);
    pad.setContentDescription("Testfläche. Einmal tippen oder gedrückt halten, um Berührungen zu messen.");
    pad.setGravity(Gravity.CENTER);
    pad.setLetterSpacing(0.08f);
    pad.setBackground(round(0xFF243451, 22));
    LinearLayout.LayoutParams padLp = new LinearLayout.LayoutParams(-1, dp(210));
    padLp.bottomMargin = dp(14);
    stats.addView(pad, padLp);

    holdValue.setOnClickListener(v -> { });
    LinearLayout detail = new LinearLayout(this);
    detail.setOrientation(LinearLayout.VERTICAL);
    longestValue = text("Längstes Halten: 0 ms", 12, MUTED, false);
    lastValue = text("Letzte Berührung: –", 12, MUTED, false);
    detail.addView(longestValue);
    detail.addView(lastValue);
    stats.addView(detail);

    testPad = pad;
    pad.setOnTouchListener((v, event) -> {
      int a = event.getActionMasked();
      if (a == MotionEvent.ACTION_DOWN) {
        fingerDown = true;
        pressStarted = android.os.SystemClock.elapsedRealtime();
        touches++;
        updateStats();
        liveState.setText("GEDRÜCKT  ·  Finger halten …");
        liveState.setTextColor(ACCENT);
        pad.setText("HALTEN …");
        pad.setBackground(round(0xFF76551F, 22));
        startLiveTicker();
        return true;
      }
      if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
        if (fingerDown) {
          long elapsed = android.os.SystemClock.elapsedRealtime() - pressStarted;
          fingerDown = false;
          if (elapsed < 450) taps++; else holds++;
          longestHold = Math.max(longestHold, elapsed);
          lastValue.setText("Letzte Berührung: " + elapsed + " ms");
          liveState.setText(a == MotionEvent.ACTION_CANCEL ? "ABGEBROCHEN" : (elapsed < 450 ? "TAP ERKANNT" : "HALTEN ERKANNT"));
          liveState.setTextColor(elapsed < 450 ? 0xFF73D6A0 : ACCENT);
          pad.setText(elapsed < 450 ? "TAP ERKANNT  ✓" : "HALTEN ERKANNT  ✓");
          pad.setBackground(round(0xFF243451, 22));
          stopLiveTicker();
          updateStats();
        }
        return true;
      }
      return true;
    });

    LinearLayout sim = card();
    sim.addView(text("KLICKER-PROBELAUF", 11, ACCENT, true));
    simulationValue = text("0 simulierte Taps", 25, Color.WHITE, true);
    simulationValue.setPadding(0, dp(8), 0, dp(4));
    sim.addView(simulationValue);
    simulationStatus = text("Lokaler Test – sendet keine Gesten an andere Apps.", 12, MUTED, false);
    sim.addView(simulationStatus);
    simulationButton = action("Lokalen Probelauf starten", true, () -> { });
    simulationButton.setOnClickListener(v -> {
      if (localTestRunning) stopLocalSimulation(); else startLocalSimulation();
    });
    LinearLayout.LayoutParams simButtonLp = new LinearLayout.LayoutParams(-1, -2);
    simButtonLp.topMargin = dp(12);
    sim.addView(simulationButton, simButtonLp);

    LinearLayout typing = card();
    typing.addView(text("TASTATUR-TEST", 11, ACCENT, true));
    TextView typingHint = text("Hier kannst du direkt tippen und prüfen, ob das Eingabefeld korrekt reagiert.", 12, MUTED, false);
    typingHint.setPadding(0, dp(6), 0, dp(10));
    typing.addView(typingHint);
    EditText typingField = new EditText(this);
    typingField.setSingleLine(false);
    typingField.setMinLines(3);
    typingField.setGravity(Gravity.TOP | Gravity.START);
    typingField.setTextSize(15);
    typingField.setTextColor(Color.WHITE);
    typingField.setHintTextColor(MUTED);
    typingField.setHint("Tippe hier deinen Testtext …");
    typingField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
    typingField.setPadding(dp(12), dp(12), dp(12), dp(12));
    typingField.setBackground(round(0xFF0D1527, 12));
    typing.addView(typingField, new LinearLayout.LayoutParams(-1, dp(112)));
    TextView typingCount = text("0 Zeichen", 11, MUTED, false);
    typingCount.setPadding(0, dp(8), 0, dp(10));
    typing.addView(typingCount);
    typingField.addTextChangedListener(new android.text.TextWatcher() {
      @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
      @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
        typingCount.setText(s.length() + " Zeichen");
      }
      @Override public void afterTextChanged(android.text.Editable e) { }
    });
    typing.addView(action("Textfeld leeren", false, () -> {
      typingField.setText("");
      typingField.requestFocus();
    }));

    LinearLayout actions = card();
    actions.addView(action("Zähler zurücksetzen", false, () -> {
      if (fingerDown) {
        Toast.makeText(this, "Lass zuerst die Testfläche los.", Toast.LENGTH_SHORT).show();
        return;
      }
      stopLocalSimulation();
      taps = holds = touches = 0;
      longestHold = 0;
      lastValue.setText("Letzte Berührung: –");
      liveState.setText("BEREIT  ·  Berühre die Testfläche");
      liveState.setTextColor(ACCENT);
      updateStats();
    }));
    TextView note = text("Hinweis: Dieser Test misst deine Berührungen auf der Testfläche. Er sendet keine Gesten an andere Apps.", 11, MUTED, false);
    note.setPadding(dp(4), 0, dp(4), dp(12));
    content.addView(note);
    updateStats();
  }

  private TextView statBox(LinearLayout row, String label, String value) {
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setPadding(dp(10), dp(10), dp(6), dp(10));
    box.setBackground(round(0xFF0D1527, 12));
    TextView number = text(value, 24, Color.WHITE, true);
    TextView caption = text(label, 9, MUTED, true);
    box.addView(number);
    box.addView(caption);
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
    p.setMargins(dp(3), 0, dp(3), dp(12));
    row.addView(box, p);
    return number;
  }

  private void startLocalSimulation() {
    SharedPreferences prefs = getSharedPreferences("s", MODE_PRIVATE);
    int requestedRate = Math.max(1, Math.min(20, prefs.getInt("cps", 10)));
    int pressMs = Math.max(1, Math.min(5000, prefs.getInt("hold", 30)));
    int configuredSeconds = prefs.getInt("seconds", 0);
    simulationDuration = Math.min(15000L, (configuredSeconds > 0 ? configuredSeconds : 5) * 1000L);
    simulationInterval = Math.max(50L, Math.max(1000L / requestedRate, pressMs + 20L));
    simulationLimit = Math.max(0, prefs.getInt("max", 0));
    simulatedClicks = 0;
    simulationStarted = android.os.SystemClock.elapsedRealtime();
    localTestRunning = true;
    simulationButton.setText("Probelauf stoppen");
    simulationStatus.setText("Läuft lokal · Zielintervall " + simulationInterval + " ms · maximal 15 Sekunden");
    simulationTick = new Runnable() {
      @Override public void run() {
        if (!localTestRunning) return;
        long elapsed = android.os.SystemClock.elapsedRealtime() - simulationStarted;
        if (elapsed >= simulationDuration || (simulationLimit > 0 && simulatedClicks >= simulationLimit)) {
          stopLocalSimulation();
          simulationStatus.setText("Abgeschlossen · " + simulatedClicks + " simulierte Taps in " + elapsed + " ms");
          return;
        }
        simulatedClicks++;
        simulationValue.setText(simulatedClicks + " simulierte Taps");
        if (testPad != null) testPad.setBackground(round((simulatedClicks % 2 == 0) ? 0xFF243451 : 0xFF314766, 22));
        handler.postDelayed(this, simulationInterval);
      }
    };
    handler.post(simulationTick);
  }

  private void stopLocalSimulation() {
    if (simulationTick != null) handler.removeCallbacks(simulationTick);
    simulationTick = null;
    if (!localTestRunning) return;
    localTestRunning = false;
    if (simulationButton != null) simulationButton.setText("Lokalen Probelauf starten");
    if (simulationStatus != null) simulationStatus.setText("Gestoppt · " + simulatedClicks + " simulierte Taps");
    if (testPad != null) testPad.setBackground(round(0xFF243451, 22));
  }

  private void updateStats() {
    if (tapValue != null) tapValue.setText(String.valueOf(taps));
    if (holdValue != null) holdValue.setText(String.valueOf(holds));
    if (totalValue != null) totalValue.setText(String.valueOf(touches));
    if (longestValue != null) longestValue.setText("Längstes Halten: " + longestHold + " ms");
  }

  private void startLiveTicker() {
    stopLiveTicker();
    liveTicker = new Runnable() {
      @Override public void run() {
        if (!fingerDown || liveState == null) return;
        long ms = android.os.SystemClock.elapsedRealtime() - pressStarted;
        liveState.setText("GEDRÜCKT  ·  " + ms + " ms");
        handler.postDelayed(this, 60);
      }
    };
    handler.post(liveTicker);
  }

  private void stopLiveTicker() {
    if (liveTicker != null) handler.removeCallbacks(liveTicker);
    liveTicker = null;
  }

  private void launchOverlay(int mode) {
    if (mode == 0) saveClicker();
    else getSharedPreferences("s", MODE_PRIVATE).edit().putInt("mode", 1).apply();
    if (ClickService.instance == null) {
      Toast.makeText(this, "Aktiviere zuerst die AutoClicker-Bedienungshilfe.", Toast.LENGTH_LONG).show();
      startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
    } else {
      ClickService.instance.show();
      moveTaskToBack(true);
    }
  }

  private void saveClicker() {
    SharedPreferences.Editor e = getSharedPreferences("s", MODE_PRIVATE).edit();
    for (int i = 0; i < keys.length; i++) {
      int value = parse(fields[i], defaults[i], i == 0 ? 10000 : (i == 1 ? 5000 : 86400));
      if (i == 0) value = Math.max(1, value);
      if (i == 1) value = Math.max(1, value);
      if (i == 2) value = Math.min(90, value);
      if (i == 3) value = Math.min(50, value);
      e.putInt(keys[i], value);
    }
    e.putInt("mode", 0).apply();
  }


  private void checkForUpdates() {
    Toast.makeText(this, "Suche nach Updates …", Toast.LENGTH_SHORT).show();
    new Thread(() -> {
      HttpURLConnection connection = null;
      try {
        URL url = new URL("https://api.github.com/repos/halibnusa-byte/Autoclicker/releases/latest");
        connection = (HttpURLConnection) url.openConnection();
        connection.setConnectTimeout(12000);
        connection.setReadTimeout(15000);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("User-Agent", "AutoClicker-Android-Updater");
        int response = connection.getResponseCode();
        if (response != 200) throw new IOException("GitHub antwortet mit HTTP " + response);
        JSONObject release = new JSONObject(readStream(connection.getInputStream()));
        String tag = release.optString("tag_name", "");
        if (!tag.matches("v[0-9]+")) throw new IOException("Versionsnummer im Release ist ungültig.");
        int latestCode = Integer.parseInt(tag.substring(1));
        String downloadUrl = null;
        JSONArray assets = release.optJSONArray("assets");
        if (assets != null) {
          for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            if ("autoclicker.apk".equals(asset.optString("name"))) {
              downloadUrl = asset.optString("browser_download_url", null);
              break;
            }
          }
        }
        if (downloadUrl == null || !downloadUrl.startsWith("https://github.com/"))
          throw new IOException("Im Release wurde keine gültige APK gefunden.");
        int currentCode = getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
        final int foundCode = latestCode;
        final String foundUrl = downloadUrl;
        runOnUiThread(() -> {
          if (foundCode <= currentCode) {
            new AlertDialog.Builder(this).setTitle("Alles aktuell")
                .setMessage("Du verwendest bereits die neueste Version.")
                .setPositiveButton("OK", null).show();
          } else {
            new AlertDialog.Builder(this).setTitle("Update verfügbar")
                .setMessage("Eine neue Version (Build " + foundCode + ") ist verfügbar. Möchtest du sie jetzt herunterladen?")
                .setNegativeButton("Später", null)
                .setPositiveButton("Jetzt aktualisieren", (dialog, which) -> downloadAndInstall(foundUrl)).show();
          }
        });
      } catch (Exception ex) {
        String message = ex.getMessage() == null ? "Verbindung fehlgeschlagen." : ex.getMessage();
        runOnUiThread(() -> new AlertDialog.Builder(this).setTitle("Update-Prüfung fehlgeschlagen")
            .setMessage(message + "\n\nSobald ein signiertes Release veröffentlicht wurde, kannst du es hier abrufen.")
            .setPositiveButton("OK", null).show());
      } finally {
        if (connection != null) connection.disconnect();
      }
    }).start();
  }

  private String readStream(InputStream input) throws IOException {
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    byte[] buffer = new byte[8192];
    int count;
    while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
    return output.toString("UTF-8");
  }

  private void downloadAndInstall(String downloadUrl) {
    if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
      new AlertDialog.Builder(this).setTitle("Installationsfreigabe benötigt")
          .setMessage("Erlaube AutoClicker zuerst, Updates zu installieren. Android fragt vor der Installation trotzdem noch einmal nach.")
          .setNegativeButton("Abbrechen", null)
          .setPositiveButton("Einstellungen öffnen", (dialog, which) -> {
            Intent settings = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + getPackageName()));
            startActivity(settings);
          }).show();
      return;
    }
    ProgressDialog progress = new ProgressDialog(this);
    progress.setTitle("Update wird geladen");
    progress.setMessage("Bitte AutoClicker geöffnet lassen …");
    progress.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
    progress.setMax(100);
    progress.setProgress(0);
    progress.setCancelable(false);
    progress.show();
    new Thread(() -> {
      HttpURLConnection connection = null;
      File apk = new File(getCacheDir(), "autoclicker-update.apk");
      try {
        connection = (HttpURLConnection) new URL(downloadUrl).openConnection();
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(30000);
        connection.setInstanceFollowRedirects(true);
        int response = connection.getResponseCode();
        if (response != 200) throw new IOException("APK-Download fehlgeschlagen (HTTP " + response + ").");
        int total = connection.getContentLength();
        if (total > 100 * 1024 * 1024) throw new IOException("Die APK ist unerwartet groß.");
        try (InputStream in = new BufferedInputStream(connection.getInputStream());
             FileOutputStream out = new FileOutputStream(apk)) {
          byte[] buffer = new byte[16384];
          int count;
          long downloaded = 0;
          while ((count = in.read(buffer)) != -1) {
            downloaded += count;
            if (downloaded > 100L * 1024L * 1024L) throw new IOException("Download-Limit überschritten.");
            out.write(buffer, 0, count);
            if (total > 0) {
              int value = (int) Math.min(100, downloaded * 100L / total);
              runOnUiThread(() -> progress.setProgress(value));
            }
          }
          out.flush();
        }
        if (!apk.isFile() || apk.length() < 1024) throw new IOException("Die heruntergeladene APK ist unvollständig.");
        runOnUiThread(() -> {
          progress.dismiss();
          try {
            installDownloadedApk(apk);
          } catch (Exception ex) {
            new AlertDialog.Builder(this).setTitle("Installation konnte nicht gestartet werden")
                .setMessage(ex.getMessage() == null ? "Unbekannter Fehler" : ex.getMessage())
                .setPositiveButton("OK", null).show();
          }
        });
      } catch (Exception ex) {
        String message = ex.getMessage() == null ? "Download fehlgeschlagen." : ex.getMessage();
        runOnUiThread(() -> {
          progress.dismiss();
          new AlertDialog.Builder(this).setTitle("Update fehlgeschlagen").setMessage(message)
              .setPositiveButton("OK", null).show();
        });
      } finally {
        if (connection != null) connection.disconnect();
      }
    }).start();
  }

  private void installDownloadedApk(File apk) throws IOException {
    PackageInstaller installer = getPackageManager().getPackageInstaller();
    PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
    int sessionId = installer.createSession(params);
    PackageInstaller.Session session = installer.openSession(sessionId);
    try (InputStream in = new FileInputStream(apk);
         OutputStream out = session.openWrite("base.apk", 0, apk.length())) {
      byte[] buffer = new byte[16384];
      int count;
      while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
      session.fsync(out);
    } catch (Exception ex) {
      session.abandon();
      if (ex instanceof IOException) throw (IOException) ex;
      throw new IOException("APK konnte nicht an Android übergeben werden.", ex);
    }
    int flags = PendingIntent.FLAG_UPDATE_CURRENT;
    if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
    PendingIntent callback = PendingIntent.getBroadcast(this, sessionId,
        new Intent(this, InstallResultReceiver.class), flags);
    session.commit(callback.getIntentSender());
    session.close();
  }

  @Override protected void onDestroy() {
    stopLiveTicker();
    stopLocalSimulation();
    super.onDestroy();
  }
}
