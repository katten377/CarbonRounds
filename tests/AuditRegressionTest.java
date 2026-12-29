package app.carbon.rounds;

import android.app.*;
import android.content.*;
import android.service.notification.StatusBarNotification;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={32,36}) @GraphicsMode(GraphicsMode.Mode.LEGACY)
public class AuditRegressionTest {
    static String row(long seconds,String phase){return "{\"id\":42,\"name\":\"Round\",\"durationSeconds\":7200,\"startTimeSeconds\":"+seconds+",\"phase\":\""+phase+"\"}";}
    static JSONArray response(String rows)throws Exception {return Sync.read(new ByteArrayInputStream(("{\"status\":\"OK\",\"result\":["+rows+"]}").getBytes(StandardCharsets.UTF_8)));}

    @Test public void conflictingDuplicateRejected()throws Exception {
        try{response(row(1893456000L,"BEFORE")+","+row(1893459600L,"BEFORE"));fail("Conflicting times must not replace cache");}
        catch(JSONException expected){}
        assertEquals(1,response(row(1893456000L,"BEFORE")+","+row(1893456000L,"BEFORE")).length());
    }
    @Test public void unknownPhaseRejected()throws Exception {
        try{response(row(1893456000L,"BEFROE"));fail("Unknown phase must not clear cache");}
        catch(JSONException expected){}
        assertEquals(0,response(row(1893456000L,"FINISHED")).length());
    }
    @Test public void malformedNamesRejected()throws Exception {
        for(String bad:new String[]{"null","42","true"}){
            String data=row(1893456000L,"BEFORE").replace("\"Round\"",bad);
            try{response(data);fail("Non-string name accepted");}catch(JSONException expected){}
        }
    }
    @Test public void actualSilentTimerDoesNotConsumeReminder()throws Exception {
        Context c=RuntimeEnvironment.getApplication();SharedPreferences p=Wake.prefs(c);
        p.edit().clear().putString("minutes","10").commit();Island.current=null;
        long start=System.currentTimeMillis()/1000+1750;
        p.edit().putString("list","["+row(start,"BEFORE")+"]").commit();
        Wake.refresh(c);Plan.Round r=Sync.cached(c).get(0);
        NotificationManager n=c.getSystemService(NotificationManager.class);
        assertTrue(Arrays.stream(n.getActiveNotifications()).anyMatch(a->a.getId()==2&&Wake.TIMER.equals(a.getNotification().getChannelId())));
        p.edit().putString("minutes","30, 10").commit();
        Wake.refresh(c);
        assertTrue(Arrays.stream(n.getActiveNotifications()).anyMatch(a->a.getId()==1&&(r.key()+"/30").equals(a.getTag())));
    }
    @Test public void malformedOffsetsDoNotCrashRefresh() {
        Context c=RuntimeEnvironment.getApplication();SharedPreferences p=Wake.prefs(c);
        p.edit().clear().putString("minutes","not-an-integer").putInt("morning",-1).commit();
        Wake.refresh(c);assertEquals(new HashSet<>(Arrays.asList(30,10)),Wake.safeIntervals(p));assertEquals(600,Wake.safeMorning(p));
    }
    @Test public void staleRegistrationActionUpdates()throws Exception {
        Context c=RuntimeEnvironment.getApplication();SharedPreferences p=Wake.prefs(c);p.edit().clear().commit();Island.current=null;
        long start=System.currentTimeMillis()/1000+590;p.edit().putString("list","["+row(start,"BEFORE")+"]").commit();
        Plan.Round r=Sync.cached(c).get(0);p.edit().putString("reg:"+r.key(),"OPEN:"+Long.MAX_VALUE).putLong("regAt",System.currentTimeMillis()).commit();
        Wake.refresh(c);NotificationManager n=c.getSystemService(NotificationManager.class);
        Notification before=null;for(StatusBarNotification a:n.getActiveNotifications())if(a.getId()==1)before=a.getNotification();
        assertNotNull(before);String title=before.actions[0].title.toString();
        p.edit().putString("cfUser","tester").putStringSet("joined",Collections.singleton("42")).commit();
        Wake.refresh(c);Notification after=null;for(StatusBarNotification a:n.getActiveNotifications())if(a.getId()==1)after=a.getNotification();
        assertNotNull(after);assertNotEquals(title,after.actions[0].title.toString());
        assertEquals(Wake.note(c,r,false,false,false).actions[0].title.toString(),after.actions[0].title.toString());
        assertEquals(before.getChannelId(),after.getChannelId());
    }
    @Test public void boundedResponseAndMalformedRegistration()throws Exception {
        try{Sync.readText(new ByteArrayInputStream(new byte[5]),4);fail("Over-limit response accepted");}
        catch(IOException expected){}
        Context c=RuntimeEnvironment.getApplication();SharedPreferences p=Wake.prefs(c);
        Plan.Round r=new Plan.Round(42,"Round",System.currentTimeMillis()+60000,7200);
        p.edit().clear().putString("reg:"+r.key(),"OPEN:not-a-number").putLong("regAt",System.currentTimeMillis()).commit();
        assertEquals(Registration.State.UNKNOWN,Registration.state(p,r,System.currentTimeMillis()));assertEquals(Long.MAX_VALUE,Registration.until(p,r));
    }
    @Test public void ThirtyMinuteAlertWithExistingSilentCountdown()throws Exception {
        Context c=RuntimeEnvironment.getApplication();SharedPreferences p=Wake.prefs(c);p.edit().clear().putString("minutes","10").commit();Island.current=null;
        long start=System.currentTimeMillis()/1000+1750;p.edit().putString("list","["+row(start,"BEFORE")+"]").commit();
        Wake.refresh(c);Plan.Round r=Sync.cached(c).get(0);
        assertFalse(Wake.copy(p,"sent").contains(r.key()+"/30"));
        Island.current=r.key();
        try {
            p.edit().putString("minutes","30, 10").commit();Wake.refresh(c);
            boolean alert=false;for(StatusBarNotification a:c.getSystemService(NotificationManager.class).getActiveNotifications())
                if(a.getId()==1&&(r.key()+"/30").equals(a.getTag()))alert=true;
            assertTrue("Existing silent countdown must not consume the reminder",alert);
            assertTrue(Wake.copy(p,"sent").contains(r.key()+"/30"));
        }finally{Island.current=null;}
    }
}
