import com.voice.clone.Engine;
import java.io.File;
import java.nio.*;
import java.nio.file.*;
import java.io.*;
public class Test {
  public static void main(String[] a) throws Exception {
    File d = new File(a[0]); String t = "مرحبا بكم، هذا اختبار لاستنساخ الصوت.";
    System.out.println("java " + java.util.Arrays.toString(Engine.tokenize(d,t)));
    FloatBuffer f = ByteBuffer.wrap(Files.readAllBytes(Paths.get("ref.raw"))).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer();
    float[] v = new float[Math.min(f.remaining(),240000)]; f.get(v);
    float[] w = Engine.speak(d, a[1], v, t, s -> {});
    System.out.println("seconds " + w.length/24000.0);
    ByteBuffer o = ByteBuffer.allocate(w.length*4).order(ByteOrder.LITTLE_ENDIAN); o.asFloatBuffer().put(w);
    Files.write(Paths.get("out.raw"), o.array());
  }
}
