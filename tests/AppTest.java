package app.carbon.rounds;

import android.app.*;
import android.content.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.io.*;
import java.time.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;
import static app.carbon.rounds.Wake.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={32,36},qualifiers="w392dp-h820dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.LEGACY)
public class AppTest {
    Context c;
    SharedPreferences p;
    NotificationManager n;
    @Before public void init() {
        c=RuntimeEnvironment.getApplication();
        p=prefs(c);p.edit().clear().putBoolean("asked",true).putLong("attempt",System.currentTimeMillis()).commit();
        n=c.getSystemService(NotificationManager.class);
    }
    void fixture(long offset) {
        p.edit().putString("list","[{\"phase\":\"BEFORE\",\"name\":\"Round A\",\"id\":42,\"durationSeconds\":7200,\"startTimeSeconds\":"+
            (System.currentTimeMillis()/1000+offset)+"}]").apply();
    }
    View find(View v,String text) {
        if(v instanceof TextView && text.contentEquals(((TextView)v).getText()))return v;
        if(v instanceof ViewGroup) {
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++){
                View found=find(group.getChildAt(i),text);
                if(found!=null)return found;
            }
        }
        return null;
    }
    @Test public void registration() throws Exception {
        long now=System.currentTimeMillis();
        String html=new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tests/registration.html")),"UTF-8");
        Map<Integer,String> found=Registration.parse(html,now);
        assertEquals(8,found.size());
        for(int id:new int[]{2302,2303,2304,2305,2300})assertTrue(found.get(id).startsWith("OPEN:"));
        for(int id:new int[]{2301,2306,2307})assertTrue(found.get(id).startsWith("WAIT:"));
        fixture(5000);
        Plan.Round r=Sync.cached(c).get(0);
        assertEquals(Registration.State.UNKNOWN,Registration.state(p,r,now));
        p.edit().putString("reg:"+r.key(),"OPEN:"+(now+1000)).putLong("regAt",now).apply();
        assertEquals(Registration.State.CLOSED,Registration.state(p,r,now+2000));
        assertEquals(Registration.State.UNKNOWN,Registration.state(p,r,now+Registration.TTL+10));
        assertTrue(link("enter").hasExtra("android.support.customtabs.extra.SESSION"));
    }
    @Config(sdk=36) @Test public void island() {
        assertEquals("01:17",Island.clock(76500));
        refresh(c);
        long end=System.currentTimeMillis()+90000;
        Island.current="-1@"+end;
        Island service=Robolectric.buildService(Island.class).create().get();
        service.onStartCommand(new Intent().putExtra("id",-1).putExtra("name","Test").putExtra("end",end),0,1);
        Notification note=Shadows.shadowOf(service).getLastForegroundNotification();
        String timer=note.getShortCriticalText();
        assertTrue(timer.startsWith(Island.chip("01:")));
        assertEquals(timer+"  ·  Test Round",note.extras.getCharSequence(Notification.EXTRA_TITLE).toString());
        assertFalse(note.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER));
        assertFalse(note.extras.getBoolean(Notification.EXTRA_SHOW_WHEN));
        assertNull(note.getLargeIcon());
        assertTrue(note.extras.getBoolean("android.requestPromotedOngoing"));
        Notification fallback=Wake.note(c,new Plan.Round(42,"Round",end,7200),true,false,false);
        assertTrue(fallback.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER));
        assertEquals("Round",fallback.extras.getCharSequence(Notification.EXTRA_TITLE));
        service.onDestroy();
        assertNull(Island.current);
    }
    @Test public void accountPolicy() throws Exception {
        assertTrue(Account.trusted("https://codeforces.com/enter"));
        assertFalse(Account.trusted("http://codeforces.com/enter"));
        assertFalse(Account.trusted("https://codeforces.com@evil.example/enter"));
        assertFalse(Account.trusted("https://codeforces.com.example/contests"));
        org.json.JSONObject snapshot=new org.json.JSONObject("{\"handle\":\"tester\",\"seen\":[42,43],\"joined\":[43],\"open\":[42]}");
        assertTrue(Account.record(p,snapshot,true));
        assertEquals("tester",Account.handle(p));
        assertTrue(Account.joined(p,43));
        snapshot.put("joined",new org.json.JSONArray());snapshot.put("open",new org.json.JSONArray("[42,43]"));
        assertTrue(Account.record(p,snapshot,false));
        assertFalse(Account.joined(p,43));
        snapshot.put("handle","different");
        assertFalse(Account.record(p,snapshot,false));
        assertTrue(Account.record(p,snapshot,true));
        assertFalse(p.getBoolean("auto",false));
        assertFalse(p.contains("terms"));
        Account.reset(p);assertFalse(Account.linked(p));
    }
    @Test public void portal() throws Exception {
        org.robolectric.android.controller.ActivityController<Portal> ctl=Robolectric.buildActivity(Portal.class,Portal.intent(c,-1)).setup();
        Portal a=ctl.get();
        assertNull(find(a.findViewById(android.R.id.content),"Готово"));
        assertNull(find(a.findViewById(android.R.id.content),"Браузер"));
        assertTrue(a.page.getUrl().startsWith("https://codeforces.com/enter"));
        assertFalse(a.page.getSettings().getAllowFileAccess());
        assertFalse(a.page.getSettings().getAllowContentAccess());
        assertTrue(a.page.getSettings().getJavaScriptEnabled());
        assertTrue(a.getAssets().open("account.js").read()>0);
        CarbonStyle.apply(a.page,a.page.getUrl(),true);
        String style=Shadows.shadowOf(a.page).getLastEvaluatedJavascript();
        assertNotNull(style);assertTrue(style.contains("--canvas:#101113") && style.contains("cr-brand"));
        assertTrue(style.endsWith("'dark',\"amber\")"));
        CarbonStyle.apply(a.page,"https://invalid.example",false);
        assertEquals(style,Shadows.shadowOf(a.page).getLastEvaluatedJavascript());
        ctl.pause().stop().destroy();
        assertFalse(Account.visible);
    }
    @Test public void registerFromApp() throws Exception {
        Intent target=Portal.intent(c,2305);
        var ctl=Robolectric.buildActivity(Portal.class,target).setup();
        Portal a=ctl.get();
        assertEquals(Account.SITE+"/contestRegistration/2305",a.page.getUrl());
        a.listResult(new org.json.JSONObject("{login:true}"));
        assertEquals(Portal.ENTER,a.page.getUrl());
        org.json.JSONObject data=new org.json.JSONObject("{handle:'tester',seen:[2305],joined:[],open:[2305]}");
        a.listResult(data);
        String url=Account.SITE+"/contestRegistration/2305";
        assertEquals(url,a.page.getUrl());
        assertFalse(Account.joined(p,2305));
        a.external();
        assertEquals(url,Shadows.shadowOf(a).getNextStartedActivity().getDataString());
        a.listResult(new org.json.JSONObject("{handle:'tester',seen:[2305],joined:[2305],open:[]}"));
        assertTrue(a.isFinishing());assertTrue(Account.joined(p,2305));
        assertTrue(p.getBoolean("fromCard",false));
        ctl.pause().stop().destroy();
        var next=Robolectric.buildActivity(Portal.class,Portal.intent(c,2306)).setup();
        assertEquals(Account.SITE+"/contestRegistration/2306",next.get().page.getUrl());
        next.pause().stop().destroy();
    }
    @Test public void notificationOpensFormOnly() {
        fixture(5000);
        Plan.Round r=Sync.cached(c).get(0);
        p.edit().putString("cfUser","tester").putString("tapTerms","rules")
            .putLong("regAt",System.currentTimeMillis()).putString("reg:"+r.key(),"OPEN:"+r.start).commit();
        Notification note=Wake.note(c,r,false,false,false);
        Intent intent=Shadows.shadowOf(note.actions[0].actionIntent).getSavedIntent();
        assertEquals(42,intent.getIntExtra("id",0));
        assertEquals(Portal.class.getName(),intent.getComponent().getClassName());
        assertFalse(intent.hasExtra("quick"));
        assertFalse(p.contains("tried"));
    }
    @Test public void skipBlocksTap() throws Exception {
        fixture(5000);
        p.edit().putString("cfUser","tester").putString("tapTerms","rules").putStringSet("skip",Collections.singleton("42")).commit();
        var ctl=Robolectric.buildActivity(Main.class).setup();
        Main main=ctl.get();
        main.openCard(Sync.cached(c).get(0));
        assertFalse(p.contains("tried"));
        assertNull(Shadows.shadowOf(main).getNextStartedActivity());
        ctl.pause().stop().destroy();
    }
    @Test public void incompleteResponseCannotReplaceCache() throws Exception {
        fixture(5000);
        String response="{status:'OK',result:[{phase:'BEFORE',id:42}]}";
        try{Sync.read(new ByteArrayInputStream(response.getBytes()));fail();}catch(org.json.JSONException expected){}
        assertEquals(42,Sync.cached(c).get(0).id);
    }
    @Test public void participation() throws Exception {
        fixture(5000);
        p.edit().putString("cfUser","tester").putStringSet("joined",Collections.singleton("42")).apply();
        org.robolectric.android.controller.ActivityController<Main> ctl=Robolectric.buildActivity(Main.class).setup();
        Main main=ctl.get();
        assertNotNull(find(main.root,"Вы зарегистрированы"));
        find(main.root,"Настройки").performClick();
        assertNotNull(find(main.root,"tester"));
        assertNull(find(main.root,"Авторегистрация · бета"));
        find(main.root,"Выйти на этом устройстве").performClick();
        assertFalse(Account.linked(p));
        assertTrue(copy(p,"joined").isEmpty());
        ctl.pause().stop().destroy();
    }
    @Test public void switchAndSpinner() {
        fixture(5000);
        p.edit().putString("cfUser","tester").apply();
        org.robolectric.android.controller.ActivityController<Main> ctl=Robolectric.buildActivity(Main.class).setup();
        Main main=ctl.get();
        main.busy=true;main.render(false);
        assertTrue(main.refreshIcon.getAnimation() instanceof android.view.animation.RotateAnimation);
        assertFalse(main.refreshIcon.isEnabled());
        main.busy=false;main.render(false);
        assertNull(main.refreshIcon.getAnimation());
        assertTrue(main.refreshIcon.isEnabled());
        ctl.pause().stop().destroy();
    }
    @Test public void oldOptInCannotSubmit() {
        fixture(5000);
        p.edit().putString("cfUser","tester").putBoolean("auto",true).putString("terms","approved").commit();
        Account a=new Account(c,()->{});
        Account.worker=a;
        a.view=new android.webkit.WebView(c){
            public void evaluateJavascript(String script,android.webkit.ValueCallback<String> cb){
                assertFalse(script.contains(".click("));
                cb.onReceiveValue("{handle:'tester',seen:[42],open:[42],joined:[]}");
            }
        };
        a.view.loadUrl(Account.LIST);
        a.onPageFinished(a.view,Account.LIST);
        assertNull(Account.worker);
        assertFalse(p.contains("tried"));
        var ctl=Robolectric.buildActivity(Main.class).setup();
        assertFalse(p.contains("auto"));
        assertFalse(p.contains("terms"));
        assertEquals("tester",Account.handle(p));
        ctl.pause().stop().destroy();
    }
    @Test public void compactDays(){
        fixture(2*86400+60);
        var ctl=Robolectric.buildActivity(Main.class).setup();
        assertTrue(ctl.get().countdown.getText().toString().startsWith("2д "));
        ctl.pause().stop().destroy();
    }
    void openFixture(){
        fixture(5000);
        Plan.Round r=Sync.cached(c).get(0);
        p.edit().putLong("regAt",System.currentTimeMillis()).putString("reg:"+r.key(),"OPEN:"+r.start).commit();
    }
    @Test public void manualCardOnly(){
        openFixture();
        p.edit().putString("cfUser","tester").putString("tapTerms","old")
            .putStringSet("tried",Collections.singleton("42")).commit();
        var ctl=Robolectric.buildActivity(Main.class).setup();
        Main main=ctl.get();
        View button=find(main.root,"Регистрация");
        button.performClick();button.performClick();
        Intent target=Shadows.shadowOf(main).getNextStartedActivity();
        assertEquals(42,target.getIntExtra("id",0));
        assertEquals(Portal.class.getName(),target.getComponent().getClassName());
        assertNull(Shadows.shadowOf(main).getNextStartedActivity());
        assertFalse(Account.joined(p,42));
        assertFalse(p.contains("tapTerms"));assertFalse(p.contains("tried"));
        ctl.pause().stop().destroy();
    }
    @Test public void api() throws Exception {
        List<Plan.Round> list=Sync.parse(Sync.read(new FileInputStream("tests/response.json")));
        assertEquals(8,list.size());assertEquals(2307,list.get(7).id);
        try {Sync.read(new ByteArrayInputStream("{}".getBytes()));fail();}catch(org.json.JSONException ok){}
    }
    @Test public void launcher() {
        fixture(5000);
        Plan.Round r=Sync.cached(c).get(0);
        p.edit().putString("reg:"+r.key(),"OPEN:"+r.start).putLong("regAt",System.currentTimeMillis()).commit();
        Intent launch=c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
        assertNotNull(launch);
        assertEquals(Main.class.getName(),launch.getComponent().getClassName());
        org.robolectric.android.controller.ActivityController<Main> controller=Robolectric.buildActivity(Main.class,launch).setup();
        Main a=controller.get();
        assertNotNull(find(a.root,"Round A"));
        p.edit().remove("reg:"+r.key()).apply();a.render(false);
        assertTrue(a.nextCheck>System.currentTimeMillis());
        find(a.root,"Проверить на сайте").performClick();
        assertEquals(42,Shadows.shadowOf(a).getNextStartedActivity().getIntExtra("id",0));
        controller.pause().resume();
        p.edit().putString("reg:"+r.key(),"WAIT:"+r.start).apply();a.render(false);
        assertFalse(find(a.root,"Ещё не открыта").isEnabled());
        p.edit().putString("reg:"+r.key(),"OPEN:"+r.start).apply();a.render(false);
        find(a.root,"Пропустить").performClick();
        assertTrue(copy(p,"skip").contains("42"));
        find(a.root,"Вернуть").performClick();
        assertTrue(copy(p,"skip").isEmpty());
        find(a.root,"Настройки").performClick();
        find(a.root,"Тёмная").performClick();assertTrue(a.dark);
        find(a.root,"Светлая").performClick();assertFalse(a.dark);
        find(a.root,"Тест уведомлений").performClick();
        Shadows.shadowOf(org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()).clickOnItem(1);
        assertTrue(Arrays.stream(n.getActiveNotifications()).anyMatch(x->x.getTag().startsWith("-1@")));
        find(a.root,"Туры").performClick();
        find(a.root,"Регистрация").performClick();
        Intent target=Shadows.shadowOf(a).getNextStartedActivity();
        assertEquals(Portal.class.getName(),target.getComponent().getClassName());
        assertEquals(42,target.getIntExtra("id",0));assertFalse(target.getBooleanExtra("quick",false));
        controller.pause().stop().destroy();
    }
    @Test public void standardNotifications(){
        refresh(c);
        testBanner(c);
        Notification preview=n.getActiveNotifications()[0].getNotification();
        assertNull(preview.headsUpContentView);
        Plan.Round r=new Plan.Round(42,"Round",System.currentTimeMillis()+600000,7200);
        Notification normal=Wake.note(c,r,false,false,false);
        assertEquals(1,normal.actions.length);
        assertNull(normal.headsUpContentView);
        assertNull(Wake.note(c,r,true,false,false).headsUpContentView);
        assertEquals("Round",normal.extras.getString(Notification.EXTRA_TITLE));
        assertEquals(Wake.accent(Wake.dark(c)),normal.color);
    }
    @Test public void activePreviewRecolorsWithoutExtraNotification(){
        p.edit().putInt("theme",2).putString("accent","amber").commit();
        refresh(c);testBanner(c);
        p.edit().putString("accent","mint").commit();
        refresh(c);
        android.service.notification.StatusBarNotification[] all=n.getActiveNotifications();
        assertEquals(1,Arrays.stream(all).filter(x->"preview".equals(x.getTag())).count());
        Notification note=Arrays.stream(all).filter(x->"preview".equals(x.getTag()))
            .findFirst().get().getNotification();
        assertEquals(0xff9ad5cc,note.color);
        assertTrue((note.flags&Notification.FLAG_ONLY_ALERT_ONCE)!=0);
    }
    @Test public void allAccentNotificationsUsePalette(){
        for(int mode=1;mode<=2;mode++) for(String accent:CarbonPalette.KEYS){
            p.edit().putInt("theme",mode).putString("accent",accent).commit();
            refresh(c);
            testBanner(c);
            Notification note=Arrays.stream(n.getActiveNotifications()).filter(x->"preview".equals(x.getTag()))
                .findFirst().get().getNotification();
            assertEquals(CarbonPalette.of(mode==2,accent).accent,note.color);
        }
    }
    @Test public void testUsesRoundAndTheme(){
        for(int mode=1;mode<=2;mode++){
            p.edit().putInt("theme",mode).commit();
            refresh(c);
            testBanner(c);
            Notification note=Arrays.stream(n.getActiveNotifications()).filter(x->"preview".equals(x.getTag()))
                .findFirst().get().getNotification();
            assertEquals("Test Round",note.extras.getString(Notification.EXTRA_TITLE));
            assertEquals(mode==2?0xfff5e44c:0xff74561d,note.color);
        }
    }
    @Test public void postponedAndCancelledAlerts() {
        fixture(600);refresh(c);
        assertTrue(n.getActiveNotifications().length>0);
        fixture(7200);refresh(c);
        for(android.service.notification.StatusBarNotification note:n.getActiveNotifications())
            assertEquals(3,note.getId());
        fixture(600);refresh(c);
        p.edit().putString("list","[]").commit();refresh(c);
        assertEquals(0,n.getActiveNotifications().length);
    }
    @Test public void summary() {
        long now=System.currentTimeMillis();
        ZonedDateTime local=Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault());
        org.junit.Assume.assumeTrue(local.getHour()<23);
        p.edit().putInt("morning",local.getHour()*60+local.getMinute()).apply();
        refresh(c);assertEquals(0,n.getActiveNotifications().length);
        fixture(3600);refresh(c);refresh(c);
        assertEquals(1,Arrays.stream(n.getActiveNotifications()).filter(x->x.getId()==3).count());
        p.edit().putStringSet("skip",Collections.singleton("42")).apply();refresh(c);
        assertEquals(0,n.getActiveNotifications().length);
    }
    @Test public void wakeup() {
        fixture(1800);
        new Wake().onReceive(c,new Intent(Intent.ACTION_BOOT_COMPLETED));
        assertTrue(Arrays.stream(n.getActiveNotifications()).anyMatch(x->x.getId()==2));
        refresh(c);assertEquals(1,Arrays.stream(n.getActiveNotifications()).filter(x->x.getId()==2).count());
        fixture(600);refresh(c);
        assertTrue(Arrays.stream(n.getActiveNotifications()).anyMatch(x->x.getId()==1));
        p.edit().putString("list","[]").commit();refresh(c);assertEquals(0,n.getActiveNotifications().length);
        Shadows.shadowOf(n).setNotificationsEnabled(false);fixture(1800);refresh(c);
        assertFalse(allowed(c));assertEquals(0,n.getActiveNotifications().length);
    }
}

