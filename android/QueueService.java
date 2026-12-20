package app.ytmd.ru;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.system.Os;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

public class QueueService extends Service {
    static volatile boolean busy=false;
    static volatile String pending;
    static volatile JSONObject state;
    static final String CHANNEL="ytmd.downloads";
    static final int NOTICE=23;
    private PowerManager.WakeLock wake;
    private long lastNotice;
    private int lastItem=-1;
    private boolean testing;
    private volatile boolean timedOut;
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("settings",MODE_PRIVATE);}
    static boolean russian(Context c){
        return "ru".equals(settings(c).optString("lang",Locale.getDefault().getLanguage()));
    }
    static volatile JSONObject messages;
    static String translate(Context c,String key){
        if(messages==null)try(InputStream f=c.getAssets().open("ru.json")){
            messages=new JSONObject(new String(bytes(f),"UTF-8"));
        }catch(Exception e){return key;}
        if(messages.has(key))return messages.optString(key);
        int part=key.lastIndexOf(" — ");
        if(part>=0)return key.substring(0,part+3)+translate(c,key.substring(part+3));
        if(key.endsWith(" Queue paused."))return translate(c,key.substring(0,key.length()-14))+" Очередь приостановлена.";
        return key.replaceFirst("^Playlist ([0-9]+) of ([0-9]+)","Плейлист $1 из $2").replaceFirst(" items$"," записей").replaceFirst("^Checking ","Проверка ").replaceFirst("^Could not start ","Не удалось запустить ");
    }
    static JSONObject settings(Context c){
        try{return new JSONObject(prefs(c).getString("settings","{}"));}
        catch(Exception e){return new JSONObject();}
    }
    static File job(Context c){File j=new File(c.getNoBackupFilesDir(),"queue");j.mkdirs();return j;}
    static void copy(InputStream in,OutputStream out,byte[] buf) throws IOException{
        int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
    }
    static byte[] bytes(InputStream input) throws IOException{
        ByteArrayOutputStream buf=new ByteArrayOutputStream();copy(input,buf,new byte[32768]);return buf.toByteArray();
    }
    static void erase(File f){
        File[] list=f.listFiles();if(list!=null)for(File p:list)erase(p);f.delete();
    }
    static JSONObject status(String key,String message){
        JSONObject d=new JSONObject();
        try{d.put("status",key).put("stage",message);}catch(JSONException ignored){}
        return d;
    }
    static synchronized void init(Context c){
        if(state==null)state=restored(c);
    }
    static JSONObject restored(Context c){
        try(InputStream s=new FileInputStream(new File(job(c),"brief.json"))){
            JSONObject d=new JSONObject(new String(bytes(s),StandardCharsets.UTF_8));
            if(d.optString("status").equals("busy"))d.put("status","paused").put("stage","Download interrupted");
            return d;
        }catch(Exception e){
            if(new File(job(c),"queue.json").exists())return status("paused","Resume download");
            return status("idle","");
        }
    }
    static String snapshot(Context c){
        try{
            JSONObject d=new JSONObject(state.toString());
            String folder=prefs(c).getString("folder","");
            NotificationManager nm=c.getSystemService(NotificationManager.class);
            NotificationChannel channel=nm.getNotificationChannel(CHANNEL);
            boolean denied=(!nm.areNotificationsEnabled()&&(Build.VERSION.SDK_INT<33||prefs(c).getBoolean("asked",false)))||
                (channel!=null&&channel.getImportance()==NotificationManager.IMPORTANCE_NONE);
            return d.put("platform","android").put("folder",folder.isEmpty()?"Downloads / YTMD":folder)
                .put("settings",settings(c)).put("alertsOff",denied).put("busy",busy).toString();
        }catch(Exception e){return "{}";}
    }
    static synchronized void begin(Context c,String raw,String action) throws Exception {
        if(!Legal.accepted(c))throw new SecurityException("Review the current terms first.");
        if(busy)return;
        File stop=new File(job(c),"pause");
        if(stop.exists()&&!stop.delete())throw new IOException();
        pending=raw;
        JSONObject req=new JSONObject(raw);
        JSONArray links=req.optJSONArray("links");
        state=status("busy","Preparing").put("test",action.equals("test")).put("mode",req.optString("mode"));
        if(links!=null)state.put("total",links.length());
        busy=true;
        try{c.startForegroundService(new Intent(c,QueueService.class));}
        catch(Exception e){busy=false;state=restored(c);throw e;}
    }
    static void pause(Context c) throws IOException{if(busy)new File(job(c),"pause").createNewFile();}
    static synchronized void clear(Context c){if(!busy){erase(job(c));state=status("idle","");}}
    public static class PauseReceiver extends BroadcastReceiver{
        @Override public void onReceive(Context c,Intent i){
            if("app.ytmd.ru.PAUSE".equals(i.getAction()))try{pause(c);}catch(IOException ignored){}
        }
    }
    Notification card(JSONObject d){
        Intent i=new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags=PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open=PendingIntent.getActivity(this,1,i,flags);
        int cur=d.optInt("current"),total=d.optInt("total"),pct=Math.max(0,Math.min(100,d.optInt("pct")));
        boolean stopping=new File(job(this),"pause").exists();
        String title=d.optString("title");
        if(title.isEmpty())title=testing?"Offline self-test":"Downloading";
        String message=stopping?"Pausing…":d.optString("stage","Preparing");
        boolean ru=russian(this);
        if(ru){
            if(d.optString("title").isEmpty()||testing||"Reading playlist".equals(title))title=translate(this,title);
            message=translate(this,message);
        }
        if(cur>0&&total>0)message=cur+(ru?" из ":" of ")+total+"  ·  "+message;
        if(pct>0&&pct<100)message+="  ·  "+pct+"%";
        Notification.Builder b=new Notification.Builder(this,CHANNEL)
            .setSmallIcon(R.drawable.ic_download).setContentTitle(title).setContentText(message)
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
            .setAutoCancel(false).setVisibility(Notification.VISIBILITY_PRIVATE)
            .setCategory(Notification.CATEGORY_PROGRESS).setProgress(100,pct,pct==0);
        if(Build.VERSION.SDK_INT>=31)b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        if(!testing&&!stopping){
            Intent stop=new Intent(this,PauseReceiver.class).setAction("app.ytmd.ru.PAUSE");
            b.addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this,
                android.R.drawable.ic_media_pause),ru?"Пауза":"Pause",PendingIntent.getBroadcast(this,2,stop,flags)).build());
        }
        return b.build();
    }
    void progress(JSONObject d){
        state=d;
        if(timedOut||!"busy".equals(d.optString("status")))return;
        int item=d.optInt("current");
        long now=SystemClock.elapsedRealtime();
        if(now-lastNotice<800&&item==lastItem)return;
        lastNotice=now;lastItem=item;
        try{getSystemService(NotificationManager.class).notify(NOTICE,card(d));}catch(Exception ignored){}
    }
    @Override public int onStartCommand(Intent intent,int flags,int id){
        if(!Legal.accepted(this)){pending=null;busy=false;stopSelf(id);return START_NOT_STICKY;}
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel(CHANNEL,russian(this)?"Загрузки":"Downloads",NotificationManager.IMPORTANCE_LOW));
        init(this);testing=state.optBoolean("test");
        startForeground(NOTICE,card(state));
        final String raw=pending;
        pending=null;
        if(raw==null){stopSelf(id);return START_NOT_STICKY;}
        new Thread(()->{
            try{
                wake=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"YTMD:Queue");
                wake.acquire(6*3600*1000L);
                execute(raw);
                if(state.optString("status").equals("busy"))throw new IOException("worker stopped");
            }catch(Exception e){
                JSONObject d=restored(this);
                if(!"paused".equals(d.optString("status")))d=status("error","Could not start. Check available storage.");
                state=d;
            }finally{
                if(wake!=null&&wake.isHeld())wake.release();
                stopForeground(STOP_FOREGROUND_REMOVE);
                getSystemService(NotificationManager.class).cancel(NOTICE);
                stopSelf(id);
                busy=false;
            }
        },"YTMDWorker").start();
        return START_NOT_STICKY;
    }
    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onTimeout(int id,int type){
        timedOut=true;
        try{pause(this);}catch(IOException ignored){}
        stopForeground(STOP_FOREGROUND_REMOVE);stopSelf(id);
    }
    static void unpack(InputStream in,File root) throws Exception {
        root.mkdirs();
        String base=root.getCanonicalPath()+"/";
        byte[] buffer=new byte[65536];
        ArrayList<String[]> links=new ArrayList<>();
        try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(in,65536))){
            ZipEntry e;
            while((e=zip.getNextEntry())!=null){
                File out=new File(root,e.getName());
                if(!out.getCanonicalPath().startsWith(base))throw new IOException();
                if(e.isDirectory()){out.mkdirs();continue;}
                out.getParentFile().mkdirs();
                try(OutputStream s=new BufferedOutputStream(new FileOutputStream(out))){copy(zip,s,buffer);}
                if(out.getName().contains(".so")&&out.length()<160){
                    String rel;
                    try(InputStream s=new FileInputStream(out)){rel=new String(bytes(s),StandardCharsets.US_ASCII);}
                    if(rel.matches("[A-Za-z0-9._+\\-]+")&&rel.contains(".so")){
                        links.add(new String[]{rel,out.getAbsolutePath()});
                        out.delete();
                    }
                }
            }
        }
        for(String[] pair:links)Os.symlink(pair[0],pair[1]);
    }
    File runtime(File bin) throws Exception{
        long version=getPackageManager().getPackageInfo(getPackageName(),0).lastUpdateTime;
        File dir=new File(getNoBackupFilesDir(),"runtime-"+version);
        File marker=new File(dir,"complete");
        if(marker.isFile())return dir;
        File[] list=getNoBackupFilesDir().listFiles();
        if(list!=null)for(File f:list)if(f.getName().startsWith("runtime-"))erase(f);
        dir.mkdirs();
        progress(status("busy","Setting up YTMD").put("test",testing));
        unpack(new FileInputStream(new File(bin,"libpython.zip.so")),new File(dir,"python"));
        progress(status("busy","Preparing downloads").put("test",testing));
        unpack(getAssets().open("worker.zip"),dir);
        if(!marker.createNewFile())throw new IOException();
        return dir;
    }
    void execute(String raw)throws Exception{
        if(!Legal.accepted(this))throw new SecurityException();
        File bin=new File(getApplicationInfo().nativeLibraryDir);
        File root=runtime(bin);
        File dir=job(this);
        ProcessBuilder b=new ProcessBuilder(new File(bin,"libpython.so").toString(),"-B","-u",new File(root,"batch.py").toString());
        b.directory(dir);b.redirectErrorStream(true);
        Map<String,String> env=b.environment();
        env.put("PYTHONHOME",root+"/python/usr");env.put("PYTHONUTF8","1");env.put("PYTHONNOUSERSITE","1");
        env.put("HOME",root.toString());env.put("TMPDIR",dir.toString());env.put("YTMD_NATIVE",bin.toString());
        env.put("LD_LIBRARY_PATH",root+"/python/usr/lib");
        env.put("SSL_CERT_FILE",root+"/certifi/cacert.pem");env.put("PATH",bin+":"+env.get("PATH"));
        java.lang.Process p=b.start();
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(p.getInputStream(),StandardCharsets.UTF_8));
            BufferedWriter writer=new BufferedWriter(new OutputStreamWriter(p.getOutputStream(),StandardCharsets.UTF_8))){
            writer.write(raw);writer.newLine();writer.flush();
            String line;
            while((line=reader.readLine())!=null){
                JSONObject d;
                try{d=new JSONObject(line);}catch(JSONException e){continue;}
                if(d.optString("kind").equals("ready")){
                    JSONObject answer;
                    try{answer=save(d,dir);}
                    catch(Exception e){
                        answer=new JSONObject().put("ok",false).put("error","Cannot save. Check the folder and available space.");
                    }
                    writer.write(answer.toString());writer.newLine();writer.flush();
                }else if(d.optString("kind").equals("state"))progress(d);
            }
            if(p.waitFor()!=0)throw new IOException();
        }finally{p.destroy();}
    }
    JSONObject save(JSONObject d,File dir)throws Exception{
        String name=d.getString("name"),mode=d.getString("mode");
        if(!mode.matches("mp3|m4a|mp4")||name.contains("/")||name.contains("\\"))throw new IOException();
        File file=new File(dir,"work/result."+mode);
        if(file.length()<1)throw new IOException();
        String mime=mode.equals("mp3")?"audio/mpeg":mode.equals("mp4")?"video/mp4":"audio/mp4";
        String tree=prefs(this).getString("tree","");
        ContentResolver resolver=getContentResolver();
        Uri uri;
        ContentValues vals=new ContentValues();
        if(tree.isEmpty()){
            vals.put(MediaStore.Downloads.DISPLAY_NAME,name);
            vals.put(MediaStore.Downloads.MIME_TYPE,mime);
            vals.put(MediaStore.Downloads.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/YTMD");
            vals.put(MediaStore.Downloads.IS_PENDING,1);
            uri=resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,vals);
        }else{
            Uri root=Uri.parse(tree);
            Uri parent=DocumentsContract.buildDocumentUriUsingTree(root,DocumentsContract.getTreeDocumentId(root));
            uri=DocumentsContract.createDocument(resolver,parent,mime,name);
        }
        if(uri==null)throw new IOException();
        try{
            try(InputStream in=new FileInputStream(file);OutputStream out=resolver.openOutputStream(uri,"w")){
                if(out==null)throw new IOException();
                copy(in,out,new byte[262144]);out.flush();
            }
            if(tree.isEmpty()){
                vals.clear();vals.put(MediaStore.Downloads.IS_PENDING,0);
                if(resolver.update(uri,vals,null,null)<1)throw new IOException();
            }
            try(Cursor c=resolver.query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
                if(c!=null&&c.moveToFirst()&&!c.isNull(0))name=c.getString(0);
            }catch(Exception ignored){}
            d.put("ok",true).put("name",name);
            File tmp=new File(dir,"receipt.new");
            try(FileOutputStream s=new FileOutputStream(tmp)){
                s.write(d.toString().getBytes(StandardCharsets.UTF_8));s.getFD().sync();
            }
            if(!tmp.renameTo(new File(dir,"receipt.json")))throw new IOException();
            prefs(this).edit().putString("file",uri.toString()).apply();
            return d;
        }catch(Exception e){
            try{
                if(tree.isEmpty())resolver.delete(uri,null,null);
                else DocumentsContract.deleteDocument(resolver,uri);
            }catch(Exception ignored){}
            throw e;
        }
    }
}
