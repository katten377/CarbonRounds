package app.carbon.rounds;
import android.app.Application;
import android.content.Intent;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk={32,36}) @GraphicsMode(GraphicsMode.Mode.LEGACY)
public class PortalExternalTest {
 @Test public void opensCurrentTrustedPageInsteadOfOriginalTarget() {
  Application c=RuntimeEnvironment.getApplication();Wake.prefs(c).edit().clear().commit();
  ActivityController<Portal> ctl=Robolectric.buildActivity(Portal.class,Portal.intent(c,0)).create();
  try {Portal a=ctl.get();String blog=Account.SITE+"/blog/entry/123?locale=ru#comment-1";a.page.loadUrl(blog);a.external();Intent i=Shadows.shadowOf(a).getNextStartedActivity();assertEquals(blog,i.getDataString());assertTrue(i.hasExtra("android.support.customtabs.extra.SESSION"));}
  finally {ctl.destroy();}
 }
 @Test public void neverOpensForeignCurrentUrl() {
  Application c=RuntimeEnvironment.getApplication();Wake.prefs(c).edit().clear().commit();
  ActivityController<Portal> ctl=Robolectric.buildActivity(Portal.class,Portal.intent(c,42)).create();
  try {Portal a=ctl.get();a.page.loadUrl("https://invalid.example/path");a.external();assertEquals(Account.SITE+"/contestRegistration/42",Shadows.shadowOf(a).getNextStartedActivity().getDataString());}
  finally {ctl.destroy();}
 }
}
