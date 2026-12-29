package com.voice.clone;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.media.*;
import android.os.Bundle;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.nio.*;

public class MainActivity extends Activity {
  static final String BASE = "https://huggingface.co/onnx-community/chatterbox-multilingual-ONNX/resolve/main/";
  LinearLayout box; TextView status; EditText text; CheckBox consent;
  Button get, rec, pick, make, play, save; float[] voice; File out; volatile boolean recording; MediaPlayer player;

  protected void onCreate(Bundle b) {
    super.onCreate(b);
    getWindow().addFlags(128);
    getWindow().setStatusBarColor(Color.WHITE);
    getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
    box = new LinearLayout(this); box.setOrientation(1); box.setPadding(48,48,48,48); box.setLayoutDirection(1);
    label("استنساخ الصوت").setTextSize(28);
    get = button("تنزيل الموديل (١.٦ جيجا، مرة واحدة)", v -> download());
    rec = button("سجّل عينة صوتك (١٠ ثوانٍ)", v -> record());
    pick = button("أو اختر ملفاً صوتياً", v -> { Intent i=new Intent(Intent.ACTION_GET_CONTENT); i.setType("audio/*"); startActivityForResult(i,1); });
    label("النص المطلوب"); text = new EditText(this); text.setHint("اكتب جملة أو جملتين"); box.addView(text);
    consent = new CheckBox(this); consent.setText("الصوت صوتي أو معي إذن صاحبه"); box.addView(consent);
    make = button("استنسخ الصوت", v -> generate());
    play = button("تشغيل", v -> { try { if(player!=null) player.release(); player=new MediaPlayer(); player.setDataSource(out.getPath()); player.prepare(); player.start(); } catch(Exception e){ say("تعذر التشغيل"); } });
    save = button("حفظ الملف", v -> { Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE); i.setType("audio/wav"); i.putExtra(Intent.EXTRA_TITLE,"cloned.wav"); startActivityForResult(i,2); });
    play.setEnabled(false); save.setEnabled(false);
    status = label("");
    ScrollView s = new ScrollView(this); s.setBackgroundColor(Color.WHITE); s.setFitsSystemWindows(true); s.addView(box); setContentView(s);
  }
  TextView label(String t){ TextView v=new TextView(this); v.setText(t); v.setTextSize(16); v.setTextColor(Color.BLACK); v.setPadding(0,24,0,8); box.addView(v); return v; }
  Button button(String t, View.OnClickListener l){ Button x=new Button(this); x.setText(t); x.setOnClickListener(l); box.addView(x,-1,160); return x; }
  void say(String s){ runOnUiThread(() -> status.setText(s)); }
  interface Job { void run() throws Exception; }
  void work(Job j){
    get.setEnabled(false); make.setEnabled(false);
    new Thread(() -> {
      try { j.run(); } catch (Throwable e) { say("خطأ: " + e.getMessage()); }
      runOnUiThread(() -> { get.setEnabled(true); make.setEnabled(true); play.setEnabled(out!=null); save.setEnabled(out!=null); });
    }).start();
  }

  void download(){ work(() -> {
    String[] f = {"tokenizer.json"};
    java.util.List<String> all = new java.util.ArrayList<>(java.util.Arrays.asList(f));
    for (String n : new String[]{"speech_encoder","embed_tokens","language_model_q4","conditional_decoder"}) { all.add("onnx/"+n+".onnx"); all.add("onnx/"+n+".onnx_data"); }
    for (String p : all) {
      File done = new File(getFilesDir(), new File(p).getName()), part = new File(done.getPath()+".part");
      if (done.exists()) continue;
      HttpURLConnection c = (HttpURLConnection) new URL(BASE+p).openConnection();
      c.setReadTimeout(60000);
      if (part.exists()) c.setRequestProperty("Range","bytes="+part.length()+"-");
      boolean resume = c.getResponseCode()==206;
      if (c.getResponseCode()/100!=2) throw new IOException("HTTP "+c.getResponseCode());
      long n = resume ? part.length() : 0, total = n + c.getContentLengthLong(), shown = 0;
      try (InputStream in=c.getInputStream(); OutputStream o=new FileOutputStream(part,resume)) {
        byte[] buf=new byte[1<<16]; int k;
        while ((k=in.read(buf))>0) { o.write(buf,0,k); n+=k; if (n-shown>5_000_000) { shown=n; say(done.getName()+"  "+(n*100/total)+"%"); } }
      }
      if (n<total || !part.renameTo(done)) throw new IOException("انقطع التنزيل، اضغط مرة أخرى");
    }
    say("الموديل جاهز، يعمل الآن بدون إنترنت");
  }); }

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
    if (!new File(getFilesDir(),"conditional_decoder.onnx_data").exists()) { say("نزّل الموديل أولاً"); return; }
    if (voice==null || t.isEmpty() || t.length()>200 || !consent.isChecked()) { say("جهّز العينة، واكتب نصاً حتى ٢٠٠ حرف، ووافق على الإقرار"); return; }
    work(() -> {
      float[] w = Engine.speak(getFilesDir(), voice, t, this::say);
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
