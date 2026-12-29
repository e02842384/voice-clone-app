package com.voice.clone;
import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.*;
import android.os.*;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.nio.*;

public class MainActivity extends Activity {
  LinearLayout box; TextView status; EditText text; CheckBox consent; ProgressBar bar;
  Button get, rec, pick, make, play, save; Button[] cards=new Button[4]; float[] voice; File out; volatile boolean recording; MediaPlayer player;
  int model; boolean busy; final Handler ui=new Handler(Looper.getMainLooper());

  protected void onCreate(Bundle b) {
    super.onCreate(b);
    getWindow().addFlags(128);
    getWindow().setStatusBarColor(Color.WHITE);
    getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
    model=getPreferences(0).getInt("model",0);
    box = new LinearLayout(this); box.setOrientation(1); box.setPadding(48,48,48,48); box.setLayoutDirection(1);
    label("استنساخ الصوت",30); label("يعمل على جهازك بدون إنترنت بعد تنزيل الموديل",14);
    label("١. اختر الموديل",18); label("النسبة تقيس وضوح النطق في اختبار صغير (٦ جمل)، وليس شبه الصوت",13);
    for (int i=0;i<4;i++) { final int k=i; cards[i]=button(Models.NAMES[i], v -> { model=k; getPreferences(0).edit().putInt("model",k).apply(); paint(); }, false); }
    get = button("", v -> {
      if (DownloadService.running) return;
      if (Build.VERSION.SDK_INT>=33) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},2);
      startForegroundService(new Intent(this,DownloadService.class).putExtra("model",model)); }, true);
    bar = new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal); bar.setProgressTintList(ColorStateList.valueOf(Color.BLACK)); box.addView(bar,-1,40);
    status = label("",15);
    label("٢. عينة الصوت",18);
    rec = button("سجّل صوتك (حتى ١٠ ثوانٍ)", v -> record(), false);
    pick = button("اختر ملفاً صوتياً", v -> { Intent i=new Intent(Intent.ACTION_GET_CONTENT); i.setType("audio/*"); startActivityForResult(i,1); }, false);
    label("٣. النص",18); text = new EditText(this); text.setHint("اكتب جملة أو جملتين"); text.setMinLines(3); text.setBackground(shape(false)); text.setPadding(36,36,36,36); box.addView(text);
    consent = new CheckBox(this); consent.setText("الصوت صوتي أو معي إذن صاحبه"); consent.setButtonTintList(ColorStateList.valueOf(Color.BLACK)); box.addView(consent);
    make = button("استنسخ الصوت", v -> generate(), true);
    play = button("تشغيل", v -> { try { if(player!=null) player.release(); player=new MediaPlayer(); player.setDataSource(out.getPath()); player.prepare(); player.start(); } catch(Exception e){ say("تعذر التشغيل"); } }, false);
    save = button("حفظ الملف", v -> { Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE); i.setType("audio/wav"); i.putExtra(Intent.EXTRA_TITLE,"cloned.wav"); startActivityForResult(i,2); }, false);
    ScrollView sv = new ScrollView(this); sv.setBackgroundColor(Color.WHITE); sv.setFitsSystemWindows(true); sv.addView(box); setContentView(sv);
    ui.post(new Runnable(){ boolean was; public void run(){
      if (DownloadService.running || was) { bar.setProgress(DownloadService.percent); status.setText(DownloadService.message); }
      was=DownloadService.running; paint(); ui.postDelayed(this,500); }});
  }
  protected void onDestroy(){ ui.removeCallbacksAndMessages(null); super.onDestroy(); }
  GradientDrawable shape(boolean fill){ GradientDrawable g=new GradientDrawable(); g.setCornerRadius(40); g.setColor(fill?Color.BLACK:Color.WHITE); g.setStroke(3,Color.BLACK); return g; }
  void paint(){
    boolean have=Models.ready(getFilesDir(),model);
    for (int i=0;i<4;i++) { cards[i].setBackground(shape(i==model)); cards[i].setTextColor(i==model?Color.WHITE:Color.BLACK); cards[i].setEnabled(!busy); }
    get.setText(DownloadService.running ? "جارٍ التنزيل " + DownloadService.percent + "%" : have ? "الموديل جاهز ✓" : "تنزيل الموديل");
    get.setEnabled(!DownloadService.running && !have);
    make.setEnabled(!busy && have); play.setEnabled(out!=null); save.setEnabled(out!=null);
    for (Button x : new Button[]{get,make,play,save}) x.setAlpha(x.isEnabled()?1f:0.4f);
  }
  TextView label(String t,int size){ TextView v=new TextView(this); v.setText(t); v.setTextSize(size); v.setTextColor(Color.BLACK); v.setPadding(0,20,0,12); box.addView(v); return v; }
  Button button(String t, View.OnClickListener l, boolean fill){
    Button x=new Button(this); x.setText(t); x.setAllCaps(false); x.setOnClickListener(l); x.setBackground(shape(fill)); x.setTextColor(fill?Color.WHITE:Color.BLACK); x.setStateListAnimator(null); x.setMinHeight(150); x.setPadding(32,24,32,24);
    LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2); p.setMargins(0,10,0,10); box.addView(x,p); return x; }
  void say(String s){ runOnUiThread(() -> status.setText(s)); }
  interface Job { void run() throws Exception; }
  void work(Job j){
    busy=true; bar.setIndeterminate(true); paint();
    new Thread(() -> {
      try { j.run(); } catch (Throwable e) { say("خطأ: " + e.getMessage()); }
      runOnUiThread(() -> { busy=false; bar.setIndeterminate(false); paint(); });
    }).start();
  }

  void record(){
    if (checkSelfPermission("android.permission.RECORD_AUDIO")!=0) { requestPermissions(new String[]{"android.permission.RECORD_AUDIO"},1); return; }
    if (recording) { recording=false; return; }
    recording=true; rec.setText("إيقاف التسجيل");
    new Thread(() -> {
      float[] a = new float[240000]; int n=0;
      AudioRecord r = new AudioRecord(MediaRecorder.AudioSource.MIC, 24000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT, 96000);
      r.startRecording();
      while (recording && n<a.length) { int k=r.read(a,n,Math.min(2400,a.length-n),AudioRecord.READ_BLOCKING); if(k<=0) break; n+=k; }
      r.release(); recording=false; final int len=n;
      runOnUiThread(() -> { rec.setText("سجّل من جديد"); if (len>=72000) { voice=java.util.Arrays.copyOf(a,len); say("تم تسجيل العينة"); } else say("العينة قصيرة، سجّل ٣ ثوانٍ على الأقل"); });
    }).start();
  }

  /** Any audio file to 24 kHz mono, first 10 seconds. */
  float[] decode(android.net.Uri u) throws Exception {
    MediaExtractor x = new MediaExtractor(); x.setDataSource(this,u,null); x.selectTrack(0);
    MediaFormat f = x.getTrackFormat(0); MediaCodec c = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME));
    c.configure(f,null,null,0); c.start();
    int rate=f.getInteger(MediaFormat.KEY_SAMPLE_RATE), ch=f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
    java.util.List<Float> pcm = new java.util.ArrayList<>(); MediaCodec.BufferInfo info = new MediaCodec.BufferInfo(); boolean eos=false;
    while (pcm.size() < rate*10) {
      if (!eos) { int i=c.dequeueInputBuffer(10000); if (i>=0) { int n=x.readSampleData(c.getInputBuffer(i),0); eos=n<0; c.queueInputBuffer(i,0,eos?0:n,eos?0:x.getSampleTime(),eos?4:0); x.advance(); } }
      int o=c.dequeueOutputBuffer(info,10000);
      if (o==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { rate=c.getOutputFormat().getInteger(MediaFormat.KEY_SAMPLE_RATE); ch=c.getOutputFormat().getInteger(MediaFormat.KEY_CHANNEL_COUNT); }
      if (o<0) continue;
      ByteBuffer bb=c.getOutputBuffer(o); bb.position(info.offset); bb.limit(info.offset+info.size);
      ShortBuffer s=bb.order(ByteOrder.nativeOrder()).asShortBuffer();
      while (s.remaining()>=ch) { float v=0; for(int k=0;k<ch;k++) v+=s.get()/32768f; pcm.add(v/ch); }
      c.releaseOutputBuffer(o,false);
      if ((info.flags&4)!=0) break;
    }
    c.release(); x.release();
    float[] r = new float[(int)Math.min(240000L, pcm.size()*24000L/rate)];
    for (int i=0;i<r.length;i++) r[i]=pcm.get((int)(i*(long)rate/24000));
    return r;
  }

  void generate(){
    String t = text.getText().toString().trim();
    if (busy) return;
    final int m=model;
    if (!Models.ready(getFilesDir(),m)) { say("نزّل الموديل أولاً"); return; }
    if (voice==null || t.isEmpty() || t.length()>200 || !consent.isChecked()) { say("جهّز العينة، واكتب نصاً حتى ٢٠٠ حرف، ووافق على الإقرار"); return; }
    work(() -> {
      float[] w = Engine.speak(Models.dir(getFilesDir(),m), Models.LM[m], voice, t, this::say);
      ByteBuffer b = ByteBuffer.allocate(44+w.length*2).order(ByteOrder.LITTLE_ENDIAN);
      b.put("RIFF".getBytes()).putInt(36+w.length*2).put("WAVEfmt ".getBytes()).putInt(16).putShort((short)1).putShort((short)1)
       .putInt(24000).putInt(48000).putShort((short)2).putShort((short)16).put("data".getBytes()).putInt(w.length*2);
      for (float v:w) b.putShort((short)(Math.max(-1,Math.min(1,v))*32767));
      File f = new File(getCacheDir(),"out.wav"); try (OutputStream o=new FileOutputStream(f)) { o.write(b.array()); }
      out=f; say("جاهز");
    });
  }
  protected void onActivityResult(int req,int res,Intent d){
    if (res!=RESULT_OK || d==null) return;
    if (req==1) { work(() -> { voice=decode(d.getData()); say("تم اختيار العينة"); }); return; }
    try (InputStream in=new FileInputStream(out); OutputStream o=getContentResolver().openOutputStream(d.getData())) {
      byte[] b=new byte[8192]; int n; while((n=in.read(b))>0) o.write(b,0,n); say("تم الحفظ");
    } catch (Exception e) { say("تعذر الحفظ"); }
  }
}
