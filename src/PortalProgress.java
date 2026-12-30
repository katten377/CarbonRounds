package app.carbon.rounds;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.webkit.ValueCallback;
import android.webkit.WebView;
import org.json.*;
import java.util.UUID;
import java.util.function.Consumer;

/** Main-thread Portal controller. No JavascriptInterface or web-origin RPC. */
final class PortalProgress {
    interface Cancel {void cancel();}
    interface Starter {Cancel start(Context context,SubmissionProgress.Probe probe,Consumer<JSONObject> reply);}
    private static String script;
    final Portal portal;final Starter starter;
    final Handler ui=new Handler(Looper.getMainLooper());
    boolean resumed,focused,checking;
    String url,linked,token;
    int navigation;
    long generation,expires;
    Cancel request;
    SharedPreferences registered;
    final SharedPreferences.OnSharedPreferenceChangeListener identityChanged=(prefs,key)->{
        if(key==null||"cfUser".equals(key)||Main.SIGN_OUT_PENDING.equals(key))ui.post(()->{
            if(token!=null&&(!linked.equals(SubmissionProgress.owner(Account.handle(prefs)))||Main.isSigningOut(prefs)))invalidate(true);
        });
    };
    final Runnable tick=this::probe;
    final Runnable expiry=()->invalidate(true);
    PortalProgress(Portal portal){this(portal,(c,p,r)->SubmissionProgress.request(c,p,r)::cancel);}
    PortalProgress(Portal portal,Starter starter){this.portal=portal;this.starter=starter;}
    void document(WebView w,String url,int navigation){
        if(w!=portal.page||portal.isDestroyed()||portal.isFinishing()||portal.p==null||!url.equals(w.getUrl()))return;
        String linked=SubmissionProgress.owner(Account.handle(portal.p));
        if(SubmissionProgress.context(url,linked)==null){invalidate(true);return;}
        if(token!=null&&this.navigation==navigation&&url.equals(this.url)&&linked.equals(this.linked)){schedule(0);return;}
        invalidate(true);
        this.url=url;this.linked=linked;this.navigation=navigation;
        token=UUID.randomUUID().toString();expires=SystemClock.elapsedRealtime()+SubmissionProgress.LIFETIME;
        registered=portal.p;registered.registerOnSharedPreferenceChangeListener(identityChanged);
        ui.postDelayed(expiry,SubmissionProgress.LIFETIME);
        schedule(0);
    }
    void resume(){resumed=true;focused=portal.hasWindowFocus();schedule(0);}
    void focus(boolean value){focused=value;if(!value)invalidate(false);else schedule(0);}
    void pause(){resumed=false;invalidate(false);}
    void finish(){resumed=false;invalidate(true);}
    void navigate(){invalidate(true);}
    private boolean sameDocument(){
        return portal.page!=null&&token!=null&&portal.navigation==navigation&&url.equals(portal.page.getUrl())&&Account.trusted(url);
    }
    boolean active(){
        return resumed&&focused&&portal.p!=null&&!portal.isDestroyed()&&!portal.isFinishing()&&sameDocument()&&
            portal.page.isShown()&&portal.page.getWindowVisibility()==View.VISIBLE&&portal.page.getAlpha()>0f&&
            SystemClock.elapsedRealtime()<expires&&linked.equals(SubmissionProgress.owner(Account.handle(portal.p)))&&
            !Main.isSigningOut(portal.p);
    }
    void invalidate(boolean discard){
        generation++;ui.removeCallbacks(tick);checking=false;
        Cancel previous=request;request=null;if(previous!=null)try{previous.cancel();}catch(RuntimeException ignored){}
        if(sameDocument())evaluate("clear",null,null);
        if(discard){
            ui.removeCallbacks(expiry);
            if(registered!=null){registered.unregisterOnSharedPreferenceChangeListener(identityChanged);registered=null;}
            token=null;url=null;linked=null;
        }
    }
    private void evaluate(String action,JSONObject payload,ValueCallback<String> reply){
        if(!sameDocument()){if(reply!=null)reply.onReceiveValue(null);return;}
        try{
            if(script==null)script=CarbonStyle.asset(portal.page,"submission-progress.js");
            String expression=script+"("+JSONObject.quote(action)+","+JSONObject.quote(token)+","+JSONObject.quote(url)+","+
                JSONObject.quote(linked)+","+(payload==null?"null":payload.toString())+")";
            portal.page.evaluateJavascript(expression,reply);
        }catch(Exception unavailable){if(reply!=null)reply.onReceiveValue(null);}
    }
    private void schedule(long delay){
        ui.removeCallbacks(tick);
        if(active()&&!checking&&request==null)ui.postDelayed(tick,delay);
    }
    void probe(){
        if(!active()||checking||request!=null)return;
        final long g=generation;
        checking=true;
        evaluate("probe",null,raw->{
            if(g!=generation)return;
            checking=false;
            if(!active()){invalidate(false);return;}
            SubmissionProgress.Probe probe=SubmissionProgress.probe(raw,url,linked);
            if(probe==null){schedule(ApiRate.INTERVAL);return;}
            try {
                request=starter.start(portal,probe,result->{
                    if(g!=generation)return;
                    request=null;
                    if(!active()){invalidate(false);return;}
                    try{
                        JSONObject value=new JSONObject().put("ticket",probe.ticket).put("reply",result);
                        long delay="busy".equals(result.optString("status"))?Math.max(250,Math.min(10000,result.optLong("retryIn",ApiRate.INTERVAL))):
                            "ok".equals(result.optString("status"))?ApiRate.INTERVAL:10000;
                        checking=true;
                        evaluate("apply",value,ignored->{if(g==generation){checking=false;schedule(delay);}});
                    }catch(JSONException invalid){schedule(10000);}
                });
            }catch(RuntimeException unavailable){schedule(10000);}
        });
    }
}
