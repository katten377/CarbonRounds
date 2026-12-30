package app.carbon.rounds;

import android.app.*;
import android.content.*;
import android.service.notification.StatusBarNotification;
import java.time.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={32,36}) @GraphicsMode(GraphicsMode.Mode.LEGACY)
public class WakeRegistrationRegressionTest {
    Context c;
    SharedPreferences p;

    @Before public void init() {
        c=RuntimeEnvironment.getApplication();p=Wake.prefs(c);p.edit().clear().commit();Island.current=null;
    }
    @After public void cleanup(){Island.current=null;}

    @Test public void registrationClosingAlarmAndExpiredActionReconciliation() {
        long now=System.currentTimeMillis(), close=now+60_000L, start=now/1000+590;
        // Avoid a daily summary coinciding with this synthetic deadline.
        int morning=LocalTime.now().plusHours(12).getHour()*60;
        p.edit().putString("list","[{\"id\":42,\"name\":\"Round\",\"durationSeconds\":7200,\"startTimeSeconds\":"+start+",\"phase\":\"BEFORE\"}]")
            .putInt("morning",morning).putLong("regAt",now).putString("reg:42@"+start*1000L,"OPEN:"+close).commit();
        Plan.Round r=Sync.cached(c).get(0);
        Wake.refresh(c);
        org.robolectric.shadows.ShadowAlarmManager alarms=Shadows.shadowOf(c.getSystemService(AlarmManager.class));
        assertEquals(close,alarms.peekNextScheduledAlarm().getTriggerAtMs());
        assertEquals(Registration.State.OPEN,Registration.state(p,r,System.currentTimeMillis()));
        Notification before=alert();
        String oldCaption=before.actions[0].title.toString();

        assertEquals(Registration.State.CLOSED,Registration.state(p,r,close));
        // Model the expired status without sleeping or altering the host wall clock.
        // The alarm above verifies when the normal receiver will reconcile this state.
        p.edit().putString("reg:"+r.key(),"OPEN:"+(System.currentTimeMillis()-1)).commit();
        Wake.refresh(c);
        assertEquals(Registration.State.CLOSED,Registration.state(p,r,System.currentTimeMillis()));
        Notification after=alert();
        assertNotEquals(oldCaption,after.actions[0].title.toString());
        assertEquals(Wake.registrationCaption(c,r),after.actions[0].title.toString());
        assertEquals(before.getChannelId(),after.getChannelId());
        assertEquals(r.start,alarms.peekNextScheduledAlarm().getTriggerAtMs());
    }

    @Test public void ttlExpiresOnceEvenWithAnUnlimitedRegistrationDeadline() {
        long now=1_800_000_000_000L, freshAt=now-60_000L, expires=freshAt+Registration.TTL+1;
        Plan.Round r=new Plan.Round(42,"Round",now+3_600_000L,7200);
        p.edit().putLong("regAt",freshAt).putString("reg:"+r.key(),"OPEN:"+Long.MAX_VALUE).commit();
        assertEquals(expires,Wake.registrationNext(p,Collections.singletonList(r),Collections.emptySet(),now));
        assertEquals(Registration.State.OPEN,Registration.state(p,r,expires-1));
        assertEquals(expires,Wake.registrationNext(p,Collections.singletonList(r),Collections.emptySet(),expires-1));
        assertEquals(Registration.State.UNKNOWN,Registration.state(p,r,expires));
        assertEquals(Long.MAX_VALUE,Wake.registrationNext(p,Collections.singletonList(r),Collections.emptySet(),expires));
    }

    @Test public void onlyKnownFutureUnskippedRoundsContributeDeadlines() {
        long now=1_800_000_000_000L, expires=now+Registration.TTL+1;
        Plan.Round skipped=new Plan.Round(42,"Skipped",now+3_600_000L,7200);
        Plan.Round passed=new Plan.Round(43,"Past",now-10_000L,7200);
        Plan.Round soon=new Plan.Round(44,"Soon",now+30_000L,7200);
        Plan.Round invalid=new Plan.Round(45,"Invalid",now+3_600_000L,7200);
        Plan.Round expired=new Plan.Round(46,"Expired wait",now+3_600_000L,7200);
        Plan.Round eligible=new Plan.Round(47,"Eligible",now+3_600_000L,7200);
        p.edit().putLong("regAt",now)
            .putString("reg:"+skipped.key(),"OPEN:"+(now+10_000L))
            .putString("reg:"+passed.key(),"OPEN:"+(now+20_000L))
            .putString("reg:"+soon.key(),"OPEN:"+(now+60_000L))
            .putString("reg:"+invalid.key(),"OPEN:bad")
            .putString("reg:"+expired.key(),"WAIT:"+(now-1))
            .putString("reg:"+eligible.key(),"OPEN:"+(now+120_000L)).commit();
        List<Plan.Round> rounds=Arrays.asList(skipped,passed,soon,invalid,expired,eligible);
        assertEquals(now+120_000L,Wake.registrationNext(p,rounds,Collections.singleton("42"),now));
        assertEquals(expires,Wake.registrationNext(p,Collections.singletonList(eligible),Collections.emptySet(),now+120_000L));
        assertEquals(Long.MAX_VALUE,Wake.registrationNext(p,rounds,new HashSet<>(Arrays.asList("42","47")),now));
        p.edit().putString("regAt","invalid").commit();
        assertEquals(Long.MAX_VALUE,Wake.registrationNext(p,rounds,Collections.emptySet(),now));
    }

    private Notification alert() {
        for(StatusBarNotification active:c.getSystemService(NotificationManager.class).getActiveNotifications())
            if(active.getId()==1)return active.getNotification();
        throw new AssertionError("Expected existing round reminder");
    }
}
