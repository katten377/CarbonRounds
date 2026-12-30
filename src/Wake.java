package app.carbon.rounds;

import android.app.*;
import android.app.job.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.service.notification.StatusBarNotification;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import static android.app.PendingIntent.*;
import static app.carbon.rounds.Plan.*;

public class Wake extends BroadcastReceiver {
    static final String CHANNEL="rounds", TIMER="countdown";
    static final String TEST_ROUND="Test Round";
    static boolean dark(Context c) {
        int theme=prefs(c).getInt("theme",0);
        return theme==2 || (theme==0 && (c.getResources().getConfiguration().uiMode &
            android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES);
    }
    static CarbonPalette palette(Context c){return CarbonPalette.of(dark(c),prefs(c).getString("accent","amber"));}
    static int accent(boolean dark){return CarbonPalette.of(dark,"amber").accent;}
    static final int FLAGS=FLAG_IMMUTABLE|FLAG_UPDATE_CURRENT;
    static final DateTimeFormatter CLOCK=DateTimeFormatter.ofPattern("HH:mm");
    static SharedPreferences prefs(Context c) {return c.getSharedPreferences("rounds",0);}
    static Set<String> copy(SharedPreferences p,String key) {
        try{return new HashSet<>(p.getStringSet(key,Collections.emptySet()));}
        catch(ClassCastException e){return new HashSet<>();}
    }
    static boolean precise(Context c) {
        return Build.VERSION.SDK_INT<31 || c.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }
    static boolean allowed(Context c) {
        NotificationManager n=c.getSystemService(NotificationManager.class);
        NotificationChannel ch=n.getNotificationChannel(CHANNEL);
        return n.areNotificationsEnabled() && (ch==null || ch.getImportance()>0);
    }
    public void onReceive(Context c,Intent intent) {
        String key=intent.getStringExtra("hide");
        if(key!=null) {
            synchronized(Wake.class) {
                Set<String> sent=copy(prefs(c),"sent");
                sent.add("hide:"+key);
                if(key.equals(Island.current))Island.stop(c);
                prefs(c).edit().putStringSet("sent",sent).apply();
                c.getSystemService(NotificationManager.class).cancel(key,2);
            }
        }
        Sync.schedule(c);
        refresh(c);
        if(Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            JobScheduler scheduler=c.getSystemService(JobScheduler.class);
            scheduler.schedule(new JobInfo.Builder(78,new ComponentName(c,Sync.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build());
        }
    }

    static void alarm(Context c,long when) {
        AlarmManager a=c.getSystemService(AlarmManager.class);
        PendingIntent pi=getBroadcast(c,0,new Intent(c,Wake.class).setAction("tick"),FLAGS);
        if(when==Long.MAX_VALUE) {a.cancel(pi);return;}
        if(precise(c)) {
            try {a.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,pi);return;}
            catch(SecurityException ignored) {}
        }
        a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,pi);
    }

    static String time(Round r) {return CLOCK.format(r.local(ZoneId.systemDefault()));}
    static String message(Round r){return "Начало в "+time(r);}
    static String registrationCaption(Context c,Round r) {
        Registration.State state=Registration.state(prefs(c),r,System.currentTimeMillis());
        if(Account.joined(prefs(c),r.id))return "Открыть тур";
        return state==Registration.State.OPEN?"Регистрация":state==Registration.State.UNKNOWN?"Проверить на сайте":"Открыть тур";
    }
    // A registration action may change between ordinary reminder/countdown alarms.
    // Wake once at the cached boundary, not repeatedly for an expired/unknown status.
    static long registrationNext(SharedPreferences p,List<Round> rounds,Set<String> skip,long now) {
        long fetched;
        try{fetched=p.getLong("regAt",0);}catch(ClassCastException e){return Long.MAX_VALUE;}
        if(fetched<=0 || fetched>now || now-fetched>Registration.TTL)return Long.MAX_VALUE;
        // Registration.state considers age == TTL fresh; the first stale instant is TTL + 1 ms.
        long expires=fetched<=Long.MAX_VALUE-Registration.TTL-1?fetched+Registration.TTL+1:Long.MAX_VALUE;
        long next=Long.MAX_VALUE;
        for(Round r:rounds) {
            if(r.start<=now || skip.contains(""+r.id) || Registration.state(p,r,now)==Registration.State.UNKNOWN)continue;
            long until=Registration.until(p,r);
            if(until>now && until<r.start)next=Math.min(next,until);
            if(expires>now && expires<r.start)next=Math.min(next,expires);
        }
        return next;
    }
    static String notificationTitle(Round r) {
        return r.name.codePointCount(0,r.name.length())>180?r.name.substring(0,r.name.offsetByCodePoints(0,179))+"…":r.name;
    }
    static SortedSet<Integer> safeIntervals(SharedPreferences p) {
        try{return intervals(p.getString("minutes","30, 10"));}
        catch(IllegalArgumentException|ClassCastException e){return intervals("30, 10");}
    }
    static int safeMorning(SharedPreferences p) {
        try{int n=p.getInt("morning",600);return n>=0&&n<1440?n:600;}
        catch(ClassCastException e){return 600;}
    }
    static Intent link(String path) {
        Intent view=new Intent(Intent.ACTION_VIEW,Uri.parse("https://codeforces.com/"+path));
        Bundle tab=new Bundle();
        tab.putBinder("android.support.customtabs.extra.SESSION",null);
        view.putExtras(tab);
        return view;
    }
    static PendingIntent main(Context c) {
        return getActivity(c,0,new Intent(c,Main.class).setAction("rounds"),FLAGS);
    }
    static Notification.Builder base(Context c,String channel,String title,String body) {
        return new Notification.Builder(c,channel).setSmallIcon(R.drawable.timer).setColor(palette(c).accent)
            .setContentTitle(title).setContentText(body)
            .setContentIntent(main(c)).setCategory(Notification.CATEGORY_REMINDER)
            .setVisibility(Notification.VISIBILITY_PUBLIC).setAutoCancel(true);
    }
    static void testBanner(Context c){
        NotificationManager n=c.getSystemService(NotificationManager.class);
        String heading="Начало в "+CLOCK.format(LocalTime.now().plusMinutes(10));
        n.notify("preview",4,base(c,CHANNEL,TEST_ROUND,heading)
            .setTimeoutAfter(15000).build());
    }
    static Notification note(Context c,Round r,boolean timer,boolean silent,boolean test) {
        String msg=message(r);
        Notification.Builder b=base(c,silent?TIMER:CHANNEL,test?TEST_ROUND:notificationTitle(r),msg)
            .setTimeoutAfter(Math.max(1,r.start-System.currentTimeMillis()));
        if(!test) {
            b.getExtras().putInt("carbon.actionVersion",1);
            String caption=registrationCaption(c,r);
            boolean available=!"Открыть тур".equals(caption);
            Intent registration=Portal.intent(c,r.id).putExtra("fromNotification",true);
            PendingIntent reg=getActivity(c,r.id,available?registration:link("contest/"+r.id),FLAGS);
            b.setContentIntent(getActivity(c,r.id,link("contest/"+r.id),FLAGS))
             .addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null,caption,reg).build());
        }
        if(timer) {
            b.setOnlyAlertOnce(true);
            b.setWhen(r.start).setShowWhen(true).setUsesChronometer(true)
             .setChronometerCountDown(true).setOngoing(true).setAutoCancel(false);
            if(Build.VERSION.SDK_INT>=36) b.getExtras().putBoolean("android.requestPromotedOngoing",true);
            Intent hide=new Intent(c,Wake.class).setAction("hide").setData(Uri.parse("carbon:"+r.key()))
                .putExtra("hide",r.key());
            PendingIntent dismiss=getBroadcast(c,r.id,hide,FLAGS);
            b.setDeleteIntent(dismiss).addAction(new Notification.Action.Builder(
                (android.graphics.drawable.Icon)null,"Скрыть",dismiss).build());
        } else b.setStyle(new Notification.BigTextStyle().bigText(msg));
        return b.build();
    }
    static void test(Context c) {
        Round sample=new Round(-1,TEST_ROUND,System.currentTimeMillis()+90000,90);
        NotificationManager n=c.getSystemService(NotificationManager.class);
        for(StatusBarNotification old:n.getActiveNotifications())
            if(old.getId()==2 && old.getTag()!=null && old.getTag().startsWith("-1@")) n.cancel(old.getTag(),2);
        n.notify(sample.key(),2,note(c,sample,true,false,true));
        Island.start(c,sample,true);
    }

    // Update an existing, still valid notification in place when its
    // displayed metadata changes. Preserve channel/actions/chronometer.
    static void refreshText(Context c,NotificationManager n,StatusBarNotification old,Round r,long now) {
        if(r==null || r.start<=now)return;
        Notification existing=old.getNotification();
        String text=message(r);
        String title=notificationTitle(r);
        boolean titleSame=android.text.TextUtils.equals(title,existing.extras.getCharSequence(Notification.EXTRA_TITLE));
        boolean textSame=android.text.TextUtils.equals(text,existing.extras.getCharSequence(Notification.EXTRA_TEXT));
        boolean actionSame=existing.extras.getInt("carbon.actionVersion")==1 && existing.actions!=null && existing.actions.length>0 &&
            android.text.TextUtils.equals(existing.actions[0].title,registrationCaption(c,r));
        boolean colorSame=existing.color==palette(c).accent;
        if(titleSame && textSame && actionSame && colorSame)return;
        try {
            Notification source=actionSame?existing:note(c,r,old.getId()==2,TIMER.equals(existing.getChannelId()),false);
            Notification.Builder builder=Notification.Builder.recoverBuilder(c,source)
                .setContentTitle(title).setContentText(text).setColor(palette(c).accent).setOnlyAlertOnce(true)
                .setTimeoutAfter(Math.max(1,r.start-now));
            if(old.getId()==1)builder.setStyle(new Notification.BigTextStyle().bigText(text));
            n.notify(old.getTag(),old.getId(),builder.build());
        }catch(RuntimeException unavailable){
            android.util.Log.w("CarbonRounds","Could not refresh notification text",unavailable);
        }
    }

    static synchronized void refresh(Context c) {
        NotificationManager n=c.getSystemService(NotificationManager.class);
        n.createNotificationChannel(new NotificationChannel(CHANNEL,"Туры и сводка",NotificationManager.IMPORTANCE_HIGH));
        n.createNotificationChannel(new NotificationChannel(TIMER,"Тихий отсчёт",NotificationManager.IMPORTANCE_LOW));
        SharedPreferences p=prefs(c);
        boolean enabled=p.getBoolean("enabled",true);
        Set<String> sent=copy(p,"sent"), skip=copy(p,"skip");
        long now=System.currentTimeMillis();
        ZoneId zone=ZoneId.systemDefault();
        if(!enabled) {alarm(c,Long.MAX_VALUE);Island.stop(c);n.cancelAll();return;}
        if(!allowed(c)){Island.stop(c);}
        List<Round> rounds;
        try{rounds=Sync.cachedChecked(c);}
        catch(org.json.JSONException e){
            p.edit().putBoolean("offline",true).apply();
            return; // A damaged cache is not proof that all contests were cancelled.
        }
        Plan plan=new Plan(rounds,skip,sent,safeIntervals(p),safeMorning(p),zone,now,true);
        alarm(c,Math.min(plan.next,allowed(c)?registrationNext(p,rounds,skip,now):Long.MAX_VALUE));
        if(!allowed(c)){Island.stop(c);return;}
        Set<String> live=new HashSet<>(), shown=new HashSet<>();
        Map<String,Round> roundsByKey=new HashMap<>();
        for(Round r:rounds)roundsByKey.put(r.key(),r);
        for(Round r:plan.live) live.add(r.key());
        String running=Island.current;
        if(running!=null && !running.startsWith("-1@") && !live.contains(running))Island.stop(c);
        boolean digestVisible=false;
        for(StatusBarNotification old:n.getActiveNotifications()) {
            String tag=old.getTag();
            if(old.getId()==2 && tag!=null && !tag.startsWith("-1@")) {
                if(!live.contains(tag)) n.cancel(tag,2);
                else {
                    shown.add(tag);
                    refreshText(c,n,old,roundsByKey.get(tag),now);
                }
            }
            if(old.getId()==1) {
                if(!plan.valid.contains(tag))n.cancel(tag,1);
                else refreshText(c,n,old,roundsByKey.get(tag.substring(0,tag.lastIndexOf('/'))),now);
            }
            if(old.getId()==3) {
                if(!plan.day.equals(tag) || plan.today.isEmpty()) n.cancel(tag,3);
                else digestVisible=true;
            }
        }
        // A theme/accent change updates existing, still valid notifications silently.
        int wantedColor=palette(c).accent;
        for(StatusBarNotification posted:n.getActiveNotifications()) {
            String tag=posted.getTag();
            int id=posted.getId();
            boolean current=id==1 && plan.valid.contains(tag) ||
                id==2 && tag!=null && (live.contains(tag)||tag.startsWith("-1@")) ||
                id==3 && plan.day.equals(tag) && !plan.today.isEmpty() ||
                id==4 && "preview".equals(tag);
            if(current && posted.getNotification().color!=wantedColor) {
                try {
                    n.notify(tag,id,Notification.Builder.recoverBuilder(c,posted.getNotification())
                        .setColor(wantedColor).setOnlyAlertOnce(true).build());
                } catch(RuntimeException ignored) {
                    // A removed/expired platform notification must never block alarms.
                }
            }
        }
        if(plan.digest || digestVisible) {
            StringJoiner lines=new StringJoiner("\n");
            int shownCount=Math.min(5,plan.today.size());
            for(int i=0;i<shownCount;i++) {
                Round r=plan.today.get(i);lines.add(time(r)+"  "+notificationTitle(r));
            }
            if(plan.today.size()>shownCount)lines.add("Ещё "+(plan.today.size()-shownCount));
            String body=lines.toString();
            if(plan.digest || !body.equals(p.getString("summary",""))) {
                n.notify(plan.day,3,base(c,CHANNEL,"Сегодня на Codeforces",body)
                    .setStyle(new Notification.BigTextStyle().bigText(body)).setOnlyAlertOnce(true)
                    .setTimeoutAfter(plan.today.get(plan.today.size()-1).start-now).build());
                p.edit().putString("summary",body).apply();
                sent.add(plan.day);
            }
        }
        Set<String> alertedByTimer=new HashSet<>();
        for(Round r:plan.live) {
            boolean alert=Integer.valueOf(30).equals(plan.due.get(r));
            if(r.key().equals(Island.current)){Island.describe(r);continue;}
            if(shown.contains(r.key()))continue;
            // Keep a standard countdown until the vendor service enters foreground.
            boolean vendor=r==plan.live.get(0) && Island.current==null && Island.supported();
            n.notify(r.key(),2,note(c,r,true,vendor||!alert,false));
            if(vendor)Island.start(c,r,true);
            else if(alert)alertedByTimer.add(r.key());
        }
        for(Map.Entry<Round,Integer> item:plan.due.entrySet()) {
            Round r=item.getKey();
            String key=r.key()+"/"+item.getValue();
            if(item.getValue()!=30 || !alertedByTimer.contains(r.key()))
                n.notify(key,1,note(c,r,false,false,false));
            sent.add(key);
        }
        // Preserve occurrence markers while the last authoritative schedule still contains them.
        // A temporary wall-clock jump past start is not a cancellation or a rescheduled round.
        Set<String> known=new HashSet<>();
        for(Round r:rounds) known.add(r.key());
        sent.removeIf(s->{
            if(s.startsWith("day:")) return s.compareTo("day:"+LocalDate.now(zone).minusDays(7))<0;
            if(s.startsWith("hide:")) return !known.contains(s.substring(5));
            return !known.contains(s.split("/",2)[0]);
        });
        p.edit().putStringSet("sent",sent).apply();
    }
}
