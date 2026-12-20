package app.ytmd.ru;
import android.content.*;
import android.content.ClipboardManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.net.Uri;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;
import java.util.regex.*;
import org.json.*;

/** Link list with recycled views and a single trailing input. */
final class LinkEditor extends BaseAdapter {
    static final Pattern YT=Pattern.compile("(?:^|[\\s<(])((?:https?://)?(?:(?:www|m|music)\\.)?(?:youtube(?:-nocookie)?\\.com|youtu\\.be)/[^\\s<>\"'«»]+)",Pattern.CASE_INSENSITIVE);
    static final Pattern PL=Pattern.compile("[?&]list=[\\w-]+");
    static final Pattern ONLY_LIST=Pattern.compile("/(?:playlist|embed/videoseries)/?\\?",Pattern.CASE_INSENSITIVE);
    static final Pattern MULTI=Pattern.compile("\\s+(?:https?://|(?:www\\.)?youtu)",Pattern.CASE_INSENSITIVE);
    final MainActivity a;
    final ArrayList<Entry> items=new ArrayList<>();
    ListView list;
    LinearLayout multi;
    TextView size;
    long seq;
    static final class Entry {
        long id;
        String link;
        boolean whole;
        Entry(long i,String t){id=i;link=t;}
        boolean hasOption(){return link.contains("list=")&&PL.matcher(link).find()&&!ONLY_LIST.matcher(link).find();}
    }
    LinkEditor(MainActivity host){a=host;reset();}
    void reset(){items.clear();items.add(new Entry(++seq,""));}
    void mount(LinearLayout parent){
        if(list!=null)list.setAdapter(null);
        list=a.add(parent,new ListView(a),-1,62,0,0);
        list.setSelector(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));list.setDivider(null);
        list.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);list.setItemsCanFocus(true);
        list.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);list.setVerticalScrollBarEnabled(true);
        list.setOnTouchListener((v,e)->{if(list.canScrollVertically(-1)||list.canScrollVertically(1))v.getParent().requestDisallowInterceptTouchEvent(true);return false;});
        list.setAdapter(this);
        multi=a.put(parent,a.box(true),0);
        size=a.add(multi,a.label("",13,a.muted,500),0,-2,0,1);
        a.add(multi,a.action(a.tr("Clear all","Очистить"),()->{a.hideKeyboard();reset();changed(true);}),-2,-2,0,0);
        changed(false);
    }
    int count(){int n=0;for(Entry e:items)if(!e.link.isEmpty())n++;return n;}
    void changed(boolean refresh){
        int n=count();
        if(a.choice!=null)a.choice.setText(n>1?a.tr("Download all","Скачать всё"):a.tr("Download","Скачать"));
        multi.setVisibility(n>1?View.VISIBLE:View.GONE);size.setText(a.tr("Links ","Ссылок ")+n);
        int height=0;
        for(int i=0;i<Math.min(4,items.size());i++)height+=items.get(i).hasOption()?106:62;
        int px=a.dp(Math.min(252,height));
        if(px!=list.getLayoutParams().height){list.getLayoutParams().height=px;list.requestLayout();}
        if(refresh)notifyDataSetChanged();
    }
    @Override public int getCount(){return items.size();}
    @Override public Entry getItem(int i){return items.get(i);}
    @Override public long getItemId(int i){return items.get(i).id;}
    @Override public boolean hasStableIds(){return true;}
    @Override public boolean isEnabled(int i){return false;}
    @Override public boolean areAllItemsEnabled(){return false;}
    @Override public View getView(int i,View recycled,ViewGroup parent){
        Row r=recycled==null?new Row():(Row)recycled.getTag();
        r.bind(items.get(i),i);return r.wrap;
    }
    void focus(int i){
        if(i<0||i>=items.size())return;
        list.setSelection(i);
        list.post(()->{
            View v=list.getChildAt(i-list.getFirstVisiblePosition());
            if(v!=null&&v.getTag() instanceof Row){
                Row row=(Row)v.getTag();row.edit.requestFocus();
                a.getSystemService(InputMethodManager.class).showSoftInput(row.edit,InputMethodManager.SHOW_IMPLICIT);
            }
        });
    }
    void normalize(Entry keep){
        for(int i=items.size()-2;i>=0;i--)
            if(items.get(i)!=keep&&items.get(i).link.isEmpty())items.remove(i);
        if(items.isEmpty()||!items.get(items.size()-1).link.isEmpty())items.add(new Entry(++seq,""));
    }
    void paste(int at){
        ClipboardManager cb=a.getSystemService(ClipboardManager.class);
        ClipData c=cb.getPrimaryClip();
        if(c==null||c.getItemCount()==0||c.getItemAt(0).getText()==null){a.toast("Clipboard is empty.");return;}
        insert(at,c.getItemAt(0).getText().toString());
    }
    void insert(int at,String text){
        if(at<0||at>=items.size())return;
        String raw=text.trim();
        if(raw.isEmpty()){a.toast("Clipboard is empty.");return;}
        ArrayList<String> values=new ArrayList<>();
        Matcher matcher=YT.matcher(raw);
        while(matcher.find())values.add(matcher.group(1).replaceFirst("[,;.)]+$",""));
        if(values.isEmpty())Collections.addAll(values,raw.split("\\s+"));
        for(String v:values)if(v.length()>4096){a.toast("Link too long. Check your clipboard.");return;}
        Entry e=items.get(at);e.link=values.get(0);e.whole=false;
        List<Entry> next=new ArrayList<>();
        for(int i=1;i<values.size();i++)next.add(new Entry(++seq,values.get(i)));
        items.addAll(at+1,next);
        normalize(null);changed(true);
        int target=Math.min(items.size()-1,at+values.size()-1);
        if(target>=3)list.post(()->list.setSelection(target));
    }
    boolean valid(Entry e){
        try{
            String s=e.link;
            if(s.length()>4096||s.contains("\\")||s.matches(".*\\s.*"))return false;
            Uri u=Uri.parse(s.matches("(?i)^https?://.*")?s:"https://"+s);
            if(u.getHost()==null||u.getUserInfo()!=null||u.getPort()!=-1)return false;
            String h=u.getHost().toLowerCase(Locale.ROOT);
            List<String> p=u.getPathSegments();
            String vid=null,pl=u.getQueryParameter("list");
            if(h.matches("(www\\.)?youtu\\.be")&&p.size()==1)vid=p.get(0);
            else if(h.matches("((www|m|music)\\.)?youtube\\.com|(www\\.)?youtube-nocookie\\.com")){
                if(p.size()==1&&"watch".equals(p.get(0)))vid=u.getQueryParameter("v");
                else if(p.equals(Arrays.asList("playlist"))||p.equals(Arrays.asList("embed","videoseries")))vid=null;
                else if(p.size()==2&&p.get(0).matches("shorts|embed|live|v"))vid=p.get(1);
                else return false;
            }else return false;
            if(e.whole||TextUtils.isEmpty(vid))return pl!=null&&!pl.startsWith("RD")&&pl.matches("[\\w-]{8,160}");
            return vid.matches("[\\w-]{11}");
        }catch(Exception ex){return false;}
    }
    JSONArray payload() throws JSONException{
        JSONArray result=new JSONArray();
        for(int i=0;i<items.size();i++){
            Entry e=items.get(i);
            if(e.link.isEmpty())continue;
            if(!valid(e)){focus(i);a.toast(a.tr("Check link ","Проверьте ссылку ")+(i+1)+a.tr(". Use a YouTube video or public playlist.",". Вставьте адрес видео или открытого плейлиста YouTube."));return null;}
            result.put(new JSONObject().put("url",e.link).put("all",e.whole));
        }
        if(result.length()==0){focus(0);a.toast("Paste a video or playlist link.");return null;}
        return result;
    }
    final class Row {
        Entry bound;
        boolean binding;
        final LinearLayout wrap=a.box(false);
        final LinearLayout field=a.add(wrap,a.box(true),-1,54,0,0);
        final EditText edit;
        final TextView btn;
        final CheckBox check;
        Row(){
            wrap.setTag(this);wrap.setPadding(0,0,0,a.dp(8));
            field.setPadding(a.dp(10),0,a.dp(7),0);outline(false);
            View link=new View(a);link.setBackground(a.art.tile("link",a.light,0,0));a.add(field,link,23,28,0,0);
            edit=new EditText(a){
                @Override public boolean onTextContextMenuItem(int id){
                    if(id==android.R.id.paste||id==android.R.id.pasteAsPlainText){
                        ClipboardManager cb=a.getSystemService(ClipboardManager.class);
                        ClipData c=cb.getPrimaryClip();
                        if(c!=null&&c.getItemCount()>0&&c.getItemAt(0).getText()!=null){
                            String raw=c.getItemAt(0).getText().toString();
                            if(raw.trim().matches("(?s).*\\s+.*")){insert(items.indexOf(bound),raw);return true;}
                        }
                    }
                    return super.onTextContextMenuItem(id);
                }
            };
            edit.setSingleLine(true);edit.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            edit.setImeOptions(EditorInfo.IME_ACTION_NEXT|EditorInfo.IME_FLAG_NO_EXTRACT_UI);
            edit.setBackground(null);edit.setPadding(a.dp(5),a.dp(4),a.dp(4),0);edit.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,a.width<=350?15:18);a.sharp(edit);edit.setTextColor(a.ink);
            edit.setHintTextColor(a.muted);edit.setTypeface(a.font);edit.setHighlightColor(a.light?0x55388172:0x6694cfbe);
            edit.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            a.add(field,edit,0,-1,0,1);
            btn=a.add(field,a.key("paste",a.tr("Paste","Вставить"),"paste",null,a.width<=360?16:18,false,()->{
                int i=items.indexOf(bound);if(i<0)return;
                if(bound.link.isEmpty())paste(i);
                else{items.remove(i);normalize(null);changed(true);}
            }),a.ru?(a.width<=360?78:94):70,36,0,0);
            check=a.add(wrap,new CheckBox(a),-2,44,0,0);
            check.setText(a.tr("Entire playlist","Весь плейлист"));a.sharp(check);check.setButtonTintList(ColorStateList.valueOf(a.accent));check.setTextColor(a.ink);
            check.setTextSize(17);check.setTypeface(a.font);
            check.setOnCheckedChangeListener((b,on)->{if(!binding&&bound!=null)bound.whole=on;});
            edit.setOnFocusChangeListener((v,on)->outline(on));
            edit.setOnEditorActionListener((v,action,key)->{
                if(action==EditorInfo.IME_ACTION_NEXT){focus(items.indexOf(bound)+1);return true;}return false;
            });
            edit.addTextChangedListener(new TextWatcher(){
                public void beforeTextChanged(CharSequence t,int p,int c,int after){}
                public void onTextChanged(CharSequence t,int p,int b,int c){}
                public void afterTextChanged(Editable text){
                    if(binding||bound==null)return;
                    String s=text.toString().trim();
                    int i=items.indexOf(bound);if(i<0)return;
                    if(MULTI.matcher(s).find()){insert(i,s);return;}
                    boolean before=bound.hasOption();
                    bound.link=s;if(!bound.hasOption())bound.whole=false;
                    boolean structure=false;
                    if(!s.isEmpty()&&i==items.size()-1){items.add(new Entry(++seq,""));structure=true;}
                    if(s.isEmpty()&&i==items.size()-2&&items.get(i+1).link.isEmpty()){
                        items.remove(i+1);structure=true;
                    }
                    state(i);changed(structure||before!=bound.hasOption());
                }
            });
        }
        void outline(boolean focus){if(field.getBackground()==null)field.setBackground(a.art.tile("phoneInput",a.light,0,0));}
        void state(int i){
            boolean empty=bound.link.isEmpty();
            btn.setText(empty?a.tr("Paste","Вставить"):"×");btn.setTextSize(empty?14:22);
            btn.setTextColor(empty?a.ink:a.muted);
            btn.setContentDescription(empty?a.tr("Paste","Вставить"):a.tr("Remove link ","Удалить ссылку ")+(i+1));
            check.setVisibility(bound.hasOption()?View.VISIBLE:View.GONE);
            check.setChecked(bound.whole);
        }
        void bind(Entry e,int i){
            binding=true;boolean different=bound!=e;bound=e;
            edit.setHint(i==0?a.tr("Video or playlist","Видео или плейлист"):a.tr("Another link","Ещё ссылка"));
            edit.setContentDescription(a.tr("Link ","Ссылка ")+(i+1));
            if(different||!edit.getText().toString().trim().equals(e.link)){
                edit.setText(e.link);edit.setSelection(e.link.length());
            }
            state(i);binding=false;
        }
    }
}
