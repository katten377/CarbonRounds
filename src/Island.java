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

    static boolean supported(){
        return Build.VERSION.SDK_INT>=36 && ("xiaomi".equalsIgnoreCase(Build.MANUFACTURER)
                || "poco".equalsIgnoreCase(Build.BRAND) || "redmi".equalsIgnoreCase(Build.BRAND));
    }
    static synchronized boolean start(Context c,Round r,boolean silent) {
        if(!supported())return false;
        if(current!=null && (!current.startsWith("-1@") || r.id>=0))return false;
        Intent intent=new Intent(c,Island.class).putExtra("id",r.id).putExtra("name",r.name)
            .putExtra("end",r.start).putExtra("silent",silent);
        String previous=current;Round previousDescription=description;
        current=r.key();description=r;
        try {
            if(c.startForegroundService(intent)!=null)return true;
        } catch(IllegalStateException|SecurityException denied) {}
        if(r.key().equals(current)){current=previous;description=previousDescription;}
        return false;
    }
    static synchronized void stop(Context c) {
        if(current!=null) {
            current=null;description=null;
            c.stopService(new Intent(c,Island.class));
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
    private final Runnable tick=new Runnable() {
        public void run() {
            long left=round.start-System.currentTimeMillis();
            if(left<=0 || left>1800000 || !round.key().equals(current) || !Wake.allowed(Island.this)){
                stopSelf();return;
            }
            boolean on=getSystemService(PowerManager.class).isInteractive();
            if(on)getSystemService(NotificationManager.class).notify(ID,display(left));
            handler.postDelayed(this,Math.min(left,on?(left-1)%1000+1:3000));
        }
    };
    public int onStartCommand(Intent intent,int flags,int startId) {
        handler.removeCallbacks(tick);
        if(intent==null){stopSelf(startId);return START_NOT_STICKY;}
        round=new Round(intent.getIntExtra("id",-1),intent.getStringExtra("name"),intent.getLongExtra("end",0),0);
        test=round.id<0;
        template=Wake.note(this,round,true,intent.getBooleanExtra("silent",false),test);
        long left=round.start-System.currentTimeMillis();
        if(!round.key().equals(current) || left<=0){stopSelf(startId);return START_NOT_STICKY;}
        try{
            startForeground(ID,display(left));
            getSystemService(NotificationManager.class).cancel(round.key(),2);
            handler.postDelayed(tick,(left-1)%1000+1);
        }catch(RuntimeException denied){
            android.util.Log.w("CarbonRounds","Vendor timer unavailable",denied);
            stopSelf(startId);
        }
        return START_NOT_STICKY;
    }
    public void onDestroy() {
        handler.removeCallbacks(tick);
        synchronized(Island.class){
            if(round!=null && round.key().equals(current)){
                current=null;description=null;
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
            }
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
    public IBinder onBind(Intent intent){return null;}
}
