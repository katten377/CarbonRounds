package app.carbon.rounds;
import android.app.*;
import android.content.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk={32,36}) @GraphicsMode(GraphicsMode.Mode.LEGACY)
public class MarkerRetentionTest {
  @Test public void keepSentAndHiddenForUnchangedCachedOccurrenceUntilApiRemovesIt() {
    Context c=RuntimeEnvironment.getApplication();SharedPreferences p=Wake.prefs(c);Island.current=null;
    long start=(System.currentTimeMillis()/1000-1)*1000L;
    String occurrence="42@"+start, mark=occurrence+"/10", hide="hide:"+occurrence;
    String row="{\"phase\":\"BEFORE\",\"id\":42,\"name\":\"Round\",\"durationSeconds\":7200,\"startTimeSeconds\":"+start/1000+"}";
    p.edit().clear().putString("list","["+row+"]").putStringSet("sent",new HashSet<>(Arrays.asList(mark,hide))).commit();
    // The device clock may move past start temporarily. Cached server phase and occurrence are unchanged.
    Wake.refresh(c);Set<String> remembered=Wake.copy(p,"sent");
    assertTrue("Earlier delivery marker lost solely because of device clock",remembered.contains(mark));
    assertTrue("Dismissed countdown marker lost solely because of device clock",remembered.contains(hide));
    p.edit().putString("list","[]").commit();Wake.refresh(c);
    assertFalse(Wake.copy(p,"sent").contains(mark));assertFalse(Wake.copy(p,"sent").contains(hide));
  }
}
