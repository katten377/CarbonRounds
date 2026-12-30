package app.carbon.rounds;

import android.content.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={32,36}) @GraphicsMode(GraphicsMode.Mode.LEGACY)
public class SignOutTest {
    Context context;
    SharedPreferences preferences;

    @Before public void init(){
        context=RuntimeEnvironment.getApplication();
        preferences=Wake.prefs(context);
        preferences.edit().clear().putBoolean("asked",true)
            .putLong("attempt",System.currentTimeMillis()).putString("cfUser","tester").commit();
        Account.visible=false;
    }

    @Test public void unlinkedCookieSessionExposesClearActionOnlyWhenNeeded(){
        preferences.edit().remove("cfUser").commit();
        android.webkit.CookieManager cookies=android.webkit.CookieManager.getInstance();
        cookies.removeAllCookies(null);
        ActivityController<Main> controller=Robolectric.buildActivity(Main.class).setup();
        try{
            Main main=controller.get();
            main.settings=true;
            main.render(false);
            String clear="Очистить сеанс Codeforces";
            assertFalse(containsAction(main.root,clear));
            cookies.setCookie(Account.SITE,"testSession=fake; Path=/; Secure");
            assertFalse(Account.linked(preferences));
            assertTrue(cookies.hasCookies());
            main.render(false);
            assertTrue(containsAction(main.root,clear));
        }finally{
            cookies.removeAllCookies(null);
            controller.pause().stop().destroy();
        }
    }

    private static boolean containsAction(android.view.View v,String caption){
        if(v instanceof android.widget.TextView && v.isClickable()
            && caption.contentEquals(((android.widget.TextView)v).getText()))return true;
        if(v instanceof android.view.ViewGroup){
            android.view.ViewGroup group=(android.view.ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++)if(containsAction(group.getChildAt(i),caption))return true;
        }
        return false;
    }

    @Test public void accountRecheckWaitsUntilFinalPortalTeardown(){
        preferences.edit().remove("cfUser").commit();
        ActivityController<Main> main=Robolectric.buildActivity(Main.class).setup();
        ActivityController<Portal> portal=Robolectric.buildActivity(Portal.class,Portal.intent(context,-1)).create();
        try{
            assertTrue(Portal.hasOpenWebView());
            portal.get().finish();
            assertTrue(preferences.getBoolean("recheck",false));
            // Main can be active before Android destroys the closed WebView.
            Main.onPortalClosed();
            assertTrue(preferences.getBoolean("recheck",false));
            portal.destroy();
            assertFalse(Portal.hasOpenWebView());
            assertFalse(preferences.contains("recheck"));
            assertFalse(preferences.contains("fromCard"));
        }finally{main.pause().stop().destroy();}
    }

    @Test public void delayedCookieClearSurvivesRecreationAndBlocksNotificationPortal() throws Exception {
        ActivityController<Main> first=Robolectric.buildActivity(Main.class).setup();
        AtomicReference<Consumer<Boolean>> finish=new AtomicReference<>();
        first.get().beginSignOut(finish::set);
        assertNotNull(finish.get());
        assertTrue(Main.isSigningOut(preferences));
        assertTrue(preferences.getBoolean(Main.SIGN_OUT_PENDING,false));
        assertFalse(Account.linked(preferences));

        // A stale account worker must not relink the still-present cookie session.
        JSONObject snapshot=new JSONObject("{\"handle\":\"tester\",\"seen\":[42],\"joined\":[42],\"open\":[]}");
        assertFalse(Account.record(preferences,snapshot,true));
        first.pause().stop().destroy();
        ActivityController<Portal> blocked=Robolectric.buildActivity(Portal.class,Portal.intent(context,42)).create();
        assertTrue(blocked.get().isFinishing());
        assertNull(blocked.get().page);
        assertFalse(Portal.hasOpenWebView());
        assertFalse(preferences.contains("recheck"));
        blocked.destroy();

        ActivityController<Main> reopened=Robolectric.buildActivity(Main.class).setup();
        try{
            assertTrue(Main.isSigningOut(preferences));
            finish.get().accept(true);
            assertFalse(Main.isSigningOut(preferences));
            assertFalse(preferences.contains(Main.SIGN_OUT_PENDING));
            assertTrue(Account.record(preferences,snapshot,true));
        }finally{reopened.pause().stop().destroy();}
    }

    @Test public void failedClearKeepsGateUntilSuccessfulRetry(){
        ActivityController<Main> controller=Robolectric.buildActivity(Main.class).setup();
        try{
            controller.get().beginSignOut(completion->completion.accept(false));
            assertTrue(Main.isSigningOut(preferences));
            assertFalse(Account.linked(preferences));
            controller.get().beginSignOut(completion->completion.accept(true));
            assertFalse(Main.isSigningOut(preferences));
        }finally{controller.pause().stop().destroy();}
    }
}
