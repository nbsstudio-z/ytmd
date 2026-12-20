package app.ytmd.ru;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.graphics.*;
import android.graphics.drawable.*;
import android.content.res.*;
import android.text.TextUtils;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.json.*;

/** Native Android controls. The background service owns the queue and its journal. */
public class MainActivity extends Activity {
    static final int ALL=-1,AUTO=-2,TREE=26,ALERTS=27;
    FrameLayout root;
    ScrollView scroll;
    LinearLayout page,body,controls;
    TextView choice,folderLabel;
    Typeface font;
    
    Legal legal;
    @Override public void onBackPressed(){if(shade!=null)closeSheet();else if(legal!=null)legal.exit();else super.onBackPressed();}
    LinkEditor links;
    boolean light,video;
    int bg,ink,muted,slot,line,active,accent,tint,audio,quality;
    String afterPermission,previous="",screen="";
    final List<String> inbox=new ArrayList<>();
    final Handler timer=new Handler(Looper.getMainLooper());
    final Runnable tick=new Runnable(){
        public void run(){refresh();timer.postDelayed(this,QueueService.busy?650:1500);}
    };
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        QueueService.init(this);
        art=new Sprites(this);ru=QueueService.russian(this);
        JSONObject p=QueueService.settings(this);
        light="light".equals(p.optString("theme"));
        video="video".equals(p.optString("mode"));
        audio=Math.min(2,Math.max(0,p.optInt("audio")));
        quality=Math.min(4,Math.max(0,p.optInt("video")));
        font=Typeface.createFromAsset(getAssets(),"mcpaintstyle.ttf");
        root=new FrameLayout(this);
        setContentView(root);
        if(Build.VERSION.SDK_INT>=35)root.setOnApplyWindowInsetsListener((v,insets)->{
            Insets a=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            v.setPadding(a.left,a.top,a.right,a.bottom);return insets;
        });
        links=new LinkEditor(this);
        if(b==null)receive(getIntent());
        drawPage();
    }
    @Override public void onResume(){super.onResume();timer.removeCallbacks(tick);tick.run();}
    @Override public void onPause(){timer.removeCallbacks(tick);super.onPause();}
    @Override public void onDestroy(){closeSheet();timer.removeCallbacksAndMessages(null);super.onDestroy();}
    @Override public void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);receive(i);refresh();}
    void receive(Intent i){
        if(!Intent.ACTION_SEND.equals(i.getAction())||!"text/plain".equals(i.getType()))return;
        CharSequence t=i.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if(t!=null){
            inbox.add(t.toString());
            if(!"idle".equals(QueueService.state.optString("status")))toast("Shared link saved for your next download.");
        }
    }
    void savePrefs(){
        try{
            JSONObject cfg=new JSONObject().put("theme",light?"light":"dark").put("mode",video?"video":"audio")
                .put("lang",ru?"ru":"en").put("audio",audio).put("video",quality);
            QueueService.prefs(this).edit().putString("settings",cfg.toString()).apply();
        }catch(JSONException ignored){}
    }
    int dp(int d){return Math.round(d*getResources().getDisplayMetrics().density);}
    LinearLayout box(boolean row){
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(row?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        if(row)l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    <T extends View>T add(LinearLayout parent,T v,int w,int h,int top,float weight){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(w<1?w:dp(w),h<1?h:dp(h),weight);
        lp.topMargin=dp(top);parent.addView(v,lp);return v;
    }
    <T extends View>T put(LinearLayout p,T child,int top){return add(p,child,ALL,AUTO,top,0);}
    boolean ru;
    Sprites art;
    View shade;
    int width,gap;
    String tr(String en,String russian){return ru?russian:en;}
    String tr(String en){return ru?QueueService.translate(this,en):en;}
    void hint(View v,String id){v.setTag(id);}
    GradientDrawable tile(int color,int edge,int r){
        GradientDrawable g=new GradientDrawable();g.setColor(color);
        if(edge!=0)g.setStroke(Math.max(1,dp(1)),edge);return g;
    }
    void sharp(TextView t){
        t.setTypeface(font);t.setIncludeFontPadding(false);
        t.setPaintFlags(t.getPaintFlags()&~(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG|Paint.FILTER_BITMAP_FLAG));
    }
    TextView label(String t,int size,int color,int weight){
        TextView v=new TextView(this);v.setText(t);v.setTextColor(color);
        if(legal!=null||!Legal.accepted(this)){
            v.setTextSize(size);v.setTypeface(Typeface.create(Typeface.DEFAULT,weight,false));
        }else{
            v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,size);sharp(v);
        }
        return v;
    }
    void tap(View v,Runnable r){
        v.setClickable(true);v.setFocusable(true);v.setOnClickListener(x->r.run());
        if(legal==null&&Legal.accepted(this))v.setOnTouchListener((c,e)->{
            int a=e.getActionMasked();
            if(a==MotionEvent.ACTION_DOWN||a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL){
                float scale=a==MotionEvent.ACTION_DOWN?.945f:1f;
                c.setScaleX(scale);c.setScaleY(scale);
            }return false;
        });
        v.setAccessibilityDelegate(new View.AccessibilityDelegate(){
            @Override public void onInitializeAccessibilityNodeInfo(View x,android.view.accessibility.AccessibilityNodeInfo info){
                super.onInitializeAccessibilityNodeInfo(x,info);info.setClassName("android.widget.Button");
            }
        });
    }
    final class Control extends TextView{
        final String border,mark;
        final boolean selected,negative;
        final int size;
        Control(String id,String t,String frame,String icon,int sp,boolean active,boolean inverse,Runnable job){
            super(MainActivity.this);border=frame;mark=icon;size=sp;selected=active;negative=inverse;
            setText(t);setTag(id);setGravity(Gravity.CENTER);sharp(this);
            // TextView's scrolling single-line layout can move a centered canvas far off screen.
            setMaxLines(1);setHorizontallyScrolling(false);setSelected(active);
            setTextColor(inverse?bg:ink);setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,size);
            setMinHeight(dp(44));setMinWidth(dp(35));
            if(job!=null)tap(this,job);
        }
        @Override public void onDraw(Canvas c){
            int saved=c.save();
            c.translate(getScrollX(),getScrollY());
            int w=getWidth(),h=getHeight();String t=getText().toString();
            Paint pen=getPaint();pen.setAntiAlias(false);pen.setTextSize(dp(size));
            pen.setColor(negative?bg:ink);
            int iw=0,ih=0,margin=0;
            if(mark!=null){
                Sprites.Part m=art.get(mark);
                iw=dp(m.w);ih=dp(m.h);margin=t.isEmpty()?0:dp(6);
            }
            int available=Math.max(1,w-iw-margin-dp(12));
            float tw=pen.measureText(t);
            if(tw>available){pen.setTextSize(pen.getTextSize()*available/tw);tw=pen.measureText(t);}
            int slot=iw+margin+Math.round(tw);
            if(border!=null){
                Bitmap frame=art.frame(border,Math.max(1,Math.round(w/art.density)),Math.max(1,Math.round(h/art.density)),light,
                    selected?Math.round(slot/art.density)+6:0,0);
                c.drawBitmap(frame,null,new Rect(0,0,w,h),new Paint(0));
            }
            int x=(w-slot)/2;
            if(mark!=null)art.icon(c,mark,x,(h-ih)/2,iw,ih,light!=negative);
            pen.setTextAlign(Paint.Align.LEFT);
            c.drawText(t,x+iw+margin,Math.round(h*.5f-(pen.ascent()+pen.descent())*.5f+pen.getTextSize()*.105f),pen);
            c.restoreToCount(saved);
        }
    }
    TextView key(String id,String title,String frame,String mark,int size,boolean on,Runnable job){
        return new Control(id,title,frame,mark,size,on,"white".equals(frame),job);
    }
    TextView button(String t,boolean primary,Runnable onClick){
        TextView b=label(t,14,ink,primary?600:400);
        b.setGravity(Gravity.CENTER);b.setPadding(dp(6),dp(8),dp(6),dp(8));b.setMinHeight(dp(44));
        b.setBackground(tile(bg,line,0));tap(b,onClick);return b;
    }
    TextView action(String text,Runnable r){
        if(legal==null&&Legal.accepted(this))return key("",text,null,null,18,false,r);
        TextView t=button(text,false,r);t.setMinWidth(dp(44));return t;
    }
    void enable(View v,boolean yes){v.setEnabled(yes);v.setAlpha(yes?1:.42f);}
    interface Select {void set(int index);}
    LinearLayout strip(String[] titles,int pick,boolean thin,Select fn){
        LinearLayout l=box(true);
        for(int i=0;i<titles.length;i++){
            int n=i;
            TextView t=add(l,button(titles[i],pick==i,()->fn.set(n)),0,AUTO,0,1);
            t.setTextSize(13);t.setPadding(0,dp(4),0,dp(4));
            if(n==pick)t.setPaintFlags(t.getPaintFlags()|Paint.UNDERLINE_TEXT_FLAG);
        }
        return l;
    }
    TextView inRow(LinearLayout row,TextView b,int h){
        boolean after=row.getChildCount()>0;
        add(row,b,0,h,0,1);
        if(after)((LinearLayout.LayoutParams)b.getLayoutParams()).leftMargin=dp(6);
        return b;
    }
    void hideKeyboard(){
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(root.getWindowToken(),0);
        root.requestFocus();
    }
    void drawPage(){
        closeSheet();
        bg=light?Color.WHITE:Color.BLACK;ink=light?Color.BLACK:Color.WHITE;
        muted=ink;slot=bg;line=light?0xff999999:0xff666666;accent=ink;
        root.removeAllViews();root.setBackgroundColor(bg);root.setFocusableInTouchMode(true);root.requestFocus();
        getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(bg);
        View decor=getWindow().getDecorView();
        decor.setSystemUiVisibility(light?View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0);
        if(!Legal.accepted(this)){legal=new Legal(this,false);return;}
        width=getResources().getConfiguration().screenWidthDp;
        gap=Math.max(12,Math.min(38,(int)(getResources().getConfiguration().screenHeightDp*.037f)));
        scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);scroll.setFillViewport(true);
        root.addView(scroll,new FrameLayout.LayoutParams(ALL,ALL));
        page=box(false);page.setGravity(Gravity.CENTER_VERTICAL);
        int px=dp(Math.max(width<=360?12:16,(width-494)/2));
        page.setPadding(px,dp(13),px,dp(25));
        scroll.addView(page,new ScrollView.LayoutParams(ALL,AUTO));
        LinearLayout head=put(page,box(true),0);
        ImageView logo=add(head,new ImageView(this),52,52,0,0);
        ((LinearLayout.LayoutParams)logo.getLayoutParams()).leftMargin=-dp(7);
        try(InputStream f=getAssets().open(light?"mark-light.png":"icon.png")){
            BitmapDrawable d=new BitmapDrawable(getResources(),BitmapFactory.decodeStream(f));
            d.setFilterBitmap(false);d.setAntiAlias(false);logo.setImageDrawable(d);
        }catch(IOException ignored){}
        TextView title=add(head,label("YTMD",31,ink,500),0,AUTO,0,1);
        title.setPadding(dp(5),dp(6),0,0);title.setAccessibilityHeading(true);
        TextView tg=add(head,key("telegram","",null,"phoneTelegram",18,false,this::channel),48,48,0,0);
        tg.setContentDescription("Telegram");
        TextView gear=add(head,key("settings","",null,"phoneSettings",18,false,this::settings),48,48,0,0);
        gear.setContentDescription(tr("Settings","Настройки"));
        body=put(page,box(false),gap+8);
        previous="";screen="";refresh();
    }
    void path(){
        String loc=QueueService.prefs(this).getString("folder","");
        if(loc.isEmpty())loc=new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),"YTMD").getAbsolutePath();
        android.text.SpannableString s=new android.text.SpannableString(loc+"\u00A0\uFFFC");
        Drawable next=art.tile("next",light,0,0);next.setBounds(0,0,dp(13),dp(20));
        s.setSpan(new android.text.style.ImageSpan(next,android.text.style.ImageSpan.ALIGN_BASELINE),s.length()-1,s.length(),33);
        folderLabel=put(body,label("",width<=360?16:18,ink,450),7);
        folderLabel.setText(s);folderLabel.setTag("pick");folderLabel.setTextDirection(View.TEXT_DIRECTION_LTR);
        folderLabel.setGravity(Gravity.CENTER);folderLabel.setMinHeight(dp(46));folderLabel.setPadding(dp(6),dp(9),dp(6),dp(5));
        folderLabel.setContentDescription(tr("Download folder ","Папка загрузок ")+loc);
        tap(folderLabel,this::choose);
    }
    void form(){
        links.mount(body);
        controls=put(body,box(false),gap-6);updateChoices();
        choice=add(body,key("start",links.count()>1?tr("Download all","Скачать всё"):tr("Download","Скачать"),"phoneDownload","down",26,false,this::startDownload),ALL,54,gap+4,0);
        path();
    }
    void updateChoices(){
        controls.removeAllViews();
        LinearLayout line=put(controls,box(true),0);
        for(int i=0;i<2;i++){
            boolean v=i==1,on=v==video;
            inRow(line,key(v?"video":"audio",v?tr("Video","Видео"):tr("Audio","Аудио"),
                v?(on?"filmOn":"phoneVideo"):(on?"audioOn":"phoneAudio"),v?"video":"music",23,on,()->{
                    video=v;savePrefs();hideKeyboard();updateChoices();
                }),46);
        }
        LinearLayout row=put(controls,box(true),Math.max(11,gap-5));
        String[] title=video?new String[]{tr("Best","Макс"),"1080p","720p","480p","360p"}:new String[]{"M4A","MP3 192","MP3 320"};
        for(int i=0;i<title.length;i++){
            int n=i;boolean on=n==(video?quality:audio);
            String face=video?"v"+i:on?new String[]{"aac","low","high"}[i]:new String[]{"phoneAac","phoneLow","phoneHigh"}[i];
            inRow(row,key("format"+i,title[i],face+(on?"On":""),null,video?16:20,on,()->{
                if(video)quality=n;else audio=n;savePrefs();hideKeyboard();updateChoices();
            }),44);
        }
    }
    void startDownload(){
        try{
            JSONArray all=links.payload();
            if(all==null)return;
            JSONObject req=new JSONObject().put("links",all).put("action","start").put("mode",video?"mp4":audio>0?"mp3":"m4a")
                .put("rate",audio==2?320:192).put("cap",new int[]{0,1080,720,480,360}[quality]);
            launch(req);
        }catch(JSONException e){toast("Check the links and try again.");}
    }
    void send(String action){
        try{launch(new JSONObject().put("action",action));}catch(JSONException ignored){}
    }
    void launch(JSONObject request){
        if(legal!=null||!Legal.accepted(this)||QueueService.busy||afterPermission!=null)return;
        hideKeyboard();
        try{runQueue(request.toString(),request.getString("action"));refresh();}
        catch(Exception e){toast("Unable to start. Try again.");}
    }
    void refresh(){
        if(shade!=null||legal!=null||!Legal.accepted(this))return;
        JSONObject s=QueueService.state;if(s==null)return;
        boolean busy=QueueService.busy;
        String status=s.optString("status","idle");
        if("idle".equals(status)){
            if(!"idle".equals(screen)){
                body.removeAllViews();screen="idle";previous="";form();scroll.scrollTo(0,0);
            }
            if(!inbox.isEmpty()){
                links.insert(links.items.size()-1,TextUtils.join("\n",inbox));inbox.clear();
            }
            return;
        }
        String id=s.toString()+busy;
        if(screen.equals("job")&&previous.equals(id))return;
        if(!"job".equals(screen))scroll.scrollTo(0,0);
        screen="job";previous=id;body.removeAllViews();
        int n=s.optInt("total"),cur=s.optInt("current"),ok=s.optInt("done"),failed=s.optInt("failed"),pct=s.optInt("pct");
        boolean test=s.optBoolean("test")||status.equals("tested"),complete=status.equals("finished");
        boolean error=status.equals("error"),paused=status.equals("paused");
        String title=complete?s.optString("last"):s.optString("title");
        String mode=s.optString("mode").toUpperCase(Locale.ROOT);
        String tag=test?tr("Offline self-test"):(n>1&&cur>0&&!complete?tr("Item ","Файл ")+cur+tr(" of "," из ")+n:n>1?tr("Queue","Очередь"):tr("Download","Загрузка"));
        LinearLayout row=put(body,box(true),0);
        add(row,label(tag,17,ink,500),0,AUTO,0,1);add(row,label(mode,17,ink,500),AUTO,AUTO,0,0);
        put(body,label(tr(s.optString("stage","Preparing")),25,ink,500),10).setTag("stage");
        if(!title.isEmpty()){
            TextView t=put(body,label(test||"Reading playlist".equals(title)?tr(title):title,19,ink,500),8);
            t.setMaxLines(3);t.setEllipsize(TextUtils.TruncateAt.END);
        }
        if(!error&&!paused&&(!complete||ok>0)){
            LinearLayout meters=put(body,box(true),gap);
            meter(meters,pct,0,1);
            add(meters,label("  "+pct+"%",18,ink,400),AUTO,AUTO,0,0);
        }
        if(n>0){
            int ratio=Math.min(100,(ok+failed)*100/n);
            boolean more=n>1&&!complete&&!error;
            LinearLayout stats=put(body,box(true),gap);
            add(stats,label(tr("","Сохранено ")+ok+tr(" of "," из ")+n+tr(" saved","")+(failed>0?tr(" / Failed "," / Ошибок ")+failed:""),16,ink,400),0,AUTO,0,1);
            if(more){add(stats,label(tr("Queue ","Очередь ")+ratio+"%",16,ink,400),AUTO,AUTO,0,0);meter(body,ratio,6,0);}
        }
        String[] keys={"duplicates","noCover","missing","sourceErrors"};
        String[] notes={tr("Duplicates skipped","Пропущено повторов"),tr("Missing covers","Без обложек"),tr("Unavailable","Недоступно"),tr("Playlist issues","Ошибок плейлиста")};
        for(int i=0;i<keys.length;i++)if(s.optInt(keys[i])>0)put(body,label(notes[i]+"  "+s.optInt(keys[i]),16,ink,500),7);
        JSONArray errs=s.optJSONArray("errors");
        if(errs!=null)for(int i=0;i<errs.length();i++)put(body,label(tr(errs.optString(i)),16,0xffed3939,500),8);
        if(busy){
            if(!test&&!complete)add(body,key("pause",tr("Pause"),"white","pause",25,false,()->{
                try{QueueService.pause(this);toast("Pausing…");}catch(IOException e){toast("Unable to pause.");}
            }),ALL,52,gap,0);
        }else{
            boolean issues=failed>0||s.optInt("sourceErrors")>0;
            if(complete&&issues)add(body,key("retry",tr("Retry failed","Повторить ошибки"),"resume",null,21,false,()->send("retry")),ALL,48,gap,0);
            Runnable clear=()->{if(!test&&!error)links.reset();QueueService.clear(this);refresh();};
            LinearLayout actions=put(body,box(true),gap);
            if(paused)inRow(actions,key("resume",tr("Resume","Продолжить"),"resume",null,19,false,()->send("resume")),48);
            if(complete&&ok>0)inRow(actions,key("open",tr("Open last file","Открыть файл"),"open",null,19,false,this::openFile),48);
            inRow(actions,key("again",test||error?tr("Back","Назад"):paused?tr("Clear queue","Очистить"):tr("New download","Скачать ещё"),
                paused?"clear":"new",null,19,false,()->{if(paused||issues)confirm(clear);else clear.run();}),48);
            if(paused||error)path();
        }
    }
    void meter(LinearLayout parent,int pct,int top,int weight){
        View v=add(parent,new View(this),weight==1?0:ALL,20,top,weight);
        v.setContentDescription(pct+"%");v.setBackground(art.tile("rail",light,0,pct));
    }
    void closeSheet(){
        if(shade==null)return;
        root.removeView(shade);shade=null;
        if(Build.VERSION.SDK_INT>=31)scroll.setRenderEffect(null);
        scroll.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
    }
    LinearLayout panel(String frame,String title){
        closeSheet();hideKeyboard();
        scroll.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        FrameLayout back=new FrameLayout(this);shade=back;
        back.setOnClickListener(v->closeSheet());
        root.addView(back,new FrameLayout.LayoutParams(ALL,ALL));
        if(Build.VERSION.SDK_INT>=31)scroll.setRenderEffect(RenderEffect.createBlurEffect(dp(7),dp(7),Shader.TileMode.CLAMP));
        else back.post(()->{
            if(shade!=back||scroll.getWidth()==0)return;
            Bitmap layer=Bitmap.createBitmap(Math.max(1,scroll.getWidth()/dp(10)),Math.max(1,scroll.getHeight()/dp(10)),Bitmap.Config.ARGB_8888);
            Canvas c=new Canvas(layer);c.drawColor(bg);c.scale((float)layer.getWidth()/scroll.getWidth(),(float)layer.getHeight()/scroll.getHeight());scroll.draw(c);
            BitmapDrawable d=new BitmapDrawable(getResources(),layer);d.setFilterBitmap(true);back.setBackground(d);
        });
        ScrollView viewport=new ScrollView(this);viewport.setVerticalScrollBarEnabled(false);
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(dp(Math.min(408,width-24)),AUTO,Gravity.CENTER);
        if(root.getWidth()>0)lp.width=Math.min(lp.width,root.getWidth()-root.getPaddingLeft()-root.getPaddingRight()-dp(18));
        back.addView(viewport,lp);
        LinearLayout box=box(false);box.setTag(frame);box.setGravity(Gravity.CENTER_HORIZONTAL);box.setClickable(true);
        viewport.addView(box,new ScrollView.LayoutParams(ALL,AUTO));
        box.setBackgroundColor(bg);box.setForeground(art.tile(frame,light,0,0));box.setPadding(dp(18),dp(12),dp(18),dp(11));
        LinearLayout head=put(box,box(true),0);
        add(head,label(title,25,ink,500),0,AUTO,0,1);
        TextView x=add(head,key("close","",null,"close",18,false,this::closeSheet),42,42,0,0);
        x.setContentDescription(tr("Close","Закрыть"));
        return box;
    }
    void confirm(Runnable clear){
        LinearLayout box=panel("confirm",tr("Clear queue?","Очистить очередь?"));
        put(box,label(tr("Remove pending downloads? Saved files will stay in their folder.","Убрать загрузки из очереди? Сохранённые файлы останутся в папке."),19,ink,500),9);
        add(box,key("discard",tr("Clear queue","Очистить очередь"),"discard",null,21,false,()->{closeSheet();clear.run();}),ALL,48,18,0);
    }
    void channel(){
        LinearLayout box=panel("channel","");
        TextView t=put(box,label(tr("More about this app and our other projects on our Telegram channel","Больше об этой программе и наших разработках в telegram канале"),21,ink,500),1);
        t.setGravity(Gravity.CENTER);
        TextView go=add(box,key("goChannel",tr("Go to","Перейти"),"go","smallPlane",23,false,()->{
            closeSheet();
            try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://t.me/nbs_st")).addCategory(Intent.CATEGORY_BROWSABLE));}
            catch(Exception e){toast("Unable to open Telegram.");}
        }),165,46,16,0);
        ((LinearLayout.LayoutParams)go.getLayoutParams()).bottomMargin=dp(12);
    }
    void settings(){
        LinearLayout panel=panel("prefs",tr("Settings","Настройки"));
        for(int i=0;i<2;i++){
            boolean lang=i==1;
            LinearLayout row=put(panel,box(true),lang?11:6);
            for(int j=0;j<2;j++){
                boolean right=j==1,active=right==(lang?ru:light);
                String id=lang?(right?"ru":"en"):(right?"light":"dark");
                String txt=lang?(right?"Ru":"En"):(right?tr("Light","Светлая"):tr("Dark","Тёмная"));
                String mark=lang?id+"Flag":right?"sun":"moon";
                TextView b=key(id,txt,(right?"day":"night")+(active?"On":""),mark,width<=360?19:22,active,()->{
                    if(lang)ru=right;else light=right;savePrefs();drawPage();settings();
                });
                if(lang)b.setContentDescription(right?"Русский":"English");
                inRow(row,b,46);
            }
        }
        try{if(new JSONObject(QueueService.snapshot(this)).optBoolean("alertsOff")){
            put(panel,action(tr("Enable notifications","Включить уведомления"),()->{
                closeSheet();startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));
            }),4);
        }}catch(Exception ignored){}
        LinearLayout foot=put(panel,box(true),10);
        int fs=width<=360?14:17;
        TextView ver=add(foot,label("YTMD - 5.0",fs,ink,500),AUTO,AUTO,0,0);
        ver.setSingleLine(true);ver.setTag("version");ver.setPadding(0,dp(3),0,0);
        add(foot,new View(this),0,1,0,1);
        add(foot,key("legal",tr("Legal","Условия"),null,null,fs,false,()->{
            closeSheet();legal=new Legal(this,true);
        }),74,44,0,0);
        add(foot,new View(this),0,1,0,1);
        TextView test=add(foot,key("test",tr("Self-test","Тест"),null,null,fs,false,()->{closeSheet();send("test");}),ru?54:78,44,0,0);
        enable(test,!QueueService.busy&&"idle".equals(screen));
    }
    void toast(String msg){Toast.makeText(this,tr(msg),Toast.LENGTH_LONG).show();}
    void openFile(){
        String file=QueueService.prefs(this).getString("file","");
        if(file.isEmpty()){toast("No saved file.");return;}
        try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(file)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));}
        catch(Exception e){toast("Unable to open the file.");}
    }
    void choose(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION|
            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION|Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        String old=QueueService.prefs(this).getString("tree","");
        if(!old.isEmpty()){
            Uri tree=Uri.parse(old);
            i.putExtra(DocumentsContract.EXTRA_INITIAL_URI,DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree)));
        }
        startActivityForResult(i,TREE);
    }
    void folder(Uri uri) throws Exception {
        SharedPreferences p=QueueService.prefs(this);
        String old=p.getString("tree","");
        String name=DocumentsContract.getTreeDocumentId(uri).replace("primary:",Environment.getExternalStorageDirectory().getAbsolutePath()+"/");
        String key=uri.toString();
        int flags=Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        getContentResolver().takePersistableUriPermission(uri,flags);
        if(!p.edit().putString("tree",key).putString("folder",name).commit())throw new IOException();
        if(!old.isEmpty()&&!old.equals(key))try{getContentResolver().releasePersistableUriPermission(Uri.parse(old),flags);}catch(Exception ignored){}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==TREE&&result==RESULT_OK&&data!=null&&data.getData()!=null){
            try{folder(data.getData());drawPage();}
            catch(Exception e){toast("Persistent access denied. Choose another folder.");}
        }
    }
    void runQueue(String raw,String action) throws Exception{
        if(Build.VERSION.SDK_INT>=33&&!action.equals("test")&&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED&&
            !QueueService.prefs(this).getBoolean("asked",false)){
            afterPermission=raw;
            QueueService.prefs(this).edit().putBoolean("asked",true).apply();
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},ALERTS);
        }else QueueService.begin(this,raw,action);
    }
    @Override public void onRequestPermissionsResult(int code,String[] perms,int[] grants){
        super.onRequestPermissionsResult(code,perms,grants);
        if(code==ALERTS&&afterPermission!=null){
            String raw=afterPermission;afterPermission=null;
            if(grants.length==0||grants[0]!=PackageManager.PERMISSION_GRANTED)
                toast("Notifications are off. Downloads will continue.");
            try{QueueService.begin(this,raw,new JSONObject(raw).getString("action"));refresh();}
            catch(Exception e){toast("Unable to start. Try again.");}
        }
    }
}
