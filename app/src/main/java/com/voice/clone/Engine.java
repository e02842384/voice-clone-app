package com.voice.clone;
import ai.onnxruntime.*;
import org.json.*;
import java.io.File;
import java.nio.*;
import java.nio.file.Files;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

/** Chatterbox Multilingual (ONNX) inference. No Android classes, so CI can test it. */
public class Engine {
  public interface Progress { void at(String s); }
  static final OrtEnvironment env = OrtEnvironment.getEnvironment();

  static OrtSession open(File dir, String name) throws OrtException {
    OrtSession.SessionOptions o = new OrtSession.SessionOptions();
    o.setCPUArenaAllocator(false); o.setMemoryPatternOptimization(false); o.setIntraOpNumThreads(4);
    return env.createSession(new File(dir, name + ".onnx").getPath(), o);
  }
  static OnnxTensor longs(long[] a) throws OrtException { return OnnxTensor.createTensor(env, LongBuffer.wrap(a), new long[]{1,a.length}); }

  public static long[] tokenize(File dir, String text) throws Exception {
    JSONObject j = new JSONObject(new String(Files.readAllBytes(new File(dir,"tokenizer.json").toPath()),"UTF-8"));
    JSONObject model = j.getJSONObject("model"), vocab = model.getJSONObject("vocab");
    Map<String,Integer> rank = new HashMap<>(); JSONArray m = model.getJSONArray("merges");
    for (int i=0;i<m.length();i++) rank.put(m.get(i) instanceof JSONArray ? m.getJSONArray(i).getString(0)+" "+m.getJSONArray(i).getString(1) : m.getString(i), i);
    Map<String,Integer> added = new HashMap<>(); JSONArray a = j.getJSONArray("added_tokens");
    StringBuilder alt = new StringBuilder();
    for (int i=0;i<a.length();i++) { String s=a.getJSONObject(i).getString("content"); added.put(s,a.getJSONObject(i).getInt("id")); alt.append(Pattern.quote(s)).append('|'); }
    String w = "\\p{L}\\p{M}\\p{Nd}\\p{Pc}";
    Matcher t = Pattern.compile(alt + "["+w+"]+|[^"+w+"\\s\\[]+|\\[").matcher(
      ("[ar]" + Normalizer.normalize(dir.getName().equals("v3") ? text : text.toLowerCase(Locale.ROOT), Normalizer.Form.NFKD)).replace(" ","[SPACE]"));
    List<Long> ids = new ArrayList<>(Arrays.asList(6563L,255L));
    while (t.find()) {
      String s = t.group();
      if (added.containsKey(s)) { ids.add((long)added.get(s)); continue; }
      List<String> p = new ArrayList<>();
      for (int i=0;i<s.length();) { int c=s.codePointAt(i); p.add(new String(Character.toChars(c))); i+=Character.charCount(c); }
      while (true) {
        int best=-1, r=Integer.MAX_VALUE;
        for (int i=0;i+1<p.size();i++) { Integer x=rank.get(p.get(i)+" "+p.get(i+1)); if (x!=null && x<r) { r=x; best=i; } }
        if (best<0) break;
        p.set(best, p.get(best)+p.remove(best+1));
      }
      for (String x:p) ids.add((long)vocab.optInt(x, 1));
    }
    ids.add(0L); ids.add(6561L); ids.add(6561L);
    return ids.stream().mapToLong(Long::longValue).toArray();
  }

  static OrtSession.Result encode(File dir, OnnxTensor wav) throws OrtException {
    try (OrtSession enc = open(dir,"speech_encoder")) { return enc.run(Collections.singletonMap("audio_values", wav)); }
  }

  static OnnxTensor tensor(FloatBuffer b, long[] shape, boolean half) throws OrtException {
    if (!half) return OnnxTensor.createTensor(env, b, shape);
    ShortBuffer h = ByteBuffer.allocateDirect(b.remaining()*2).order(ByteOrder.nativeOrder()).asShortBuffer();
    for (int i=b.position(); i<b.limit(); i++) {
      int x=Float.floatToIntBits(b.get(i)), sign=(x>>>16)&0x8000, e=((x>>>23)&0xff)-112;
      h.put((short)(e<=0 ? sign : e>=31 ? sign|0x7c00 : sign|(e<<10)|((x>>>13)&0x3ff)));
    }
    h.flip();
    return OnnxTensor.createTensor(env, h, shape, OnnxJavaType.FLOAT16);
  }

