package app.ytmd.ru;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.util.LruCache;
import java.io.*;
import java.util.*;
import org.json.*;

/** One atlas pixel per dp. Join edges at the closest matching seam. */
final class Sprites {
    private final Bitmap sheet;
    private final JSONObject table;
    private final HashMap<String,Part> pieces=new HashMap<>();
    private final LruCache<String,Bitmap> cache=new LruCache<>(92);
    final float density;
    static final class Part {
        int w,h;int[] p;boolean color;
    }
    Sprites(Context c){
        density=c.getResources().getDisplayMetrics().density;
        try(InputStream s=c.getAssets().open("atlas.png");InputStream j=c.getAssets().open("rects.json")){
            sheet=BitmapFactory.decodeStream(s);
            table=new JSONObject(new String(QueueService.bytes(j),"UTF-8"));
        }catch(Exception e){throw new IllegalStateException(e);}
    }
    Part get(String id){
        Part s=pieces.get(id);if(s!=null)return s;
        JSONArray r=table.optJSONArray(id);
        if(r==null)throw new IllegalArgumentException(id);
        s=new Part();s.w=r.optInt(2);s.h=r.optInt(3);
        s.color=Arrays.asList("red","cyan","flag").contains(r.optString(4));
        s.p=new int[s.w*s.h];sheet.getPixels(s.p,0,s.w,r.optInt(0),r.optInt(1),s.w,s.h);
        pieces.put(id,s);return s;
    }
    static int[] splice(Part s,boolean vert,int target){
        int n=vert?s.h:s.w,thick=vert?s.w:s.h,d=target-n;
        int[] a=new int[target];for(int i=0;i<target;i++)a[i]=i;
        if(d==0)return a;
        int len=Math.min(Math.abs(d),Math.max(1,(int)(n*.28)));
        int center=(n-(d<0?-d:len))/2;
        int best=Math.max(0,center),score=Integer.MAX_VALUE,limit=Math.min(35,(int)(Math.min(target,n)*.22));
        for(int q=Math.max(1,center-limit);q<=center+limit;q++){
            int right=q+(d<0?-d:len);
            if(right>=n-1)continue;
            int l=d<0?q-1:right-1,r=d<0?right:q,cost=Math.abs(q-center);
            for(int j=0;j<thick;j++){
                int edge=Math.min(j,thick-1-j);
                if(edge>13)continue;
                int a1=s.p[vert?l*s.w+j:j*s.w+l],b1=s.p[vert?r*s.w+j:j*s.w+r];
                if((a1==0)!=(b1==0))cost+=edge<8?150:25;
            }
            if(cost<score){score=cost;best=q;}
        }
        for(int i=best;i<target;i++)a[i]=d<0?i-d:i<best+d?best+(i-best)%len:i-d;
        return a;
    }
    Bitmap frame(String id,int w,int h,boolean light,int slot,int progress){
        Part s=get(id);
        if(s.color)light=false;
        String key=id+"/"+w+"/"+h+"/"+light+"/"+slot+"/"+progress;
        Bitmap image=cache.get(key);if(image!=null)return image;
        int[] xx=splice(s,false,w),yy=splice(s,true,h),out=new int[w*h];
        for(int x=0;x<w;x++){
            boolean blank=slot>0&&Math.abs(2*x+1-w)<=slot;
            int top=6,bottom=h-7;
            if(blank){
                for(int y=0;y<Math.min(11,h);y++)if(s.p[yy[y]*s.w+xx[x]]!=0){top=Math.max(top,y);break;}
                for(int y=h-1;y>=Math.max(h-11,0);y--)if(s.p[yy[y]*s.w+xx[x]]!=0){bottom=Math.min(bottom,y);break;}
            }
            for(int y=0;y<h;y++)if(!blank||y<=top||y>=bottom){
                int c=s.p[yy[y]*s.w+xx[x]];
                if(c!=0)out[y*w+x]=light?Color.BLACK:c;
            }
        }
        if(progress>0){
            Part hatch=get("hatch");
            int end=3+Math.round((w-6)*Math.min(progress,100)/100f);
            for(int x=4;x<end;x++){
                int t=0,b=h-1;
                while(t<h/2&&out[t*w+x]==0)t++;
                while(b>h/2&&out[b*w+x]==0)b--;
                for(int y=t+1;y<b;y++)if(hatch.p[Math.floorMod(y+(hatch.h-h)/2,hatch.h)*hatch.w+x%(hatch.w-6)+2]!=0)
                    out[y*w+x]=light?Color.BLACK:Color.WHITE;
            }
        }
        image=Bitmap.createBitmap(out,w,h,Bitmap.Config.ARGB_8888);cache.put(key,image);return image;
    }
    Drawable tile(String id,boolean light,int slot,int progress){
        return new Drawable(){
            final Paint pen=new Paint(0);
            public void draw(Canvas c){
                Rect b=getBounds();if(b.isEmpty())return;
                int w=Math.max(1,Math.round(b.width()/density)),h=Math.max(1,Math.round(b.height()/density));
                pen.setFilterBitmap(false);
                c.drawBitmap(frame(id,w,h,light,slot,progress),null,b,pen);
            }
            public int getOpacity(){return PixelFormat.TRANSLUCENT;}
            public void setAlpha(int a){pen.setAlpha(a);}
            public void setColorFilter(ColorFilter f){pen.setColorFilter(f);}
        };
    }
    void icon(Canvas c,String name,int x,int y,int w,int h,boolean light){
        Part p=get(name);
        c.drawBitmap(frame(name,p.w,p.h,light,0,0),null,new Rect(x,y,x+w,y+h),new Paint(0));
    }
}
