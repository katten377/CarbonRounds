package app.carbon.rounds;
import android.app.*;
import android.content.*;
import android.view.*;
import android.widget.*;
import java.time.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk={32,36},qualifiers="w392dp-h820dp-xxhdpi") @GraphicsMode(GraphicsMode.Mode.LEGACY)
public class MainRollbackAuditTest {
  static long now;
  public static class MainNoNetwork extends Main {
    int loads;
    @Override long wallNow(){return now;}
    @Override void load(){loads++;if(active)render(false);}
  }
  static String row(int id,String name,long start) {return "{\"phase\":\"BEFORE\",\"id\":"+id+",\"name\":\""+name+"\",\"durationSeconds\":7200,\"startTimeSeconds\":"+start/1000+"}";}
  static View find(View v,String text) {if(v instanceof TextView && text.contentEquals(((TextView)v).getText()))return v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View found=find(g.getChildAt(i),text);if(found!=null)return found;}}return null;}
  @Test public void activeListReflectsBackwardWallClock() {
    Context c=RuntimeEnvironment.getApplication();SharedPreferences p=Wake.prefs(c);Island.current=null;
    now=LocalDate.now().atTime(12,0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    p.edit().clear().putBoolean("asked",true).putLong("attempt",now).putLong("updated",now)
      .putString("list","["+row(42,"Past when rendered",now-60_000)+","+row(43,"Future round",now+3_600_000)+"]").commit();
    var ctl=Robolectric.buildActivity(MainNoNetwork.class).setup();MainNoNetwork a=ctl.get();
    try {
      assertNull(find(a.root,"Past when rendered"));assertNotNull(find(a.root,"Future round"));
      now-=120_000;a.tick.run();
      boolean visible=find(a.root,"Past when rendered")!=null;
      a.render(false);assertNotNull("Explicit rerender proves controlled clock reached app",find(a.root,"Past when rendered"));
      assertTrue("Earlier cached round should automatically return after rollback",visible);
    } finally {ctl.pause().stop().destroy();}
  }
}
