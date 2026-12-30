package app.carbon.rounds;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import static app.carbon.rounds.Account.*;

public class Portal extends Activity {
    // A closing Portal may remain alive briefly after Activity.finish().
    // Cookie deletion must not start while that WebView can still write cookies.
    private static int openWebViews, openPortals;
    static boolean hasOpenWebView(){return openWebViews>0;}
    WebView page;
    final PortalProgress progress=new PortalProgress(this);
    TextView title;
    int accent;
    SharedPreferences p;
    boolean login, pending, dark, entered, countedView;
    int navigation;
    int target;
    String formUrl(){return SITE+"/contestRegistration/"+target;}
    void external(){
        String path=target>0?"contestRegistration/"+target:login?"enter":"contests";
        try {
            Intent launch=Wake.link(path);
            String shown=page==null?null:page.getUrl();
            if(trusted(shown))launch.setData(Uri.parse(shown));
            startActivity(launch);
        }
        catch(ActivityNotFoundException e){Toast.makeText(this,"Браузер недоступен",Toast.LENGTH_SHORT).show();}
    }
    void listResult(org.json.JSONObject data){
        if(record(p,data,true)){
            try{Wake.refresh(this);}catch(RuntimeException e){android.util.Log.w("CarbonRounds","Reminder refresh failed",e);}
            title.setText(handle(p));
            if(login || (target>0 && ids(data,"joined").contains(""+target))){
                finish();
            }else if(target>0 && pending){
                pending=false;
                page.loadUrl(formUrl());
            }
        }else if(data!=null && data.optBoolean("login")){
            reset(p);title.setText("codeforces.com");
            if(target>0 && !pending){pending=true;page.loadUrl(ENTER);}
        }
    }
    static final String ENTER=SITE+"/enter?back=%2Fcontests%3Flocale%3Den%26mobile%3Dfalse";
    static Intent intent(Context c,int id) {
        return new Intent(c,Portal.class).putExtra("id",id);
    }
    int dp(int size){return Math.round(size*getResources().getDisplayMetrics().density);}
    void icon(LinearLayout bar,int resource,String label,Runnable action){
        ImageButton b=new ImageButton(this);
        b.setImageResource(resource);b.setColorFilter(accent);b.setContentDescription(label);
        b.setBackgroundResource(android.R.drawable.list_selector_background);
        b.setOnClickListener(v->action.run());bar.addView(b,dp(52),dp(52));
    }
    public void onCreate(Bundle state) {
        setTheme(Wake.dark(this)?R.style.CarbonRoundsDark:R.style.CarbonRoundsLight);
        super.onCreate(state);
        // Notification actions can open this Activity without passing through Main.
        // Never create a WebView against the session that is being deleted.
        if(Main.isSigningOut(this)){
            Toast.makeText(this,"Сначала завершите выход из Codeforces в Carbon Rounds.",Toast.LENGTH_SHORT).show();
            super.finish();return;
        }
        entered=true;openPortals++;
        visible=true;
        if(worker!=null)worker.finish(null);
        p=Wake.prefs(this);
        int id=getIntent().getIntExtra("id",0);
        login=id==-1;target=id;pending=false;
        if(id>0 && getIntent().getBooleanExtra("fromNotification",false)){
            Plan.Round match=null;
            for(Plan.Round r:Sync.cached(this))if(r.id==id){match=r;break;}
            if(match==null || match.start<=System.currentTimeMillis() || Wake.copy(p,"skip").contains(""+id) ||
                "Открыть тур".equals(Wake.registrationCaption(this,match))){
                try{startActivity(Wake.link("contest/"+id));}
                catch(ActivityNotFoundException e){Toast.makeText(this,"Браузер недоступен",Toast.LENGTH_SHORT).show();}
                finish();return;
            }
        }
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setOnApplyWindowInsetsListener((v,i)->{
            v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),
                i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;
        });
        CarbonPalette palette=Wake.palette(this);dark=palette.dark;
        int bg=palette.canvas;
        accent=palette.action;
        root.setBackgroundColor(bg);
        getWindow().getDecorView().setSystemUiVisibility(dark?0:0x2010);
        getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(bg);
        LinearLayout bar=new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);bar.setPadding(dp(6),dp(2),dp(6),dp(2));
        root.addView(bar,-1,-2);
        icon(bar,R.drawable.back,"Назад",this::finish);
        title=new TextView(this);title.setText("codeforces.com");title.setGravity(Gravity.CENTER);
        title.setTextSize(17);title.setSingleLine(true);title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));
        title.setTextColor(palette.text);bar.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        icon(bar,R.drawable.external,"Открыть в браузере",this::external);
        setContentView(root);
        try {
            page=web(this,new WebViewClient(){
                public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest req) {
                    return req.isForMainFrame()&&!trusted(req.getUrl().toString());
                }
                public void onPageStarted(WebView w,String url,android.graphics.Bitmap icon){
                    progress.navigate();navigation++;
                    w.setAlpha(0f);
                    if(!trusted(url))w.stopLoading();
                }
                public void onReceivedError(WebView w,WebResourceRequest req,WebResourceError error){
                    if(!req.isForMainFrame()||isFinishing()||isDestroyed())return;
                    progress.navigate();navigation++;
                    Toast.makeText(Portal.this,"Не удалось загрузить Codeforces. Проверьте соединение.",Toast.LENGTH_LONG).show();
                    finish();
                }
                public void onPageCommitVisible(WebView w,String url){
                    CarbonStyle.apply(w,url,dark);
                }
                public void onPageFinished(WebView w,String url){
                    if(!trusted(url)||!url.equals(w.getUrl())||isFinishing())return;
                    int token=navigation;
                    CarbonStyle.apply(w,url,dark,()->{
                        if(isDestroyed()||isFinishing()||token!=navigation)return;
                        w.postVisualStateCallback(token,new WebView.VisualStateCallback(){
                            public void onComplete(long id){
                                if(!isDestroyed()&&id==navigation&&url.equals(w.getUrl())){
                                    w.setAlpha(1f);progress.document(w,url,token);
                                }
                            }
                        });
                    });
                    CookieManager.getInstance().flush();
                    String path=Uri.parse(url).getPath();
                    if(target>0 && ("/enter".equals(path)||"/enter/".equals(path)))pending=true;
                    if(target>0 && formUrl().equals(SITE+path))pending=false;
                    if("/contests".equals(path)||"/contests/".equals(path)){
                        inspect(w,data->{
                            if(!isFinishing()&&!isDestroyed()&&token==navigation&&url.equals(w.getUrl()))listResult(data);
                        });
                    }else if((login||pending) && ("/".equals(path)||path.startsWith("/profile/")))w.loadUrl(LIST);
                }
            });
            openWebViews++;countedView=true;
            page.setAlpha(0f);
            page.setBackgroundColor(bg);
            root.addView(page,new LinearLayout.LayoutParams(-1,0,1));
            String url=login?ENTER:id>0?formUrl():LIST;
            page.loadUrl(url);
        }catch(RuntimeException unavailable){
            external();finish();
        }
    }
    protected void onDestroy(){
        progress.finish();
        boolean closedPortal=entered;
        try{
            if(page!=null){
                try{page.stopLoading();}finally{
                    try{if(page.getParent() instanceof ViewGroup)((ViewGroup)page.getParent()).removeView(page);}
                    finally{page.destroy();}
                }
            }
        }finally{
            if(countedView){openWebViews--;countedView=false;}
            if(entered){
                openPortals--;entered=false;
                visible=openPortals>0;
            }
            super.onDestroy();
            if(closedPortal && !visible && !hasOpenWebView())Main.onPortalClosed();
        }
    }
    protected void onResume(){
        super.onResume();
        if(!entered || isFinishing())return;
        if(Main.isSigningOut(this)){super.finish();return;}
        visible=true;progress.resume();
    }
    public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);progress.focus(focused);
    }
    protected void onPause(){
        progress.pause();
        if(page!=null)CookieManager.getInstance().flush();
        super.onPause();
    }
    public void finish(){
        progress.finish();
        // Keep the interactive gate held through WebView destruction. Another Portal
        // may also be open; finishing either one must not permit a hidden sync.
        if(entered && !Main.isSigningOut(this)){
            SharedPreferences prefs=Wake.prefs(this);
            // Multiple Portals can close before Main consumes the queued recheck.
            // Preserve a card-origin request only while that same recheck remains pending.
            boolean fromCard=target>0 || (prefs.getBoolean("recheck",false) && prefs.getBoolean("fromCard",false));
            prefs.edit().putBoolean("recheck",true).putBoolean("fromCard",fromCard).apply();
        }
        super.finish();
    }
}
