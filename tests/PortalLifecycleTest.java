package app.carbon.rounds;

import android.content.Context;
import android.os.Looper;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={32,36}) @GraphicsMode(GraphicsMode.Mode.LEGACY)
public class PortalLifecycleTest {
    @Test public void stackedPortalsKeepSyncGateUntilLastWebViewDestroyed(){
        Context context=RuntimeEnvironment.getApplication();
        Wake.prefs(context).edit().clear().commit();
        assertFalse(Portal.hasOpenWebView());
        assertNull(Account.worker);
        ActivityController<Portal> first=Robolectric.buildActivity(Portal.class,Portal.intent(context,42)).create();
        ActivityController<Portal> second=null;
        boolean firstDestroyed=false;
        try{
            second=Robolectric.buildActivity(Portal.class,Portal.intent(context,0)).create();
            assertNotNull(first.get().page);
            assertNotNull(second.get().page);
            assertTrue(Account.visible);
            first.get().finish();
            assertTrue(Wake.prefs(context).getBoolean("fromCard",false));
            assertTrue(Account.visible);
            assertSyncBlocked(context);
            first.destroy();firstDestroyed=true;
            assertTrue(Portal.hasOpenWebView());
            assertTrue(Account.visible);
            assertSyncBlocked(context);
            second.get().finish();
            assertTrue(Wake.prefs(context).getBoolean("recheck",false));
            assertTrue(Wake.prefs(context).getBoolean("fromCard",false));
            assertTrue(Account.visible);
            assertSyncBlocked(context);
        }finally{
            if(!firstDestroyed)first.destroy();
            if(second!=null)second.destroy();
        }
        assertFalse(Portal.hasOpenWebView());
        assertFalse(Account.visible);
    }

    @Test public void staleCardMarkerDoesNotBroadenGeneralRecheck(){
        Context context=RuntimeEnvironment.getApplication();
        Wake.prefs(context).edit().clear().putBoolean("fromCard",true).commit();
        ActivityController<Portal> controller=Robolectric.buildActivity(Portal.class,Portal.intent(context,0)).create();
        try{
            controller.get().finish();
            assertTrue(Wake.prefs(context).getBoolean("recheck",false));
            assertFalse(Wake.prefs(context).getBoolean("fromCard",false));
        }finally{controller.destroy();}
    }

    private static void assertSyncBlocked(Context context){
        AtomicInteger completed=new AtomicInteger();
        Account.sync(context,true,completed::incrementAndGet);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1,completed.get());
        assertNull(Account.worker);
    }
}
