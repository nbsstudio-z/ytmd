package app.ytmd.ru;
import android.app.AlertDialog;
import android.content.*;
import android.content.res.ColorStateList;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.json.*;
import static app.ytmd.ru.MainActivity.ALL;
import static app.ytmd.ru.MainActivity.AUTO;

/** Reads bundled documents offline. An incoming share never counts as consent. */
final class Legal {
    private static volatile JSONObject documents;
    private static synchronized JSONObject docs(Context c) {
        if(documents==null){
            try(InputStream in=c.getAssets().open("legal.json")){
                JSONObject d=new JSONObject(new String(QueueService.bytes(in),StandardCharsets.UTF_8));
                for(String k:new String[]{"version","digest","publisher","terms-ru","terms-en","privacy-ru","privacy-en","notices"})
                    if(d.getString(k).isEmpty())throw new IOException();
                d.getJSONObject("licenses").getString("LGPL-2.1");
                documents=d;
            }catch(Exception e){return null;}
        }
        return documents;
    }
    static SharedPreferences file(Context c){return c.getSharedPreferences("consent",Context.MODE_PRIVATE);}
    static boolean accepted(Context c){
        JSONObject d=docs(c);
        if(d==null)return false;
        try{
            SharedPreferences p=file(c);
            return d.optString("digest").equals(p.getString("digest",null))&&
                    d.optString("version").equals(p.getString("version",null))&&p.getLong("acceptedAt",0)>0;
        }catch(ClassCastException e){return false;}
    }
    final MainActivity a;
    final JSONObject data;
    final boolean review;
    final LinearLayout page;
    final ScrollView scroller;
    final LinearLayout reader;
    final LinearLayout nav;
    int tab=0;
    boolean ru=true;
    CheckBox agree;
    TextView accept,decline;
    String licence=null;
    Legal(MainActivity activity,boolean revisiting){
        a=activity;a.legal=this;ru=a.ru;data=docs(a);
        review=revisiting&&accepted(a);
        a.hideKeyboard();a.root.removeAllViews();
        // Insets must apply before child measurement, including the first frame.
        page=new LinearLayout(a){
            @Override protected void onMeasure(int widthSpec,int heightSpec){
                int inset=Math.max(a.dp(18),(MeasureSpec.getSize(widthSpec)-a.dp(520))/2);
                if(getPaddingLeft()!=inset)setPadding(inset,a.dp(8),inset,a.dp(12));
                super.onMeasure(widthSpec,heightSpec);
            }
        };
        page.setOrientation(LinearLayout.VERTICAL);
        a.root.addView(page,new FrameLayout.LayoutParams(ALL,ALL));
        scroller=a.add(page,new ScrollView(a),ALL,0,0,1);
        scroller.setFillViewport(true);scroller.setVerticalScrollBarEnabled(true);
        reader=a.box(false);scroller.addView(reader,new ScrollView.LayoutParams(ALL,AUTO));
        boolean compact=a.getResources().getConfiguration().screenHeightDp<480 ||
                        a.getResources().getConfiguration().fontScale>1.45f;
        nav=a.box(false);
        if(compact)a.put(reader,nav,0);
        else page.addView(nav,0,new LinearLayout.LayoutParams(ALL,AUTO));
        if(data==null){
            a.put(reader,a.label("Unable to read the terms. Reinstall YTMD.",16,a.ink,500),20);
            a.put(page,a.button("Close",true,a::finishAndRemoveTask),10);
            return;
        }
        if(!review){
            LinearLayout bottom=compact?reader:page;
            agree=a.put(bottom,new CheckBox(a),8);
            agree.setButtonTintList(ColorStateList.valueOf(a.accent));
            agree.setTextColor(a.ink);agree.setTextSize(13);agree.setTypeface(android.graphics.Typeface.DEFAULT);agree.setMinHeight(a.dp(48));
            agree.setPadding(a.dp(7),a.dp(4),0,a.dp(4));agree.setChecked(false);
            agree.setTag("consent");agree.setSaveEnabled(false);
            LinearLayout buttons=a.put(bottom,a.box(true),8);
            a.add(buttons,decline=a.button(ru?"Отказаться":"Decline",false,this::exit),0,AUTO,0,0.42f);
            accept=a.add(buttons,a.button(ru?"Принимаю":"Accept",true,this::save),0,AUTO,0,0.58f);
            ((LinearLayout.LayoutParams)accept.getLayoutParams()).leftMargin=a.dp(10);
            a.enable(accept,false);
            agree.setOnCheckedChangeListener((b,on)->a.enable(accept,on));
        }
        render();
    }
    void render(){
        nav.removeAllViews();if(accept!=null){accept.setText(ru?"Принимаю":"Accept");decline.setText(ru?"Отказаться":"Decline");}
        LinearLayout row=a.put(nav,a.box(true),0);
        TextView title=a.add(row,a.label(review?(ru?"Документы":"Legal"):(ru?"Условия использования":"Before you start"),21,a.ink,750),0,AUTO,0,1);
        title.setAccessibilityHeading(true);
        if(tab<2){
            TextView lang=a.add(row,a.action(ru?"EN":"RU",()->{ru=!ru;render();}),AUTO,AUTO,0,0);
            lang.setContentDescription(ru?"Read in English":"Read in Russian");lang.setTextColor(a.accent);
        }
        if(review)a.add(row,a.action(ru?"Готово":"Done",this::exit),AUTO,AUTO,0,0);
        String who="YTMD  ·  "+data.optString("publisher")+"  ·  "+data.optString("version");
        a.put(nav,a.label(who,12,a.muted,450),1);
        LinearLayout tabs=a.put(nav,a.strip(ru?new String[]{"Условия","Данные","Лицензии"}:new String[]{"Terms","Privacy","Licenses"},tab,false,n->{licence=null;tab=n;render();}),12);
        tabs.setPadding(a.dp(3),a.dp(3),a.dp(3),a.dp(3));
        if(tab==2){
            TextView pick=a.put(nav,a.button((licence==null?(ru?"Компоненты":"Components"):licence)+"  ▾",false,this::choose),8);
            pick.setContentDescription("Select license");
        }else{
            TextView tools=a.put(nav,a.action("yt-dlp · Unlicense     FFmpeg · LGPL 2.1+",()->{tab=2;licence=null;render();}),0);
            tools.setTextColor(a.muted);tools.setTextSize(12);
        }
        if(agree!=null)agree.setText(ru?"Принимаю условия. Буду скачивать только разрешённые материалы.":"I accept the terms and will only download authorized material.");
        View old=reader.findViewWithTag("document");
        if(old!=null)reader.removeView(old);
        LinearLayout doc=a.box(false);doc.setTag("document");
        reader.addView(doc,nav.getParent()==reader?1:0,new LinearLayout.LayoutParams(ALL,AUTO));
        doc.setPadding(a.dp(15),a.dp(14),a.dp(15),a.dp(16));doc.setBackground(a.tile(a.bg,a.line,0));
        String text=tab==2?(licence==null?data.optString("notices"):data.optJSONObject("licenses").optString(licence)):
                             data.optString((tab==0?"terms-":"privacy-")+(ru?"ru":"en"));
        if(tab==2){
            TextView value=a.put(doc,a.label(text,13,a.ink,430),0);
            value.setTextIsSelectable(true);value.setLineSpacing(a.dp(3),1f);
        }else{
            String[] parts=text.split("\n\n");
            for(int i=0;i<parts.length;i++){
                boolean heading=i==0||parts[i].matches("^[0-9]+\\. .*");
                TextView v=a.put(doc,a.label(parts[i],heading?16:14,a.ink,heading?660:410),i==0?0:heading?17:8);
                v.setLineSpacing(a.dp(3),1f);
            }
        }
        if(review&&tab==0)a.put(doc,a.label((ru?"Принято · ":"Accepted · ")+java.text.DateFormat.getDateTimeInstance().format(new Date(file(a).getLong("acceptedAt",0))),12,a.muted,450),14);
        scroller.post(()->scroller.scrollTo(0,0));
    }
    void choose(){
        List<String> names=new ArrayList<>();
        Iterator<String> keys=data.optJSONObject("licenses").keys();
        while(keys.hasNext())names.add(keys.next());
        Collections.sort(names,String.CASE_INSENSITIVE_ORDER);
        for(String key:new String[]{"GPL-3.0","LAME","LGPL-2.1","yt-dlp"}){names.remove(key);names.add(0,key);}
        names.add(0,ru?"Компоненты":"Components");
        String[] titles=names.toArray(new String[0]);titles[2]="FFmpeg · LGPL-2.1";titles[4]="YTMD · GPL-3.0";
        new AlertDialog.Builder(a,a.light?android.R.style.Theme_Material_Light_Dialog_Alert:android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(ru?"Лицензии":"Licenses").setItems(titles,(d,i)->{licence=i==0?null:names.get(i);render();}).show();
    }
    void save(){
        if(!agree.isChecked()||review)return;
        long now=System.currentTimeMillis();
        boolean ok=file(a).edit().clear().putString("version",data.optString("version"))
            .putString("digest",data.optString("digest")).putLong("acceptedAt",now).commit();
        if(ok&&accepted(a)){a.ru=ru;a.savePrefs();a.legal=null;a.drawPage();}
        else{file(a).edit().clear().commit();a.toast("Could not save your choice. Check local storage.");}
    }
    void exit(){
        if(review){a.legal=null;a.drawPage();a.settings();}
        else{a.inbox.clear();a.finishAndRemoveTask();}
    }
}
