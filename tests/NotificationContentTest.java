package app.carbon.rounds;

import android.app.*;
import android.content.*;
import android.service.notification.StatusBarNotification;
import java.lang.reflect.Method;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowBuild;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={32,36})
@GraphicsMode(GraphicsMode.Mode.LEGACY)
public class NotificationContentTest {
    Context c;
    SharedPreferences p;
    NotificationManager n;
    TimeZone prior;
    long start;
    @Before public void init() {
        c=RuntimeEnvironment.getApplication();
        p=Wake.prefs(c);p.edit().clear().commit();
        n=c.getSystemService(NotificationManager.class);
        Island.current=null;prior=TimeZone.getDefault();
        start=System.currentTimeMillis()/1000+590;
    }
    @After public void cleanup() {
        TimeZone.setDefault(prior);Island.current=null;
    }
    void fixture(String name) {
        p.edit().putString("list","[{\"phase\":\"BEFORE\",\"name\":\""+name+"\",\"id\":42,\"durationSeconds\":7200,\"startTimeSeconds\":"+start+"}]").commit();
    }
    StatusBarNotification active(int id) {
        for(StatusBarNotification a:n.getActiveNotifications())if(a.getId()==id)return a;
        throw new AssertionError("Missing notification ID "+id);
    }
    Notification notification(int id) {return active(id).getNotification();}
    String text(int id) {return notification(id).extras.getCharSequence(Notification.EXTRA_TEXT).toString();}
    String title(int id) {return notification(id).extras.getCharSequence(Notification.EXTRA_TITLE).toString();}
    int roundNotes() {
        int count=0;for(StatusBarNotification a:n.getActiveNotifications())if(a.getId()==1||a.getId()==2)count++;
        return count;
    }
    @Test public void timezoneChangeUpdatesExistingNotificationsWithoutNewAlert() {
        TimeZone.setDefault(TimeZone.getTimeZone("GMT+00:00"));
        fixture("Round A");Wake.refresh(c);
        String old=text(1), timerOld=text(2);
        String alertTag=active(1).getTag(), timerTag=active(2).getTag();
        String alertChannel=notification(1).getChannelId(),timerChannel=notification(2).getChannelId();
        long timerWhen=notification(2).when;
        TimeZone.setDefault(TimeZone.getTimeZone("GMT+03:00"));
        Plan.Round r=Sync.cached(c).get(0);
        String desired="\u041d\u0430\u0447\u0430\u043b\u043e \u0432 "+Wake.time(r);
        assertNotEquals(old,desired);assertNotEquals(timerOld,desired);
        new Wake().onReceive(c,new Intent(Intent.ACTION_TIMEZONE_CHANGED));
        assertEquals(desired,text(1));assertEquals(desired,text(2));
        assertEquals(desired,notification(1).extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString());
        assertEquals(alertTag,active(1).getTag());assertEquals(timerTag,active(2).getTag());
        assertEquals(alertChannel,notification(1).getChannelId());assertEquals(timerChannel,notification(2).getChannelId());
        assertEquals(timerWhen,notification(2).when);
        assertTrue(notification(2).extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER));
        assertTrue((notification(1).flags & Notification.FLAG_ONLY_ALERT_ONCE)!=0);
        assertTrue((notification(2).flags & Notification.FLAG_ONLY_ALERT_ONCE)!=0);
        assertEquals(2,roundNotes());
    }
    @Test public void renamedRoundUpdatesAndUnchangedDoesNotReAlertOrDuplicate() {
        fixture("Old Name");Wake.refresh(c);
        assertEquals("Old Name",title(1));
        fixture("New Name");Wake.refresh(c);
        assertEquals("New Name",title(1));assertEquals("New Name",title(2));
        Set<String> sent=Wake.copy(p,"sent");
        // Shadow's stored object remains identical if notify is not re-invoked.
        org.robolectric.shadows.ShadowNotificationManager shadow=Shadows.shadowOf(n);
        Notification a=shadow.getNotification(active(1).getTag(),1);
        Notification b=shadow.getNotification(active(2).getTag(),2);
        Wake.refresh(c);
        assertSame(a,shadow.getNotification(active(1).getTag(),1));
        assertSame(b,shadow.getNotification(active(2).getTag(),2));
        assertEquals(sent,Wake.copy(p,"sent"));assertEquals(2,roundNotes());
    }
    @Test public void cancelledAndSkippedNotificationsAreRemoved() {
        fixture("Round A");Wake.refresh(c);assertEquals(2,roundNotes());
        p.edit().putStringSet("skip",Collections.singleton("42")).commit();
        Wake.refresh(c);assertEquals(0,roundNotes());
        p.edit().remove("skip").remove("sent").commit();
        Wake.refresh(c);assertEquals(2,roundNotes());
        p.edit().putString("list","[]").commit();Wake.refresh(c);assertEquals(0,roundNotes());
    }
    @Config(sdk=36) @Test public void serviceContentUpdatesWithoutReplacingCountdown() throws Exception {
        ShadowBuild.setManufacturer("Xiaomi");ShadowBuild.setBrand("poco");
        TimeZone.setDefault(TimeZone.getTimeZone("GMT+00:00"));
        fixture("Old Name");
        Plan.Round r=Sync.cached(c).get(0);
        // Keep 30/10 already delivered to isolate content-only refresh.
        p.edit().putStringSet("sent",new HashSet<>(Arrays.asList(r.key()+"/30",r.key()+"/10"))).commit();
        Island.current=r.key();
        Wake.refresh(c);
        Island service=Robolectric.buildService(Island.class).create().get();
        service.onStartCommand(new Intent().putExtra("id",42).putExtra("name","Old Name").putExtra("end",r.start),0,1);
        TimeZone.setDefault(TimeZone.getTimeZone("GMT+03:00"));
        fixture("New Name");Wake.refresh(c);
        Method display=Island.class.getDeclaredMethod("display",long.class);display.setAccessible(true);
        Notification view=(Notification)display.invoke(service,590000L);
        assertEquals(Island.chip("09:50")+"  \u00b7  New Name",view.extras.getCharSequence(Notification.EXTRA_TITLE).toString());
        assertEquals("\u041d\u0430\u0447\u0430\u043b\u043e \u0432 "+Wake.time(r),view.extras.getCharSequence(Notification.EXTRA_TEXT).toString());
        assertEquals(r.key(),Island.current);
        assertTrue((view.flags & Notification.FLAG_ONLY_ALERT_ONCE)!=0);
        service.onDestroy();
    }
}