  public static float[] speak(File dir, String lmName, float[] voice, String text, Progress progress) throws Exception {
    long[] ids = tokenize(dir, text), pos = new long[ids.length];
    for (int i=0;i<ids.length;i++) pos[i] = ids[i] >= 6561 ? 0 : i-1;
    progress.at("تحليل بصمة الصوت...");
    try (OnnxTensor wav = OnnxTensor.createTensor(env, FloatBuffer.wrap(voice), new long[]{1,voice.length});
         OrtSession.Result ref = encode(dir, wav)) {
      List<Long> gen = new ArrayList<>(); gen.add(6561L);
      try (OrtSession emb = open(dir,"embed_tokens"); OrtSession lm = open(dir,lmName);
           OnnxTensor ex = OnnxTensor.createTensor(env, FloatBuffer.wrap(new float[]{0.5f}), new long[]{1})) {
        boolean half = lmName.contains("16");
        Map<String,OnnxTensor> in = new HashMap<>();
        for (int l=0;l<30;l++) for (String k : new String[]{"key","value"})
          in.put("past_key_values."+l+"."+k, tensor(FloatBuffer.allocate(0), new long[]{1,16,0,64}, half));
        OrtSession.Result prev = null; long len = 0;
        for (int step=0; step<600; step++) {
          OnnxTensor embeds;
          try (OnnxTensor i = longs(ids); OnnxTensor p = longs(pos)) {
            Map<String,OnnxTensor> e = new HashMap<>(); e.put("input_ids",i); e.put("position_ids",p); e.put("exaggeration",ex);
            try (OrtSession.Result r = emb.run(e)) {
              OnnxTensor own = (OnnxTensor) r.get(0);
              FloatBuffer b = own.getFloatBuffer(); long n = own.getInfo().getShape()[1];
              if (step==0) {
                OnnxTensor c = (OnnxTensor) ref.get(0); FloatBuffer cb = c.getFloatBuffer();
                n += c.getInfo().getShape()[1];
                FloatBuffer all = ByteBuffer.allocateDirect((cb.remaining()+b.remaining())*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
                all.put(cb).put(b).flip(); b = all;
              }
              len += n;
              embeds = tensor(b, new long[]{1,n,b.remaining()/n}, false);
            }
          }
          long[] mask = new long[(int)len]; Arrays.fill(mask,1);
          in.put("inputs_embeds", embeds); in.put("attention_mask", longs(mask));
          OrtSession.Result out = lm.run(in);
          if (prev==null) for (OnnxTensor x : in.values()) x.close();
          else { embeds.close(); in.get("attention_mask").close(); prev.close(); }
          prev = out;
          OnnxTensor logits = (OnnxTensor) out.get(0);
          long[] s = logits.getInfo().getShape(); int v = (int)s[2];
          FloatBuffer lb = logits.getFloatBuffer(); float[] last = new float[v];
          lb.position((int)(s[1]-1)*v); lb.get(last);
          for (long g : new HashSet<>(gen)) if (g<v) last[(int)g] = last[(int)g]<0 ? last[(int)g]*1.2f : last[(int)g]/1.2f;
          int best=0; for (int i=1;i<v;i++) if (last[i]>last[best]) best=i;
          gen.add((long)best);
          if (best==6562) break;
          int k=1; for (int l=0;l<30;l++) for (String n : new String[]{"key","value"}) in.put("past_key_values."+l+"."+n, (OnnxTensor)out.get(k++));
          ids = new long[]{best}; pos = new long[]{step+1};
          if (step%10==0) progress.at("توليد الكلام... " + step);
        }
        if (prev!=null) prev.close();
      }
      gen.remove(0); if (!gen.isEmpty() && gen.get(gen.size()-1)==6562) gen.remove(gen.size()-1);
      LongBuffer pt = ((OnnxTensor)ref.get(1)).getLongBuffer();
      long[] tok = new long[pt.remaining()+gen.size()]; int n = pt.remaining(); pt.get(tok,0,n);
      for (long g:gen) if (g<6561) tok[n++]=g;
      tok = Arrays.copyOf(tok,n);
      progress.at("تحويل إلى صوت...");
      try (OrtSession dec = open(dir,"conditional_decoder"); OnnxTensor st = longs(tok)) {
        Map<String,OnnxTensor> d = new HashMap<>();
        d.put("speech_tokens",st); d.put("speaker_embeddings",(OnnxTensor)ref.get(2)); d.put("speaker_features",(OnnxTensor)ref.get(3));
        try (OrtSession.Result r = dec.run(d)) { FloatBuffer f=((OnnxTensor)r.get(0)).getFloatBuffer(); float[] o=new float[f.remaining() - (dir.getName().equals("v3") ? 960 : 0)]; f.get(o); return o; }
      }
    }
  }
}
