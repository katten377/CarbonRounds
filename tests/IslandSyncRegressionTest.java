package app.carbon.rounds;

import android.app.Application;
import android.app.Notification;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Looper;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONArray;
import org.json.JSONException;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowBuild;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={32,36}) @GraphicsMode(GraphicsMode.Mode.LEGACY)
public class IslandSyncRegressionTest {
    @Config(sdk=36) @Test public void canceledPendingStartStillPromotes() {
        Application app=RuntimeEnvironment.getApplication();
        Wake.prefs(app).edit().clear().commit();Island.current=null;
        ShadowBuild.setManufacturer("Xiaomi");ShadowBuild.setBrand("poco");
        Wake.refresh(app);
        Plan.Round r=new Plan.Round(42,"Round",System.currentTimeMillis()+90000,7200);
        assertTrue(Island.start(app,r,true));
        Intent started=Shadows.shadowOf(app).getNextStartedService();
        assertNotNull(started);
        Island.stop(app);
        // stopService before promotion can crash the process on Android 8+.
        assertNull(Shadows.shadowOf(app).getNextStoppedService());
        Island service=Robolectric.buildService(Island.class).create().get();
        service.onStartCommand(started,0,1);
        Notification foreground=Shadows.shadowOf(service).getLastForegroundNotification();
        assertNotNull(foreground);
        assertEquals(Wake.TIMER,foreground.getChannelId());
        assertNull(foreground.getShortCriticalText());
        assertTrue(Shadows.shadowOf(service).isStoppedBySelf());
        service.onDestroy();
        assertNull(Island.current);
    }

    @Config(sdk=36) @Test public void staleSameOccurrenceDoesNotConsumeNewStart() {
        Application app=RuntimeEnvironment.getApplication();
        Wake.prefs(app).edit().clear().commit();Island.current=null;
        ShadowBuild.setManufacturer("Xiaomi");ShadowBuild.setBrand("poco");
        Wake.refresh(app);
        Plan.Round r=new Plan.Round(42,"Round",System.currentTimeMillis()+90000,7200);
        assertTrue(Island.start(app,r,true));
        Intent first=Shadows.shadowOf(app).getNextStartedService();
        Island.stop(app);
        assertTrue(Island.start(app,r,true));
        Intent second=Shadows.shadowOf(app).getNextStartedService();
        assertNotNull(first);assertNotNull(second);
        Island service=Robolectric.buildService(Island.class).create().get();
        service.onStartCommand(first,0,1);
        assertNull(Shadows.shadowOf(service).getLastForegroundNotification().getShortCriticalText());
        assertFalse(Shadows.shadowOf(service).isStoppedBySelf());
        service.onStartCommand(second,0,2);
        assertNotNull(Shadows.shadowOf(service).getLastForegroundNotification().getShortCriticalText());
        assertEquals(r.key(),Island.current);
        service.onDestroy();
    }

    @Config(sdk=36) @Test public void expiredPendingStartStillPromotes() {
        Application app=RuntimeEnvironment.getApplication();
        Wake.prefs(app).edit().clear().commit();Island.current=null;
        ShadowBuild.setManufacturer("Xiaomi");ShadowBuild.setBrand("poco");
        Wake.refresh(app);
        Plan.Round r=new Plan.Round(42,"Round",System.currentTimeMillis()-1,7200);
        assertTrue(Island.start(app,r,true));
        Intent started=Shadows.shadowOf(app).getNextStartedService();
        assertNotNull(started);
        Island service=Robolectric.buildService(Island.class).create().get();
        service.onStartCommand(started,0,1);
        assertNotNull(Shadows.shadowOf(service).getLastForegroundNotification());
        assertNull(Shadows.shadowOf(service).getLastForegroundNotification().getShortCriticalText());
        assertTrue(Shadows.shadowOf(service).isStoppedBySelf());
        service.onDestroy();
        assertNull(Island.current);
    }

    @Test public void failedCommitCannotReplaceInMemorySchedule() throws Exception {
        SharedPreferences p=Wake.prefs(RuntimeEnvironment.getApplication());
        String old="[{\"id\":42,\"name\":\"Round\",\"durationSeconds\":7200,\"phase\":\"BEFORE\",\"startTimeSeconds\":1893456000}]";
        p.edit().clear().putString("list",old).putLong("updated",12).commit();
        AtomicBoolean failFirst=new AtomicBoolean(true);
        SharedPreferences diskFailure=(SharedPreferences)Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[]{SharedPreferences.class},(ignored,method,args)->{
                if(!method.getName().equals("edit"))return method.invoke(p,args);
                SharedPreferences.Editor real=p.edit();
                if(!failFirst.getAndSet(false))return real;
                // Android's commit() can update memory and still fail writing disk.
                return Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{SharedPreferences.Editor.class},
                    (editor,m,a)->{
                        Object result=m.invoke(real,a);
                        if(m.getName().equals("commit"))return false;
                        return result==real?editor:result;
                    });
            });
        try{Sync.saveSchedule(diskFailure,"[]",34);fail("Disk failure was ignored");}
        catch(IOException expected){}
        assertEquals(old,p.getString("list",null));
        assertEquals(12,p.getLong("updated",0));
        assertTrue(p.getBoolean("offline",false));
        assertEquals(1,Sync.cachedChecked(RuntimeEnvironment.getApplication()).size());
        Sync.saveSchedule(p,"[]",34);
        assertEquals("[]",p.getString("list",null));
        assertFalse(p.getBoolean("offline",true));
    }

    @Test public void historicalRowsMayOmitMetadataButContradictoryPhasesFail() throws Exception {
        String before="{\"id\":42,\"name\":\"Round\",\"durationSeconds\":7200,\"phase\":\"BEFORE\",\"startTimeSeconds\":1893456000}";
        String finished="{\"id\":42,\"phase\":\"FINISHED\"}";
        for(String rows:new String[]{before+","+finished,finished+","+before}){
            try{Sync.parse(new JSONArray("["+rows+"]"));fail("Conflicting phases were accepted");}
            catch(JSONException expected){}
        }
        assertEquals(1,Sync.parse(new JSONArray("["+before+",{\"id\":43,\"phase\":\"FINISHED\"},{\"phase\":\"CODING\"}]")).size());
        for(String invalid:new String[]{"null","\"43\"","1.5","0","-1","2147483648"}){
            try{Sync.parse(new JSONArray("["+before+",{\"id\":"+invalid+",\"phase\":\"FINISHED\"}]"));fail("Malformed historical ID was accepted");}
            catch(JSONException expected){}
        }
    }

    @Test public void malformedAccountPrefsCannotAbandonCallback() {
        Application app=RuntimeEnvironment.getApplication();
        SharedPreferences p=Wake.prefs(app);
        p.edit().clear().putInt("cfUser",7).putString("joined","invalid").commit();
        assertFalse(Account.linked(p));assertFalse(Account.joined(p,42));
        AtomicInteger calls=new AtomicInteger();
        Account.worker=null;Account.visible=false;
        Account.sync(app,calls::incrementAndGet);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1,calls.get());assertNull(Account.worker);
        p.edit().putString("cfUser","tester").commit();
        assertFalse(Account.joined(p,42));
        Account task=new Account(app,calls::incrementAndGet);Account.worker=task;
        p.edit().putInt("cfUser",7).commit();
        task.finish("unavailable");
        assertEquals(2,calls.get());assertNull(Account.worker);
    }
}
