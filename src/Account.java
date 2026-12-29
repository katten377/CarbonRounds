package app.carbon.rounds;

import android.content.*;
import android.net.Uri;
import android.os.*;
import android.webkit.*;
import java.util.*;
import java.io.*;
import org.json.*;
import static app.carbon.rounds.Wake.*;

final class Account extends WebViewClient {
    static final String SITE="https://codeforces.com";
    static final String LIST=SITE+"/contests?locale=en&mobile=false";
    static final Handler ui=new Handler(Looper.getMainLooper());
    static Account worker;
    static boolean visible;
    static String script;
    static String handle(SharedPreferences p){return p.getString("cfUser","");}
    static boolean linked(SharedPreferences p){return !handle(p).isEmpty();}
    static boolean joined(SharedPreferences p,int id) {
        return linked(p) && p.getStringSet("joined",Collections.emptySet()).contains(""+id);
    }
    static boolean trusted(String url){
        if(url==null)return false;
        Uri u=Uri.parse(url);
        return "https".equals(u.getScheme()) && "codeforces.com".equals(u.getEncodedAuthority());
    }
    static WebView web(Context c,WebViewClient client){
        WebView v=new WebView(c);
        WebSettings s=v.getSettings();
        s.setAllowFileAccess(false);s.setAllowContentAccess(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setDomStorageEnabled(true);s.setJavaScriptEnabled(true);
        s.setUseWideViewPort(true);s.setLoadWithOverviewMode(true);s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        CookieManager.getInstance().setAcceptThirdPartyCookies(v,false);
        v.setWebViewClient(client);return v;
    }
    public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){
        return r.isForMainFrame() && !trusted(r.getUrl().toString());
    }
    static void inspect(WebView v,ValueCallback<JSONObject> callback){
        if(!trusted(v.getUrl())){callback.onReceiveValue(null);return;}
        try {
            if(script==null)try(Scanner sc=new Scanner(v.getContext().getAssets().open("account.js"),"UTF-8")) {
                script=sc.useDelimiter("\\A").next();
            }
            v.evaluateJavascript(script+"()",raw->{
                JSONObject data=null;
                try {if(raw!=null)data=new JSONObject(raw);}catch(JSONException ignored){}
                callback.onReceiveValue(data);
            });
        }catch(Exception e){callback.onReceiveValue(null);}
    }
    static Set<String> ids(JSONObject result,String key){
        Set<String> out=new HashSet<>();
        JSONArray values=result.optJSONArray(key);
        if(values!=null)for(int i=0;i<values.length();i++)out.add(values.optString(i));
        return out;
    }
    static void reset(SharedPreferences p){
        p.edit().remove("cfUser").remove("joined").remove("accountInfo").remove("checked").apply();
    }
    static boolean record(SharedPreferences p,JSONObject data,boolean interactive){
        if(data==null || !data.has("seen") || !data.has("joined") || !data.has("open"))return false;
        String user=data.optString("handle","");
        if(!user.matches("[A-Za-z0-9_.-]{1,64}"))return false;
        if(!user.equals(handle(p))) {
            if(!interactive)return false;
            reset(p);
        }
        Set<String> known=copy(p,"joined");
        known.removeAll(ids(data,"seen"));
        known.addAll(ids(data,"joined"));
        p.edit().putString("cfUser",user).putStringSet("joined",known)
            .putLong("checked",System.currentTimeMillis()).remove("expired").remove("accountInfo").apply();
        return true;
    }
    static void sync(Context c,Runnable done){sync(c,false,done);}
    static void sync(Context c,boolean fromCard,Runnable done){
        ui.post(()->{
            if(visible || worker!=null || (!fromCard && !linked(prefs(c)))){done.run();return;}
            worker=new Account(c,done);
            try {worker.begin();}catch(RuntimeException e){worker.finish("Не удалось открыть WebView");}
        });
    }
    final Context context;
    final SharedPreferences p;
    final Runnable done;
    final String user;
    WebView view;
    boolean reading;
    final Runnable timeout=()->finish("Нет ответа от Codeforces");
    Account(Context c,Runnable done){context=c;p=prefs(c);this.done=done;user=handle(p);}
    void begin(){
        view=web(context,this);
        view.layout(0,0,1080,1800);
        ui.postDelayed(timeout,42000);
        view.loadUrl(LIST);
    }
    void finish(String info) {
        if(worker!=this)return;
        worker=null;ui.removeCallbacks(timeout);
        if(info!=null && user.equals(handle(p)))p.edit().putString("accountInfo",info).apply();
        if(view!=null){
            CookieManager.getInstance().flush();
            view.stopLoading();view.destroy();
        }
        done.run();
    }
    public void onPageFinished(WebView page,String url){
        if(worker!=this || reading || !trusted(url) || !url.equals(page.getUrl()))return;
        reading=true;
        inspect(page,data->{
            if(worker!=this)return;
            reading=false;
            if(!url.equals(page.getUrl()))return;
            if(!user.equals(handle(p))){finish(null);return;}
            if(user.isEmpty()){
                // An unlinked session can be checked only after returning from the user's card.
                record(p,data,true);
                finish(null);return;
            }
            if(data!=null && (data.optBoolean("login") ||
                (data.has("handle") && !user.equals(data.optString("handle"))))){
                reset(p);
                p.edit().putBoolean("expired",true).apply();
                finish(null);return;
            }
            finish(record(p,data,false)?null:"Не удалось проверить участие на Codeforces");
        });
    }
}
