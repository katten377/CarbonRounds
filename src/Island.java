package app.carbon.rounds;

import android.app.*;
import android.content.*;
import android.os.*;
import java.util.Locale;
import static app.carbon.rounds.Plan.Round;

public final class Island extends Service {
    static volatile String current;
    // Latest metadata for the exact same contest occurrence. No extra timer.
    private static volatile Round description;
    // A requested start must reach startForeground even if the user cancels
    // before Android delivers onStartCommand. The token also rejects stale starts.
    private static long generation;
    private static int pendingStarts;
    static synchronized void describe(Round r){if(r.key().equals(current))description=r;}
    private static Round described(Round fallback){
        Round r=description;
        return r!=null && r.key().equals(fallback.key())?r:fallback;
    }
    static final int ID=40;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private Round round;
    private Notification template;
    private boolean test;
    private long roundGeneration;

    static boolean supported(){
        return Build.VERSION.SDK_INT>=36 && ("xiaomi".equalsIgnoreCase(Build.MANUFACTURER)
                || "poco".equalsIgnoreCase(Build.BRAND) || "redmi".equalsIgnoreCase(Build.BRAND));
    }
    static synchronized boolean start(Context c,Round r,boolean silent) {
        if(!supported())return false;
        if(current!=null && (!current.startsWith("-1@") || r.id>=0))return false;
        long previousGeneration=generation;
        long token=++generation;
        Intent intent=new Intent(c,Island.class).putExtra("id",r.id).putExtra("name",r.name)
            .putExtra("end",r.start).putExtra("silent",silent).putExtra("generation",token);
        String previous=current;Round previousDescription=description;
        current=r.key();description=r;
        pendingStarts++;
        try {
            if(c.startForegroundService(intent)!=null)return true;
        } catch(RuntimeException denied) {
            android.util.Log.w("CarbonRounds","Vendor start unavailable",denied);
        }
        pendingStarts--;
        if(r.key().equals(current)){current=previous;description=previousDescription;generation=previousGeneration;}
        return false;
    }
    static synchronized void stop(Context c) {
        if(current!=null) {
            current=null;description=null;
            if(pendingStarts==0)try{c.stopService(new Intent(c,Island.class));}
            catch(RuntimeException denied){android.util.Log.w("CarbonRounds","Vendor stop unavailable",denied);}
        }
    }
    static String clock(long millis) {
        long seconds=Math.max(0,(millis+999)/1000);
        return String.format(Locale.ROOT,"%02d:%02d",seconds/60,seconds%60);
    }
    // SystemUI accepts only a String for the compact status chip.
    private static final int ZERO=chooseDigits();
    private static int chooseDigits(){
        android.graphics.Paint p=new android.graphics.Paint();
        p.setTextSize(32);
        for(int base:new int[]{0x1D7EC,0x1D7F6}){
            float width=0;
            for(int i=0;i<10;i++){
                String digit=new String(Character.toChars(base+i));
                if(!p.hasGlyph(digit))break;
                if(i==0)width=p.measureText(digit);
                if(Math.abs(p.measureText(digit)-width)>0.1f)break;
                if(i==9)return base;
            }
        }
        return 0xFF10;
    }
    static String chip(String value) {
        StringBuilder text=new StringBuilder(9);
        for(char c:value.toCharArray())text.appendCodePoint(c==':'?c:ZERO+c-'0');
        return text.toString();
    }
    private Notification display(long remaining) {
        String timer=chip(clock(remaining));
        Round visible=described(round);
        String title=timer+"  ·  "+(test?Wake.TEST_ROUND:Wake.notificationTitle(visible));
        if(!test && (template.actions==null||template.actions.length==0||
            !android.text.TextUtils.equals(template.actions[0].title,Wake.registrationCaption(this,visible))))
            template=Wake.note(this,visible,true,Wake.TIMER.equals(template.getChannelId()),false);
        return Notification.Builder.recoverBuilder(this,template.clone())
            .setShowWhen(false).setUsesChronometer(false).setChronometerCountDown(false)
            .setContentTitle(title).setContentText(Wake.message(visible))
            .setColor(Wake.palette(this).accent)
            .setShortCriticalText(timer)
            .setOnlyAlertOnce(true).build();
    }
    private Notification placeholder() {
        NotificationManager n=getSystemService(NotificationManager.class);
        if(n.getNotificationChannel(Wake.TIMER)==null)
            n.createNotificationChannel(new NotificationChannel(Wake.TIMER,"Тихий таймер",NotificationManager.IMPORTANCE_LOW));
        return new Notification.Builder(this,Wake.TIMER).setSmallIcon(R.drawable.timer)
            .setContentTitle("Carbon Rounds").setOngoing(true).setOnlyAlertOnce(true)
            .setGroup("carbonrounds.fgs").setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY).build();
    }
    private boolean wanted(long left) {
        synchronized(Island.class){
            return round!=null && roundGeneration==generation && round.key().equals(current)
                && left>0 && left<=1800000 && Wake.allowed(this) && Wake.prefs(this).getBoolean("enabled",true);
        }
    }
    private void stopWhenIdle(int startId) {
        synchronized(Island.class){
            if(pendingStarts==0){if(startId==0)stopSelf();else stopSelf(startId);}
        }
    }
    private final Runnable tick=new Runnable() {
        public void run() {
            try{
                long left=round.start-System.currentTimeMillis();
                if(!wanted(left)){stopWhenIdle(0);return;}
                boolean on=getSystemService(PowerManager.class).isInteractive();
                if(on)getSystemService(NotificationManager.class).notify(ID,display(left));
                handler.postDelayed(this,Math.min(left,on?(left-1)%1000+1:3000));
            }catch(RuntimeException denied){
                android.util.Log.w("CarbonRounds","Vendor timer update unavailable",denied);
                stopWhenIdle(0);
            }
        }
    };
    public int onStartCommand(Intent intent,int flags,int startId) {
        handler.removeCallbacks(tick);
        synchronized(Island.class){roundGeneration=intent==null?generation:intent.getLongExtra("generation",generation);}
        round=intent==null?null:new Round(intent.getIntExtra("id",-1),intent.getStringExtra("name"),intent.getLongExtra("end",0),0);
        test=round!=null && round.id<0;
        long left=round==null?0:round.start-System.currentTimeMillis();
        Notification foreground=null;
        boolean active=false;
        try{
            if(wanted(left)){
                template=Wake.note(this,round,true,intent.getBooleanExtra("silent",false),test);
                foreground=display(left);
            }
        }catch(RuntimeException denied){
            android.util.Log.w("CarbonRounds","Vendor timer unavailable",denied);
        }
        try{
            // Even a canceled/expired delivery owes Android a foreground promotion.
            synchronized(Island.class){
                if(foreground!=null && (roundGeneration!=generation || !round.key().equals(current)))foreground=null;
                startForeground(ID,foreground==null?placeholder():foreground);
                active=foreground!=null;
            }
        }catch(RuntimeException denied){
            android.util.Log.w("CarbonRounds","Vendor foreground unavailable",denied);
        }finally{
            synchronized(Island.class){if(intent!=null && intent.hasExtra("generation") && pendingStarts>0)pendingStarts--;}
        }
        try{
            synchronized(Island.class){
                left=round==null?0:round.start-System.currentTimeMillis();
                if(active && wanted(left)){
                    getSystemService(NotificationManager.class).cancel(round.key(),2);
                    handler.postDelayed(tick,(left-1)%1000+1);
                    return START_NOT_STICKY;
                }
            }
        }catch(RuntimeException denied){android.util.Log.w("CarbonRounds","Vendor timer unavailable",denied);}
        stopWhenIdle(startId);
        return START_NOT_STICKY;
    }
    public void onDestroy() {
        handler.removeCallbacks(tick);
        synchronized(Island.class){
            if(round!=null && roundGeneration==generation && round.key().equals(current)){
                current=null;description=null;
                try{
                    long left=round.start-System.currentTimeMillis();
                    if(left>0 && left<=1800000 && Wake.allowed(this) && Wake.prefs(this).getBoolean("enabled",true)
                        && !Wake.copy(Wake.prefs(this),"sent").contains("hide:"+round.key())
                        && !Wake.copy(Wake.prefs(this),"skip").contains(""+round.id)){
                        NotificationManager n=getSystemService(NotificationManager.class);
                        boolean shown=false;
                        for(android.service.notification.StatusBarNotification old:n.getActiveNotifications())
                            if(old.getId()==2 && round.key().equals(old.getTag()))shown=true;
                        if(!shown)n.notify(round.key(),2,Wake.note(this,round,true,true,test));
                    }
                }catch(RuntimeException denied){android.util.Log.w("CarbonRounds","Countdown fallback unavailable",denied);}
            }
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
    public IBinder onBind(Intent intent){return null;}
}
