package app.carbon.rounds;

import android.content.*;
import android.graphics.*;
import android.view.*;
import java.io.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=32,qualifiers="w392dp-h820dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RenderTest {
    @Test public void islandWidth(){
        android.text.TextPaint paint=new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
        paint.setTextSize(32);
        float chipWidth=paint.measureText(Island.chip("30:00"));
        for(int i=0;i<=1800;i++){
            String chip=Island.chip(Island.clock(i*1000L));
            Assert.assertEquals(5,chip.codePointCount(0,chip.length()));
            Assert.assertEquals(chipWidth,paint.measureText(chip),0.1f);
            Assert.assertEquals(Island.clock(i*1000L),java.text.Normalizer.normalize(chip,java.text.Normalizer.Form.NFKC));
        }
    }
    @Test public void widths() throws Exception {
        for(int width:new int[]{320,360,392,412,480}){
            RuntimeEnvironment.setQualifiers("w"+width+"dp-h820dp-xhdpi");
            float scale=width==320?1.5f:width==360?1.15f:1f;
            RuntimeEnvironment.setFontScale(scale);
            Context c=RuntimeEnvironment.getApplication();
            org.json.JSONArray list=Sync.read(new FileInputStream("tests/response.json"));
            long time=System.currentTimeMillis();
            for(int i=0;i<list.length();i++)list.getJSONObject(i).put("startTimeSeconds",time/1000+86400*(18-i))
                .put("name","Educational Codeforces Round 192 (Rated for Div. 2) — Финал олимпиады по информатике");
            Wake.prefs(c).edit().clear().putBoolean("asked",true).putString("list",list.toString()).putLong("attempt",time).commit();
            var ctl=Robolectric.buildActivity(Main.class).setup();
            Main main=ctl.get();main.busy=false;
            var edit=main.p.edit().putLong("regAt",time).putLong("updated",time);
            for(Plan.Round r:Sync.cached(c))edit.putString("reg:"+r.key(),"OPEN:"+r.start);
            edit.commit();
            for(int theme:new int[]{2,1}) for(String accent:CarbonPalette.KEYS){
                for(boolean settings:new boolean[]{false,true}){
                    main.settings=settings;main.p.edit().putInt("theme",theme).putString("accent",accent).apply();main.render(false);
                    Assert.assertEquals(CarbonPalette.of(theme==2,accent).accent,main.accent);
                    int w=main.dp(width);
                    main.root.measure(View.MeasureSpec.makeMeasureSpec(w,1073741824),View.MeasureSpec.makeMeasureSpec(1640,1073741824));
                    main.root.layout(0,0,w,1640);
                    if(width==320&&theme==2&&accent.equals("amber"))save(main.root,settings?"large":"compact");
                    verify(main.root);
                    if(!settings){
                        Assert.assertEquals(Typeface.create(Typeface.DEFAULT,700,false),main.countdown.getTypeface());
                        android.text.Layout lines=main.countdown.getLayout();
                        Assert.assertTrue("Timer offscreen at "+width+": "+lines.getLineRight(0)+" / "+main.countdown.getWidth(),lines.getLineLeft(0)>=-1 && lines.getLineRight(0)<=main.countdown.getWidth()+1);
                        Assert.assertEquals("countdown at "+width,1,main.countdown.getLineCount());
                        Assert.assertTrue(main.countdown.getLayout().getLineWidth(0)<=main.countdown.getWidth()+1);
                    }
                }
            }
            ctl.pause().stop().destroy();
        }
    }
    void verify(View v){
        if(v instanceof android.widget.TextView){
            var t=(android.widget.TextView)v;
            if(t.getText().length()>0)Assert.assertTrue("No space for "+t.getText(),t.getWidth()>0 && t.getLineCount()>0);
            if(t.isSelected() && t.isClickable())Assert.assertTrue("Missing label",t.getLayout().getLineWidth(0)>0);
            if(t.getText().toString().matches("Регистрация|Пропустить|Система|Светлая|Тёмная"))
                Assert.assertEquals(t.getText().toString(),1,t.getLineCount());
        }
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++){
                View child=group.getChildAt(i);
                Assert.assertTrue("Overflow "+child,child.getLeft()>=0 && child.getRight()<=group.getWidth());
                verify(child);
            }
        }
    }
    @Test public void screens() throws Exception {
        Context c=RuntimeEnvironment.getApplication();
        org.json.JSONArray list=Sync.read(new FileInputStream("tests/response.json"));
        long time=System.currentTimeMillis();
        for(int i=0;i<list.length();i++)list.getJSONObject(i).put("startTimeSeconds",time/1000+3600+86400*(7-i));
        Wake.prefs(c).edit().putString("list",list.toString()).putLong("attempt",time).putInt("theme",2).commit();
        org.robolectric.android.controller.ActivityController<Main> ctrl=Robolectric.buildActivity(Main.class).setup();
        Main main=ctrl.get();
        SharedPreferences.Editor edit=main.p.edit().putBoolean("offline",false).putLong("regAt",System.currentTimeMillis());
        int count=0;
        for(Plan.Round r:Sync.cached(c))edit.putString("reg:"+r.key(),(count++<3?"OPEN:":"WAIT:")+r.start);
        edit.putString("cfUser","tester").putStringSet("joined",java.util.Collections.singleton("2304")).putLong("updated",System.currentTimeMillis()).commit();
        main.busy=false;main.render(false);
        draw(main,"dark");
        main.p.edit().putInt("theme",1).apply();main.render(false);draw(main,"daylight");
        main.p.edit().putInt("theme",2).apply();main.render(false);
        android.widget.ImageView logo=new android.widget.ImageView(main);
        logo.setImageResource(R.drawable.icon);
        logo.measure(View.MeasureSpec.makeMeasureSpec(184,1073741824),View.MeasureSpec.makeMeasureSpec(184,1073741824));
        logo.layout(0,0,184,184);
        save(logo,"icon");
        main.save(main.p.edit().putStringSet("skip",java.util.Collections.singleton("2304")));
        draw(main,"skip");
        main.save(main.p.edit().putInt("theme",1));
        draw(main,"day");
        main.settings=true;
        main.save(main.p.edit().putInt("theme",1));
        draw(main,"light");
        ctrl.pause().stop().destroy();
        Wake.prefs(c).edit().putInt("theme",2).commit();
        org.robolectric.android.controller.ActivityController<Portal> portal=Robolectric.buildActivity(Portal.class,Portal.intent(c,0)).setup();
        drawView(portal.get().findViewById(android.R.id.content),"portal");
        portal.pause().stop().destroy();
    }
    void draw(Main main,String name)throws Exception {
        drawView(main.root,name);
    }
    void drawView(View v,String name)throws Exception {
        v.measure(View.MeasureSpec.makeMeasureSpec(784,1073741824),View.MeasureSpec.makeMeasureSpec(1640,1073741824));
        v.layout(0,0,784,1640);
        save(v,name);
    }
    void save(View v,String name)throws Exception {
        Bitmap bmp=Bitmap.createBitmap(v.getWidth(),v.getHeight(),Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(bmp));
        try(OutputStream out=new FileOutputStream(new File(System.getProperty("preview.dir",System.getProperty("java.io.tmpdir")),name+".png"))){
            bmp.compress(Bitmap.CompressFormat.PNG,100,out);
        }
    }
}
