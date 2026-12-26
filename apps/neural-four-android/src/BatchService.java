package io.github.fredericxs.neuralfour;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.*;

/** A single, cancellable import queue. No MIDI access or device operations. */
public final class BatchService extends Service {
    static final class Batch {
        final ArrayList<Uri> items;
        final Library.Mode mode;
        final Nam.Kind category;
        final long startTime=SystemClock.elapsedRealtime();
        String elapsed() {
            long seconds=(SystemClock.elapsedRealtime()-startTime)/1000;
            return String.format(Locale.ROOT,"%d min %02d s",seconds/60,seconds%60);
        }
        volatile boolean cancel,finished;
        volatile String filename="",stage="Iniciando",last="",summary="";
        volatile int index,percent;
        Batch(ArrayList<Uri> items,Library.Mode mode,Nam.Kind category) { this.category=category; this.items=items; this.mode=mode; }
    }
    static volatile Batch current;
    static Batch start(Context app,ArrayList<Uri> uris,Library.Mode mode,Nam.Kind category) {
        if(current!=null && !current.finished) return current;
        Batch b=new Batch(uris,mode,category);
        current=b;
        try { app.startForegroundService(new Intent(app,BatchService.class)); }
        catch(RuntimeException e) {
            b.summary="O Android não iniciou a conversão. Volte ao app e tente novamente.";
            b.finished=true;
        }
        return b;
    }
    private Batch running;
    private NotificationManager manager;
    private long lastNotify;
    private Notification notice(String phase,int pct) {
        Intent open=new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent show=PendingIntent.getActivity(this,1,open,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,"conversion")
            .setSmallIcon(R.drawable.ic_launcher).setContentTitle("Neural Four • Conversão local")
            .setContentText(phase).setContentIntent(show).setProgress(100,pct,false)
            .setOnlyAlertOnce(true).setOngoing(true).build();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
    @Override public int onStartCommand(Intent intent,int flags,int id) {
        Batch b=current;
        if(running!=null && !running.finished) return START_NOT_STICKY;
        running=b;
        try {
            manager=getSystemService(NotificationManager.class);
            manager.createNotificationChannel(new NotificationChannel("conversion","Conversões",NotificationManager.IMPORTANCE_LOW));
            Notification first=notice("Abrindo arquivos",0);
            if(Build.VERSION.SDK_INT>=35) startForeground(50,first,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING);
            else if(Build.VERSION.SDK_INT>=29) startForeground(50,first,ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            else startForeground(50,first);
            if(b==null || b.finished) { stopSelf(id); return START_NOT_STICKY; }
            new Thread(()->process(b,id),"Four-Compact").start();
        } catch(RuntimeException e) {
            if(b!=null) { b.summary="Falha ao iniciar a conversão local"; b.finished=true; }
            stopSelf(id);
        }
        return START_NOT_STICKY;
    }
    @Override public void onTimeout(int id,int type) {
        if(running!=null) running.cancel=true;
        stopSelf(id);
    }
    @Override public void onDestroy() {
        if(running!=null && !running.finished) running.cancel=true;
        super.onDestroy();
    }
    private String name(Uri uri) {
        try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)) {
            if(c!=null && c.moveToFirst() && c.getString(0)!=null) return c.getString(0);
        } catch(Exception ignored) {}
        return "AMP.nam";
    }
    private void process(Batch b,int id) {
        PowerManager.WakeLock lock=null;
        int ok=0;
        StringBuilder errors=new StringBuilder();
        try {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            lock=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"NeuralFour:Conversion");
            lock.acquire(3600000L);
            File tmp=getCacheDir();
            File[] stale=tmp.listFiles((d,n)->n.startsWith("nf-") && n.endsWith(".nam"));
            if(stale!=null) for(File file:stale) file.delete();
            Library library=new Library(getNoBackupFilesDir());
            Converter converter=new Converter(library,tmp,b.mode,(stage,pct)->{
                b.stage=stage; b.percent=pct;
                long now=SystemClock.elapsedRealtime();
                if(now-lastNotify>3000 && !b.cancel) {
                    lastNotify=now;
                    try { manager.notify(50,notice(stage+" • "+b.index+"/"+b.items.size(),pct)); }
                    catch(RuntimeException ignored) {}
                }
                return !b.cancel;
            });
            for(Uri uri:b.items) {
                if(b.cancel) break;
                b.filename=name(uri); b.index++; b.percent=0;
                try {
                    byte[] raw;
                    try(InputStream in=getContentResolver().openInputStream(uri)) { raw=Cab.bytes(in,8388608); }
                    Library.Entry entry=converter.prepare(raw,b.filename,b.category);
                    b.last=entry.key; ok++;
                } catch(Exception e) {
                    if(!b.cancel) errors.append("\n").append(b.filename).append(" • ")
                        .append(e instanceof IOException?e.getMessage():"Não foi possível ler esta captura");
                }
            }
        } catch(Exception | OutOfMemoryError e) {
            errors.append("\nNão foi possível concluir a conversão. Tente um arquivo por vez.");
        } finally {
            if(lock!=null && lock.isHeld()) lock.release();
            if(b.cancel || ok!=b.items.size()) b.last="";
            b.summary=(b.cancel?"Fila cancelada. ":"")+ok+" de "+b.items.size()+" na biblioteca  •  "+b.elapsed()+errors;
            b.finished=true;
            stopSelf(id);
        }
    }
}
