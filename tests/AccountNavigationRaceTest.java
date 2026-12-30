package app.carbon.rounds;
import android.app.Application;
import android.content.SharedPreferences;
import android.webkit.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk={32,36}) @GraphicsMode(GraphicsMode.Mode.LEGACY)
public class AccountNavigationRaceTest {
 @Test public void delayedInspectionCannotDropNewDocument() { check(Account.SITE+"/contests?locale=ru&mobile=false"); }
 @Test public void delayedInspectionCannotRecordReloadedDocument() { check(Account.LIST); }
 private void check(String next) {
  Application c=RuntimeEnvironment.getApplication();SharedPreferences p=Wake.prefs(c);p.edit().clear().putString("cfUser","tester").commit();
  AtomicInteger done=new AtomicInteger();List<ValueCallback<String>> replies=new ArrayList<>();Account a=new Account(c,done::incrementAndGet);Account.worker=a;
  a.view=new WebView(c){@Override public void evaluateJavascript(String script,ValueCallback<String> cb){replies.add(cb);}};
  try {
   a.view.loadUrl(Account.LIST);a.onPageStarted(a.view,Account.LIST,null);a.onPageFinished(a.view,Account.LIST);
   assertEquals(1,replies.size());
   a.view.loadUrl(next);a.onPageStarted(a.view,next,null);a.onPageFinished(a.view,next);
   assertEquals("second finished document must be inspected even while old callback delayed",2,replies.size());
   replies.get(0).onReceiveValue("{handle:'tester',seen:[42],joined:[42],open:[]}");
   assertSame(a,Account.worker);assertFalse(Account.joined(p,42));assertEquals(0,done.get());
   replies.get(1).onReceiveValue("{handle:'tester',seen:[42,43],joined:[43],open:[42]}");
   assertNull(Account.worker);assertFalse(Account.joined(p,42));assertTrue(Account.joined(p,43));assertEquals(1,done.get());
  } finally {if(Account.worker==a)a.finish(null);}
 }
}
