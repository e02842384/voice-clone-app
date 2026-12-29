package com.voice.clone;
import java.io.File;
import java.util.*;
public class Models {
  static final String[] NAMES={"V3 — الأحدث (موصى به) · ١.٦ جيجا","V2 — الإصدار السابق · ١.٦ جيجا","V3 دقة كاملة · ٣.٣ جيجا · رام ١٢ على الأقل"};
  static final String[] LM={"language_model_q4","language_model_q4","language_model"};
  static final long[] BYTES={1556000000L,1555000000L,3282000000L};
  static final String[] REPO={"Masterx/chatterbox-multilingual-v3-ONNX","onnx-community/chatterbox-multilingual-ONNX","Masterx/chatterbox-multilingual-v3-ONNX"};
  static File dir(File root,int m){ return new File(root, m==1?"v2":"v3"); }
  static List<String> files(int m){
    List<String> f=new ArrayList<>(); f.add("tokenizer.json");
    for (String n : new String[]{"speech_encoder","embed_tokens",LM[m],"conditional_decoder"}) { f.add("onnx/"+n+".onnx"); f.add("onnx/"+n+".onnx_data"); }
    return f;
  }
  static boolean ready(File root,int m){ for (String p:files(m)) if (!new File(dir(root,m), new File(p).getName()).exists()) return false; return true; }
}
