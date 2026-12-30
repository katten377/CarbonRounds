package app.carbon.rounds;

import android.app.*;
import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.time.format.*;
import java.util.*;
import static app.carbon.rounds.Plan.*;
import static app.carbon.rounds.Wake.*;

public class Main extends Activity {
    // CookieManager completes asynchronously on the main looper. Keep the gate
    // across Activity recreation, and the marker across process death.
    static final String SIGN_OUT_PENDING="signOutPending";
    private static volatile boolean clearingCookies;
    private static java.lang.ref.WeakReference<Main> foreground=new java.lang.ref.WeakReference<>(null);
    static boolean isSigningOut(SharedPreferences preferences){
        if(clearingCookies)return true;
        try{return preferences.getBoolean(SIGN_OUT_PENDING,false);}
        catch(ClassCastException corrupted){return true;}
    }
    static boolean isSigningOut(Context c){return isSigningOut(prefs(c));}

    SharedPreferences p;
    LinearLayout root, body;
    ScrollView scroll;
    TextView countdown;
    ImageButton refreshIcon;
    long started;
    long start, renderDay, nextCheck, nextStart, renderedAt;
    ZoneId renderZone;
    int bg, ink, soft, gold, line, surface, raised, selected, accent, positive;
    CarbonPalette palette;
    boolean settings, busy, active, dark;
    final Handler handler=new Handler(Looper.getMainLooper());
    final Locale ru=new Locale("ru");
    long wallNow(){return System.currentTimeMillis();}
    final Runnable tick=new Runnable() {
        public void run() {
            if(!active || settings) return;
            long now=wallNow();
            ZoneId zone=ZoneId.systemDefault();
            // A rollback may make a contest that was filtered during the last render upcoming again.
            if(now<renderedAt){render(false);return;}
            if(!busy && now>=nextCheck){load();return;}
            if(!zone.equals(renderZone) || Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toEpochDay()!=renderDay || now>=nextStart){render(false);return;}
            if(countdown!=null) {
                long sec=(start-now+999)/1000;
                if(sec<=0) {render(false);return;}
                countdown.setText((sec>=86400?sec/86400+"д ":"")+
                    String.format(ru,"%02d:%02d:%02d",sec/3600%24,sec/60%60,sec%60));
            }
            handler.postDelayed(this,1000);
        }
    };
    public void onCreate(Bundle state) {
        setTheme(Wake.dark(this)?R.style.CarbonRoundsDark:R.style.CarbonRoundsLight);
        super.onCreate(state);
        p=prefs(this);
        if(!p.getBoolean("manualOnly",false))
            p.edit().putBoolean("manualOnly",true).remove("tapTerms").remove("tried").remove("auto").remove("terms").remove("manual").remove("pendingTerms")
                .remove("pendingName").remove("pendingKey").apply();
        settings=state!=null && state.getBoolean("settings");
        if(Build.VERSION.SDK_INT>=33) getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
            android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,()->{
                if(settings)switchTab(false);else moveTaskToBack(true);
            });
        root=column();
        root.setBackgroundColor(Wake.palette(this).canvas);
        setContentView(root);
        root.setOnApplyWindowInsetsListener((v,i)->{
            v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),
                i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
            return i;
        });
        Sync.schedule(this);
        load();
        if(Build.VERSION.SDK_INT>=33 && !p.getBoolean("asked",false)) ask();
    }
    void ask() {
        p.edit().putBoolean("asked",true).apply();
        requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},8);
    }
    public void onRequestPermissionsResult(int code,String[] names,int[] results) {
        super.onRequestPermissionsResult(code,names,results);
        Wake.refresh(this);render(false);
    }
    protected void onNewIntent(Intent i) {super.onNewIntent(i);settings=false;render(true);}
    protected void onSaveInstanceState(Bundle out) {super.onSaveInstanceState(out);out.putBoolean("settings",settings);}
    protected void onResume() {
        super.onResume();active=true;openingCard=false;
        foreground=new java.lang.ref.WeakReference<>(this);
        Wake.refresh(this);render(false);
        if(isSigningOut(p) && !clearingCookies)beginSignOut();
        checkAccountRecheck();
        long age=System.currentTimeMillis()-p.getLong("attempt",0);
        if(!busy && (age<0 || age>=300000)) load();
    }
    // onResume can precede the closing Portal's onDestroy. Keep the durable
    // recheck marker until the final browser instance can no longer write cookies.
    static void onPortalClosed(){
        Main current=foreground.get();
        if(current!=null && current.active && !current.isFinishing() && !current.isDestroyed())
            current.checkAccountRecheck();
    }
    private void checkAccountRecheck(){
        if(isSigningOut(p) || Account.visible || Portal.hasOpenWebView() || !p.getBoolean("recheck",false))return;
        boolean fromCard=p.getBoolean("fromCard",false);
        p.edit().remove("recheck").remove("fromCard").apply();
        Account.sync(getApplicationContext(),fromCard,()->{if(active)render(false);});
    }
    protected void onPause() {
        active=false;handler.removeCallbacks(tick);
        if(foreground.get()==this)foreground.clear();
        super.onPause();
    }
    public void onBackPressed() {if(settings) switchTab(false); else super.onBackPressed();}
    void load() {
        if(busy)return;
        busy=true;started=SystemClock.uptimeMillis();
        if(active)render(false);
        Sync.load(this,()->runOnUiThread(()->{
            Runnable complete=()->{
                busy=false;
                if(active){render(false);}
            };
            long delay=550-(SystemClock.uptimeMillis()-started);
            if(delay>0 && active)handler.postDelayed(complete,delay);else complete.run();
        }));
    }
    int dp(int d) {return Math.round(d*getResources().getDisplayMetrics().density);}
    LinearLayout column() {LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.VERTICAL);return v;}
    LinearLayout row(LinearLayout parent) {
        LinearLayout l=new LinearLayout(this);l.setGravity(Gravity.CENTER_VERTICAL);parent.addView(l,-1,-2);return l;
    }
    void grow(View v) {v.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));}
    TextView label(LinearLayout parent,String text,int size,int color,boolean bold) {
        TextView t=new TextView(this);
        t.setText(text);t.setTextColor(color);t.setTextSize(size);
        t.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",0));
        t.setPadding(0,dp(3),0,dp(3));
        t.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(t,-2,-2);return t;
    }
    void box(View v,int color,int radius) {
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x20000000|(ink&0xffffff)),g,null));
    }
    TextView action(LinearLayout parent,String text,boolean primary,Runnable work) {
        TextView t=label(parent,text,15,primary?gold:ink,true);
        t.setGravity(Gravity.CENTER);t.setMinHeight(dp(48));t.setMinWidth(dp(48));
        t.setPadding(dp(10),dp(6),dp(10),dp(6));box(t,primary?selected:raised,12);
        if(parent==body){
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
            lp.setMargins(0,dp(6),0,dp(6)); t.setLayoutParams(lp);
        }
        t.setOnClickListener(v->work.run());t.setFocusable(true);
        return t;
    }
    boolean narrow(int requiredDp){
        Configuration config=getResources().getConfiguration();
        return config.screenWidthDp<requiredDp*config.fontScale;
    }
    void space(int h) {body.addView(new View(this),-1,dp(h));}
    void rule() {View v=new View(this);v.setBackgroundColor(line);body.addView(v,-1,dp(1));}
    void section(String title) {space(18);label(body,title,17,ink,true).setAccessibilityHeading(true);space(7);}
    void switchTab(boolean target) {if(settings!=target){settings=target;render(true);}}
    void render(boolean animate) {
        handler.removeCallbacks(tick);countdown=null;
        palette=Wake.palette(this); dark=palette.dark;
        accent=palette.accent; positive=palette.positive;
        bg=palette.canvas; ink=palette.text;
        gold=palette.action; soft=palette.quiet;
        line=palette.stroke; surface=palette.paper;
        raised=palette.raised; selected=palette.selected;
        getWindow().getDecorView().setSystemUiVisibility(dark?0:0x2010);
        getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(bg);
        int y=scroll==null||animate?0:scroll.getScrollY();
        if(refreshIcon!=null)refreshIcon.clearAnimation();
        root.removeAllViews();root.setBackgroundColor(bg);
        LinearLayout top=row(root);top.setPadding(dp(17),dp(4),dp(9),dp(4));
        ImageView mark=new ImageView(this);mark.setImageResource(R.drawable.cf);mark.setColorFilter(accent);
        top.addView(mark,dp(26),dp(26));
        top.addView(new View(this),dp(10),1);
        top.setMinimumHeight(dp(56));
        TextView heading=label(top,settings?"Настройки":"Туры",24,ink,true);
        heading.setTypeface(Typeface.create(Typeface.DEFAULT,700,false));
        heading.setAccessibilityHeading(true);
        grow(heading);
        if(!settings) {
            refreshIcon=new ImageButton(this);
            refreshIcon.setImageResource(R.drawable.refresh);refreshIcon.setColorFilter(gold);
            refreshIcon.setContentDescription(busy?"Обновление расписания":"Обновить расписание");
            refreshIcon.setEnabled(!busy);refreshIcon.setOnClickListener(v->load());
            box(refreshIcon,0,24);top.addView(refreshIcon,dp(48),dp(48));
            if(busy){
                android.view.animation.RotateAnimation rotation=new android.view.animation.RotateAnimation(
                    0,360,1,0.5f,1,0.5f);
                rotation.setDuration(800);rotation.setRepeatCount(-1);
                rotation.setInterpolator(new android.view.animation.LinearInterpolator());
                refreshIcon.startAnimation(rotation);
            }
        }
        scroll=new ScrollView(this);body=column();body.setPadding(dp(16),0,dp(16),dp(24));
        scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        if(settings) preferences(); else schedule();
        View edge=new View(this);edge.setBackgroundColor(line);root.addView(edge,-1,dp(1));
        LinearLayout nav=row(root);nav.setPadding(dp(12),dp(5),dp(12),dp(6));nav.setBackgroundColor(surface);
        for(int i=0;i<2;i++) {
            boolean tab=i==1;
            TextView v=action(nav,tab?"Настройки":"Туры",false,()->switchTab(tab));
            grow(v);v.setSelected(tab==settings);
            if(narrow(260))v.setTextSize(13);
            if(tab==settings){box(v,selected,12);v.setTextColor(accent);}else {box(v,0,12);v.setTextColor(soft);}
        }
        if(animate){body.setAlpha(0f);body.animate().alpha(1f).setDuration(160).start();}
        ScrollView current=scroll;
        if(y>0)current.post(()->current.scrollTo(0,y));
        tick.run();
    }
    void open(Intent intent) {
        try {startActivity(intent);} catch(ActivityNotFoundException e) {toast("Не удалось открыть. Проверьте браузер и настройки телефона.");}
    }
    void toast(String message) {Toast.makeText(this,message,Toast.LENGTH_LONG).show();}
    void openPortal(int id){
        if(isSigningOut(p)){toast("Дождитесь завершения выхода из Codeforces.");return;}
        open(Portal.intent(this,id));
    }
    interface SessionClearer {void clear(java.util.function.Consumer<Boolean> completion);}
    void beginSignOut(){beginSignOut(Main::clearWebSession);}
    void beginSignOut(SessionClearer clearer){
        if(clearingCookies)return;
        if(Account.visible || Portal.hasOpenWebView()){toast("Сначала закройте встроенный браузер.");return;}
        clearingCookies=true;
        Context context=getApplicationContext();
        SharedPreferences preferences=prefs(context);
        try{
            if(!preferences.edit().putBoolean(SIGN_OUT_PENDING,true)
                .remove("recheck").remove("fromCard").remove("expired").commit())
                throw new IllegalStateException("Could not persist sign-out gate");
            if(Account.worker!=null)Account.worker.finish(null);
            Account.reset(preferences);
            // No Portal or account worker may open while the clear is in progress.
            clearer.clear(complete->finishSignOut(context,complete));
        }catch(RuntimeException unavailable){
            android.util.Log.w("CarbonRounds","Could not clear WebView session",unavailable);
            finishSignOut(context,false);
        }
        if(active && !isFinishing() && !isDestroyed())render(false);
    }
    // The local account cache can be empty although an authenticated WebView
    // session survives. Offer a recovery action only when browser data exists.
    static boolean hasWebSession(){
        try{return android.webkit.CookieManager.getInstance().hasCookies();}
        catch(RuntimeException unavailable){return true;}
    }
    private static void clearWebSession(java.util.function.Consumer<Boolean> completion){
        android.webkit.WebStorage.getInstance().deleteAllData();
        android.webkit.CookieManager cookies=android.webkit.CookieManager.getInstance();
        cookies.removeAllCookies(removed->{
            boolean complete=false;
            try{
                cookies.flush();
                // A false callback means there were no cookies to remove.
                complete=!cookies.hasCookies();
            }catch(RuntimeException failure){
                android.util.Log.w("CarbonRounds","Cookie clear verification failed",failure);
            }
            completion.accept(complete);
        });
    }
    private static void finishSignOut(Context context,boolean complete){
        // A failed clear leaves the durable gate intact; the user can retry.
        SharedPreferences preferences=prefs(context);
        if(complete && !preferences.edit().remove(SIGN_OUT_PENDING).commit())
            preferences.edit().putBoolean(SIGN_OUT_PENDING,true).apply();
        clearingCookies=false;
        try{Wake.refresh(context);}catch(RuntimeException e){android.util.Log.w("CarbonRounds","Reminder refresh failed",e);}
        Main current=foreground.get();
        if(current!=null && current.active && !current.isFinishing() && !current.isDestroyed())current.render(false);
    }
    boolean openingCard;
    void openCard(Round r){
        if(!active || isFinishing() || openingCard)return;
        if(isSigningOut(p)){toast("Дождитесь завершения выхода из Codeforces.");return;}
        long now=System.currentTimeMillis();
        if(Account.joined(p,r.id) || copy(p,"skip").contains(""+r.id) || r.start<=now){render(false);return;}
        Registration.State state=Registration.state(p,r,now);
        if(state==Registration.State.OPEN || state==Registration.State.UNKNOWN){
            for(Round current:Sync.cached(this)){
                if(!current.key().equals(r.key()))continue;
                openingCard=true;
                try {startActivity(Portal.intent(this,r.id));}
                catch(ActivityNotFoundException e){openingCard=false;toast("Не удалось открыть карточку тура.");}
                return;
            }
        }
        render(false);
    }
    void schedule() {
        nextStart=Long.MAX_VALUE;
        long now=wallNow(), updated=p.getLong("updated",0);
        ZoneId zone=ZoneId.systemDefault();
        renderedAt=now;
        renderDay=Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toEpochDay();
        nextCheck=now+300000;
        renderZone=zone;
        List<Round> rounds=Sync.cached(this);
        if(p.getBoolean("offline",false) || (updated>0 && now-updated>7200000))
            label(body,updated==0?"Не удалось загрузить туры. Проверьте интернет и нажмите ↻.":
                "Расписание на "+DateTimeFormatter.ofPattern("d MMM, HH:mm",ru).format(Instant.ofEpochMilli(updated).atZone(zone))+". Возможны изменения.",14,soft,false);
        if(!p.getBoolean("enabled",true) || !allowed(this) || !precise(this))
            action(body,!p.getBoolean("enabled",true)||!allowed(this)?"Уведомления выключены":"Напоминания могут опоздать",false,()->switchTab(true));
        Set<String> skip=copy(p,"skip");
        LocalDate today=Instant.ofEpochMilli(now).atZone(zone).toLocalDate(), day=null;

        for(Round r:rounds) {
            if(r.start<=now)continue;
            nextStart=Math.min(nextStart,r.start);
            LocalDate d=r.local(zone).toLocalDate();
            if(!d.equals(day)) {
                day=d;
                String prefix=d.equals(today)?"Сегодня":d.equals(today.plusDays(1))?"Завтра":
                    DateTimeFormatter.ofPattern("EEEE",ru).format(d);
                String date=prefix.substring(0,1).toUpperCase(ru)+prefix.substring(1)+", "+DateTimeFormatter.ofPattern("d MMMM",ru).format(d);
                space(16);
                TextView dayTitle=label(body,date,15,d.equals(today)?gold:soft,true);
                dayTitle.setAccessibilityHeading(true);
                dayTitle.setPadding(dp(2),dp(3),0,dp(2));
            }
            space(8);
            boolean muted=skip.contains(""+r.id);
            boolean first=countdown==null && !muted;
            LinearLayout item=column();
            item.setPadding(dp(15),dp(12),dp(15),dp(14));body.addView(item,-1,-2);
            GradientDrawable card=new GradientDrawable();
            card.setColor(muted?bg:surface);
            card.setCornerRadius(dp(18));
            card.setStroke(dp(1),line);
            item.setBackground(card);
            TextView name=label(item,r.name,18,muted?soft:ink,true);
            name.setTypeface(Typeface.create(Typeface.DEFAULT,650,false));
            name.setLineSpacing(dp(1),1f);
            name.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_BALANCED);
            LinearLayout meta=row(item);
            TextView timeText=label(meta,time(r),16,muted?soft:ink,true);
            timeText.setFontFeatureSettings("tnum");
            int min=r.seconds/60;
            String length=min==0?r.seconds+" с":((min>=60?min/60+" ч ":"")+(min%60!=0?min%60+" мин":"")).trim();
            grow(label(meta,"  ·  "+length,15,soft,false));
            if(muted && Account.joined(p,r.id))label(narrow(340)?item:meta,"Пропущен",13,soft,true);
            name.setOnClickListener(v->open(link("contest/"+r.id)));
            if(first) {
                LinearLayout clock=row(item);
                clock.setPadding(0,dp(6),0,0);
                boolean wrap=narrow(352);
                if(wrap)clock.setOrientation(LinearLayout.VERTICAL);
                label(clock,"До старта",14,soft,false);
                if(!wrap)clock.addView(new View(this),dp(12),1);
                start=r.start;countdown=label(clock,"",23,accent,true);countdown.setFontFeatureSettings("tnum");
                countdown.setTypeface(Typeface.create(Typeface.DEFAULT,700,false));
                countdown.setLetterSpacing(0.01f);
                if(!wrap)countdown.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
                countdown.setMaxLines(1);
                countdown.setAutoSizeTextTypeUniformWithConfiguration(14,23,1,android.util.TypedValue.COMPLEX_UNIT_SP);
                if(wrap)countdown.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));else grow(countdown);
            }
            item.addView(new View(this),-1,dp(10));
            LinearLayout actions=row(item);
            boolean stacked=narrow(354);
            if(stacked)actions.setOrientation(LinearLayout.VERTICAL);
            Registration.State status=Registration.state(p,r,now);
            long change=Registration.until(p,r);
            if(change>now && change<nextCheck)nextCheck=Math.min(nextCheck,change+1500);
            boolean joined=Account.joined(p,r.id);
            boolean opened=!joined && status==Registration.State.OPEN;
            boolean unknown=status==Registration.State.UNKNOWN;
            String caption=joined?"Вы зарегистрированы":opened?"Регистрация":unknown?"Проверить на сайте":
                status==Registration.State.WAIT?"Ещё не открыта":"Регистрация закрыта";
            if(muted && !joined)caption="Тур пропущен";
            TextView reg=action(actions,caption,false,()->openCard(r));
            if(stacked)reg.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));else grow(reg);
            reg.setTextSize(joined?13:15);
            reg.setPadding(dp(6),dp(5),dp(6),dp(5));
            box(reg,opened&&!muted?selected:raised,12);
            reg.setTextColor(joined?positive:muted?soft:opened?accent:unknown?ink:soft);
            if(joined){
                android.graphics.drawable.Drawable check=getDrawable(R.drawable.check).mutate();
                check.setTint(positive);
                reg.setCompoundDrawablesRelativeWithIntrinsicBounds(check,null,null,null);
                reg.setCompoundDrawablePadding(dp(3));
                reg.setPadding(dp(9),dp(5),dp(9),dp(5));
            }
            reg.setEnabled(!muted && !joined && (unknown||opened));
            actions.addView(new View(this),dp(12),dp(6));
            TextView skipButton=action(actions,muted?"Вернуть":"Пропустить",false,()->{
                Set<String> ids=copy(p,"skip");
                if(!ids.remove(""+r.id))ids.add(""+r.id);
                save(p.edit().putStringSet("skip",ids));
            });
            skipButton.setTextSize(13);
            skipButton.setContentDescription((muted?"Вернуть тур ":"Пропустить тур ")+r.name);
            skipButton.setPadding(dp(12),dp(4),dp(12),dp(4));
            skipButton.setTextColor(muted?gold:palette.negative);
            box(skipButton,muted?selected:palette.negativeSurface,12);
            if(stacked){
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);
                lp.gravity=Gravity.END;
                skipButton.setLayoutParams(lp);
            }

        }
        if(day==null && (busy||updated>0)) {space(30);label(body,busy?"Загружаем расписание…":"Пока нет предстоящих туров",18,soft,false);}
    }
    void save(SharedPreferences.Editor editor) {editor.apply();Wake.refresh(this);render(false);}
    void preferences() {
        section("Тема");
        LinearLayout themes=row(body);
        if(narrow(278))themes.setOrientation(LinearLayout.VERTICAL);
        String[] options={"Система","Светлая","Тёмная"};
        for(int i=0;i<3;i++) {
            if(i>0)themes.addView(new View(this),dp(6),dp(6));
            int index=i;
            TextView v=action(themes,options[i],p.getInt("theme",0)==i,()->save(p.edit().putInt("theme",index)));
            v.setSelected(p.getInt("theme",0)==i);v.setPadding(0,0,0,0);
            if(narrow(278))v.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));else grow(v);
        }
        setting("Акцент",CarbonPalette.LABELS[CarbonPalette.index(palette.key)],this::chooseAccent);
        space(20);rule();space(12);
        Switch toggle=new Switch(this);toggle.setText("Уведомления");toggle.setTextColor(ink);
        toggle.setTextSize(17);toggle.setTypeface(Typeface.create("sans-serif-medium",0));toggle.setMinHeight(dp(48));toggle.setChecked(p.getBoolean("enabled",true));
        toggle.setThumbTintList(ColorStateList.valueOf(toggle.isChecked()?accent:soft));
        toggle.setTrackTintList(ColorStateList.valueOf(line));body.addView(toggle,-1,-2);
        toggle.setOnCheckedChangeListener((v,on)->save(p.edit().putBoolean("enabled",on)));
        if(toggle.isChecked()) {
            if(!allowed(this))action(body,"Разрешить уведомления",false,this::notificationSettings);
            NotificationChannel channel=getSystemService(NotificationManager.class).getNotificationChannel(CHANNEL);
            if(channel!=null && channel.getImportance()>0 && channel.getImportance()<NotificationManager.IMPORTANCE_HIGH){
                label(body,"Важность канала снижена. Баннеры могут не появляться.",14,soft,false);
                action(body,"Настроить канал",false,()->open(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()).putExtra(Settings.EXTRA_CHANNEL_ID,CHANNEL)));
            }
            if(!precise(this)) {
                label(body,"Чтобы напоминания приходили вовремя, разрешите точные сигналы.",15,soft,false);
                action(body,"Настроить точные сигналы",false,()->open(new Intent("android.settings.REQUEST_SCHEDULE_EXACT_ALARM",Uri.parse("package:"+getPackageName()))));
            }
            int time=safeMorning(p);
            setting("Утренняя сводка",String.format(ru,"%02d:%02d",time/60,time%60),()->
                new TimePickerDialog(this,dialogStyle(),(v,h,m)->save(p.edit().putInt("morning",60*h+m)),time/60,time%60,true).show());
            setting("За сколько минут",android.text.TextUtils.join(", ",safeIntervals(p)),this::editMinutes);
            if(Build.VERSION.SDK_INT>=36 && !getSystemService(NotificationManager.class).canPostPromotedNotifications())
                label(body,"Android не разрешил Live Updates. Отсчёт останется в шторке.",14,soft,false);
            action(body,"Тест уведомлений",false,()->{
                if(!allowed(this)){notificationSettings();return;}
                new AlertDialog.Builder(this,dialogStyle()).setTitle("Тест уведомлений")
                    .setItems(new String[]{"Всплывающий баннер","Обратный отсчёт"},(dialog,index)->{
                        if(index==0)Wake.testBanner(this);else Wake.test(this);
                    }).show();
            });
            label(body,"На HyperOS разрешите автозапуск и выберите «Без ограничений» в настройках батареи приложения.",14,soft,false);
            action(body,"Настройки приложения",false,()->open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName()))));
        }
        space(10);rule();section("Codeforces");
        if(isSigningOut(p)){
            label(body,clearingCookies?"Завершается выход из Codeforces…":"Не удалось очистить данные входа.",15,ink,true);
            if(!clearingCookies)action(body,"Повторить выход",true,this::beginSignOut);
        }else if(!Account.linked(p)){
            if(p.getBoolean("expired",false))label(body,"Сеанс завершён. Войдите снова.",15,ink,true);
            label(body,"Войдите здесь, чтобы видеть свои регистрации. Для долгого сеанса отметьте «Запомнить меня».",15,soft,false);
            action(body,"Войти в Codeforces",true,()->openPortal(-1));
            action(body,"Открыть в браузере",false,()->open(link("enter?back=%2Fcontests")));
            if(hasWebSession())action(body,"Очистить сеанс Codeforces",false,this::beginSignOut);
        }else{
            label(body,Account.handle(p),20,ink,true);
            String at=CLOCK.format(Instant.ofEpochMilli(p.getLong("checked",0)).atZone(ZoneId.systemDefault()));
            label(body,p.getString("accountInfo","Участие проверено в "+at),14,soft,false);
            action(body,"Мои регистрации",false,()->openPortal(0));
            action(body,"Выйти на этом устройстве",false,this::beginSignOut);
        }
    }
    void notificationSettings() {
        if(Build.VERSION.SDK_INT>=33 && shouldShowRequestPermissionRationale("android.permission.POST_NOTIFICATIONS"))ask();
        else open(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));
    }
    void setting(String title,String value,Runnable run) {
        LinearLayout l=row(body);
        l.setPadding(0,dp(4),0,dp(4));
        TextView caption=label(l,title,16,ink,false);
        if(narrow(275))l.setOrientation(LinearLayout.VERTICAL);
        else {grow(caption);caption.setPadding(0,0,dp(10),0);}
        TextView val=action(l,value,false,run);val.setMaxWidth(dp(narrow(275)?260:145));val.setMaxLines(2);
        val.setTextColor(gold);val.setFontFeatureSettings("tnum");
        val.setEllipsize(android.text.TextUtils.TruncateAt.END);l.setOnClickListener(v->run.run());
    }
    int dialogStyle(){
        int index=CarbonPalette.index(palette.key);
        int[] styles=dark
            ?new int[]{R.style.CarbonDialogDark,R.style.CarbonDialogDarkMist,R.style.CarbonDialogDarkSteel,R.style.CarbonDialogDarkBrick,R.style.CarbonDialogDarkMint}
            :new int[]{R.style.CarbonDialogLight,R.style.CarbonDialogLightMist,R.style.CarbonDialogLightSteel,R.style.CarbonDialogLightBrick,R.style.CarbonDialogLightMint};
        return styles[index];
    }
    void chooseAccent(){
        new AlertDialog.Builder(this,dialogStyle()).setTitle("Акцент")
            .setSingleChoiceItems(CarbonPalette.LABELS,CarbonPalette.index(palette.key),(dialog,index)->{
                dialog.dismiss();save(p.edit().putString("accent",CarbonPalette.KEYS[index]));
            }).setNegativeButton("Отмена",null).show();
    }
    void editMinutes() {
        AlertDialog.Builder builder=new AlertDialog.Builder(this,dialogStyle());
        EditText input=new EditText(builder.getContext());
        input.setText(android.text.TextUtils.join(", ",safeIntervals(p)));input.setSingleLine();
        input.setKeyListener(android.text.method.DigitsKeyListener.getInstance("0123456789, ;"));
        input.setRawInputType(android.text.InputType.TYPE_CLASS_TEXT);
        AlertDialog dialog=builder.setTitle("За сколько минут напомнить").setMessage("От 1 до 10 080 минут. Разделяйте значения запятыми.")
            .setView(input).setPositiveButton("Сохранить",null).setNegativeButton("Отмена",null).show();
        dialog.getButton(-1).setOnClickListener(v->{
            try {
                SortedSet<Integer> set=intervals(input.getText().toString());
                if(set.isEmpty())throw new IllegalArgumentException();
                dialog.dismiss();save(p.edit().putString("minutes",android.text.TextUtils.join(", ",set)));
            } catch(IllegalArgumentException e){input.setError("Например, 60, 30, 10");}
        });
    }
}
