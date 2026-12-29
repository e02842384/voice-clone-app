package com.voice.clone;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.net.*;

public class MainActivity extends Activity {
  EditText server, ref, text; Spinner refLang, lang; CheckBox consent; TextView status;
  Button pick, make, play, save; Uri audio; File out; MediaPlayer player;
  final String[] names = {"English","中文","日本語","한국어","粵語"}, codes = {"en","zh","ja","ko","yue"};
  LinearLayout box;

  protected void onCreate(Bundle b) {
    super.onCreate(b);
    getWindow().setStatusBarColor(Color.WHITE);
    getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
    box = new LinearLayout(this); box.setOrientation(1); box.setPadding(48,48,48,48);
    box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    label("استنساخ الصوت").setTextSize(26);
    label("عنوان الكمبيوتر"); server = input("http://192.168.1.5:8000");
    server.setText(getPreferences(0).getString("server",""));
    pick = button("١. اختر عينة صوت (من ٣ إلى ١٠ ثواني)", v -> {
      Intent i = new Intent(Intent.ACTION_GET_CONTENT); i.setType("audio/*"); startActivityForResult(i,1); });
    label("الكلام المقال في العينة"); ref = input(""); refLang = spinner();
    label("٢. النص المطلوب نطقه"); text = input(""); lang = spinner();
    consent = new CheckBox(this); consent.setText("الصوت صوتي أو معي إذن صاحبه"); box.addView(consent);
    make = button("٣. استنسخ الصوت", v -> generate());
    play = button("تشغيل", v -> play()); save = button("حفظ الملف", v -> {
      Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE);
      i.setType("audio/wav"); i.putExtra(Intent.EXTRA_TITLE,"cloned.wav"); startActivityForResult(i,2); });
    play.setEnabled(false); save.setEnabled(false);
    status = label("");
    ScrollView s = new ScrollView(this); s.setBackgroundColor(Color.WHITE); s.setFitsSystemWindows(true); s.addView(box); setContentView(s);
  }
  TextView label(String t){ TextView v=new TextView(this); v.setText(t); v.setTextSize(16); v.setTextColor(Color.BLACK); v.setPadding(0,24,0,8); box.addView(v); return v; }
  EditText input(String hint){ EditText e=new EditText(this); e.setHint(hint); box.addView(e); return e; }
  Button button(String t, View.OnClickListener l){ Button x=new Button(this); x.setText(t); x.setOnClickListener(l); box.addView(x); return x; }
  Spinner spinner(){ Spinner s=new Spinner(this); s.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, names)); box.addView(s); return s; }

  protected void onActivityResult(int req, int res, Intent d) {
    if (res != RESULT_OK || d == null) return;
    if (req == 1) { audio = d.getData(); pick.setText("تم اختيار العينة ✓"); return; }
    try (InputStream in = new FileInputStream(out); OutputStream o = getContentResolver().openOutputStream(d.getData())) {
      copy(in,o); status.setText("تم الحفظ");
    } catch (Exception e) { status.setText("تعذر الحفظ: " + e.getMessage()); }
  }
  static void copy(InputStream in, OutputStream o) throws IOException { byte[] b=new byte[8192]; int n; while((n=in.read(b))>0) o.write(b,0,n); }
  static String enc(String s) throws Exception { return URLEncoder.encode(s,"UTF-8"); }

  void generate() {
    final String base = server.getText().toString().trim(), t = text.getText().toString().trim(), r = ref.getText().toString().trim();
    if (base.isEmpty() || audio == null || t.isEmpty() || r.isEmpty() || !consent.isChecked()) {
      status.setText("املأ كل الخانات واختر العينة ووافق على الإقرار"); return; }
    getPreferences(0).edit().putString("server",base).apply();
    final String rl = codes[refLang.getSelectedItemPosition()], tl = codes[lang.getSelectedItemPosition()];
    if (player != null) { player.release(); player = null; }
    make.setEnabled(false); play.setEnabled(false); save.setEnabled(false); status.setText("جاري التوليد...");
    new Thread(() -> {
      String msg = "جاهز";  boolean ok = false;
      try {
        HttpURLConnection c = (HttpURLConnection) new URL(base + "/clone?text=" + enc(t) + "&text_lang=" + tl
          + "&prompt_text=" + enc(r) + "&prompt_lang=" + rl).openConnection();
        c.setRequestMethod("POST"); c.setDoOutput(true); c.setConnectTimeout(10000); c.setReadTimeout(300000);
        c.setRequestProperty("Content-Type","application/octet-stream");
        try (InputStream in = getContentResolver().openInputStream(audio); OutputStream o = c.getOutputStream()) { copy(in,o); }
        if (c.getResponseCode() != 200) throw new IOException("خطأ من الخادم " + c.getResponseCode());
        File f = new File(getCacheDir(),"out.wav");
        try (InputStream in = c.getInputStream(); OutputStream o = new FileOutputStream(f)) { copy(in,o); }
        out = f; ok = true;
      } catch (Exception e) { msg = "فشل: " + e.getMessage(); }
      final String m = msg; final boolean good = ok;
      runOnUiThread(() -> { status.setText(m); make.setEnabled(true); play.setEnabled(good); save.setEnabled(good); });
    }).start();
  }
  void play() {
    try { if (player != null) player.release(); player = new MediaPlayer(); player.setDataSource(out.getPath()); player.prepare(); player.start(); }
    catch (Exception e) { status.setText("تعذر التشغيل"); }
  }
}
