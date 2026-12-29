package com.voice.clone;
import java.io.File;
import java.util.*;
public class Models {
  static final String[] NAMES={"متوازن · وضوح ٩٧.٧٪ · ١.٦ جيجا","خفيف (موصى به) · وضوح ٩٨.٩٪ · ١.٥ جيجا","نصف الدقة · وضوح ١٠٠٪ في الاختبار · ٢.٢ جيجا","دقة كاملة · وضوح ٩٨.٣٪ · ٣.٣ جيجا"};
  static final String[] LM={"language_model_q4","language_model_q4f16","language_model_fp16","language_model"};
  static final long[] BYTES={1555000000L,1506000000L,2241000000L,3282000000L};
  static final String REPO="onnx-community/chatterbox-multilingual-ONNX";
  static File dir(File root,int m){ return new File(root, "v2"); }
  static List<String> files(int m){
    List<String> f=new ArrayList<>(); f.add("tokenizer.json");
    for (String n : new String[]{"speech_encoder","embed_tokens",LM[m],"conditional_decoder"}) { f.add("onnx/"+n+".onnx"); f.add("onnx/"+n+".onnx_data"); }
    return f;
  }
  static boolean ready(File root,int m){ for (String p:files(m)) if (!new File(dir(root,m), new File(p).getName()).exists()) return false; return true; }
}
