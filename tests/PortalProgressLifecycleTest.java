package app.carbon.rounds;

import android.content.Context;
import android.os.Looper;
import android.webkit.ValueCallback;
import android.webkit.WebView;
import android.view.View;
import android.view.ViewGroup;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import java.util.*;
import java.util.function.Consumer;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={32,36}) @GraphicsMode(GraphicsMode.Mode.LEGACY)
public class PortalProgressLifecycleTest {
    static final class FakeWeb extends WebView {
        final List<String> operations=new ArrayList<>();final List<ValueCallback<String>> probes=new ArrayList<>();
        FakeWeb(Context c){super(c);}
        @Override public boolean isShown(){return true;}
        @Override public int getWindowVisibility(){return View.VISIBLE;}
        @Override public void evaluateJavascript(String script,ValueCallback<String> reply){
            String op=script.contains("(\"probe\",")?"probe":script.contains("(\"apply\",")?"apply":"clear";
            operations.add(op);
            if("probe".equals(op))probes.add(reply);
            else if(reply!=null)reply.onReceiveValue("null");
        }
    }
    static final class Backend implements PortalProgress.Starter {
        final List<Consumer<JSONObject>> callbacks=new ArrayList<>();int cancels;
        public PortalProgress.Cancel start(Context c,SubmissionProgress.Probe p,Consumer<JSONObject> reply){callbacks.add(reply);return ()->cancels++;}
    }
    @Test public void pauseFocusReloadAndFinishRejectDelayedCallbacks()throws Exception {
        Context c=RuntimeEnvironment.getApplication();Wake.prefs(c).edit().clear().putString("cfUser","MyHandle").commit();
        ActivityController<Portal> activity=Robolectric.buildActivity(Portal.class,Portal.intent(c,0)).create().start().resume().visible();
        Portal portal=activity.get();WebView original=portal.page;assertNotNull(original);portal.progress.finish();
        ViewGroup parent=(ViewGroup)original.getParent();ViewGroup.LayoutParams lp=original.getLayoutParams();parent.removeView(original);original.destroy();
        FakeWeb web=new FakeWeb(portal);parent.addView(web,lp);portal.page=web;
        Backend backend=new Backend();PortalProgress progress=new PortalProgress(portal,backend);
        try{
            web.loadUrl(SubmissionProgressTest.OWN);web.setAlpha(1f);progress.resume();progress.focus(true);progress.document(web,web.getUrl(),portal.navigation);
            shadowOf(Looper.getMainLooper()).idle();assertEquals(1,web.probes.size());
            web.probes.get(0).onReceiveValue(SubmissionProgressTest.PROBE);assertEquals(1,backend.callbacks.size());
            progress.pause();assertEquals(1,backend.cancels);assertTrue(web.operations.contains("clear"));
            backend.callbacks.get(0).accept(new JSONObject().put("status","ok"));assertFalse(web.operations.contains("apply"));
            progress.resume();progress.focus(true);shadowOf(Looper.getMainLooper()).idle();assertEquals(2,web.probes.size());
            ValueCallback<String> stale=web.probes.get(1);String old=progress.token;
            progress.navigate();portal.navigation++;progress.document(web,web.getUrl(),portal.navigation);shadowOf(Looper.getMainLooper()).idle();
            assertNotEquals(old,progress.token);assertEquals(3,web.probes.size());
            stale.onReceiveValue(SubmissionProgressTest.PROBE);assertEquals(1,backend.callbacks.size());
            web.probes.get(2).onReceiveValue(SubmissionProgressTest.PROBE);assertEquals(2,backend.callbacks.size());
            progress.focus(false);assertEquals(2,backend.cancels);
            backend.callbacks.get(1).accept(new JSONObject().put("status","ok"));assertFalse(web.operations.contains("apply"));
            progress.focus(true);shadowOf(Looper.getMainLooper()).idle();assertEquals(4,web.probes.size());
            web.probes.get(3).onReceiveValue(SubmissionProgressTest.PROBE);assertEquals(3,backend.callbacks.size());
            Wake.prefs(c).edit().putString("cfUser","Other").commit();shadowOf(Looper.getMainLooper()).idle();assertEquals(3,backend.cancels);
            backend.callbacks.get(2).accept(new JSONObject().put("status","ok"));assertFalse(web.operations.contains("apply"));assertNull(progress.token);
            Wake.prefs(c).edit().putString("cfUser","MyHandle").commit();portal.navigation++;progress.document(web,web.getUrl(),portal.navigation);
            shadowOf(Looper.getMainLooper()).idle();assertEquals(5,web.probes.size());
            web.probes.get(4).onReceiveValue(SubmissionProgressTest.PROBE);assertEquals(4,backend.callbacks.size());
            Wake.prefs(c).edit().putBoolean(Main.SIGN_OUT_PENDING,true).commit();shadowOf(Looper.getMainLooper()).idle();assertEquals(4,backend.cancels);
            backend.callbacks.get(3).accept(new JSONObject().put("status","ok"));assertFalse(web.operations.contains("apply"));assertNull(progress.token);
            Wake.prefs(c).edit().remove(Main.SIGN_OUT_PENDING).commit();progress.finish();
        }finally{progress.finish();activity.pause().stop().destroy();}
    }
}
