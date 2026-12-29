package com.voice.clone;
import android.app.*;
import android.content.Intent;
import android.os.*;
import java.io.*;
import java.net.*;

/** Foreground service: the download keeps going when the app is in the background. */
public class DownloadService extends Service {
  static volatile boolean running; static volatile int percent; static volatile String message="";
  public IBinder onBind(Intent i){ return null; }
  Notification note(boolean on){
    Notification.Builder b=new Notification.Builder(this,"dl").setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle("تنزيل الموديل").setContentText(message).setOnlyAlertOnce(true)
      .setContentIntent(PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE));
    if (on) b.setProgress(100,percent,false).setOngoing(true);
    return b.build();
  }
  public int onStartCommand(Intent intent,int flags,int id){
    NotificationManager nm=getSystemService(NotificationManager.class);
    nm.createNotificationChannel(new NotificationChannel("dl","التنزيل",NotificationManager.IMPORTANCE_LOW));
    startForeground(1,note(true));
    if (running || intent==null) return START_NOT_STICKY;
    running=true; percent=0; message="بدء التنزيل...";
    final int m=intent.getIntExtra("model",0);
    new Thread(() -> {
      PowerManager.WakeLock lock=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"voice:dl");
      lock.acquire(4*3600*1000L);
      try {
        File dir=Models.dir(getFilesDir(),m); dir.mkdirs(); long got=0, last=0;
        for (String p:Models.files(m)) {
          File done=new File(dir,new File(p).getName()), part=new File(done.getPath()+".part");
          if (done.exists()) { got+=done.length(); continue; }
          HttpURLConnection c=(HttpURLConnection)new URL("https://huggingface.co/"+Models.REPO[m]+"/resolve/main/"+p).openConnection();
          c.setReadTimeout(60000);
          if (part.length()>0) c.setRequestProperty("Range","bytes="+part.length()+"-");
          int code=c.getResponseCode(); if (code/100!=2) throw new IOException("HTTP "+code);
          boolean resume=code==206; long n=resume?part.length():0, total=n+c.getContentLengthLong(); got+=n;
          try (InputStream in=c.getInputStream(); OutputStream o=new FileOutputStream(part,resume)) {
            byte[] buf=new byte[1<<16]; int k;
            while ((k=in.read(buf))>0) { o.write(buf,0,k); n+=k; got+=k;
              if (SystemClock.elapsedRealtime()-last>700) { last=SystemClock.elapsedRealtime(); percent=(int)Math.min(99,got*100/Models.BYTES[m]); message=percent+"% — "+got/1000000+" من "+Models.BYTES[m]/1000000+" ميجا"; nm.notify(1,note(true)); } }
          }
          if (n<total || !part.renameTo(done)) throw new IOException("انقطع الاتصال");
        }
        percent=100; message="اكتمل التنزيل ١٠٠٪";
      } catch (Exception e) { message="توقف التنزيل: "+e.getMessage()+" — اضغط تنزيل للاستكمال"; }
      lock.release(); running=false; stopForeground(true); nm.notify(2,note(false)); stopSelf();
    }).start();
    return START_NOT_STICKY;
  }
}
