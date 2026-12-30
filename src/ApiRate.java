package app.carbon.rounds;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import java.io.IOException;
import java.net.CookieHandler;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Locale;
import java.util.TimeZone;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/** One process-wide gate for all official Codeforces API requests. */
final class ApiRate {
    static final long INTERVAL=2010L, BACKOFF=30000L;
    static final String STORE="carbon-api-rate", AT="at", WAIT="wait";
    private static final Gate process=new Gate(SystemClock::elapsedRealtime,System::currentTimeMillis);
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences(STORE,Context.MODE_PRIVATE);}
    static Lease acquire(Context c,boolean wait,BooleanSupplier cancelled)throws IOException,InterruptedException {
        return process.acquire(prefs(c),wait,cancelled);
    }
    static long retryIn(){return process.retryIn();}
    private static long plus(long a,long b){return b>Long.MAX_VALUE-a?Long.MAX_VALUE:a+b;}

    static final class Gate {
        final LongSupplier mono,wall;
        private boolean initialized,busy;
        private int waiters;
        private long next=Long.MIN_VALUE;
        Gate(LongSupplier mono,LongSupplier wall){this.mono=mono;this.wall=wall;}
        private void init(SharedPreferences p)throws IOException {
            if(initialized)return;
            if(p.contains(AT)||p.contains(WAIT)){
                final long at,wait;
                try{at=p.getLong(AT,0);wait=p.getLong(WAIT,0);}
                catch(ClassCastException bad){throw new IOException("Invalid API rate marker");}
                if(at<=0||wait<INTERVAL)throw new IOException("Invalid API rate marker");
                long now=wall.getAsLong(),age=now>=at?now-at:-1;
                // A restart always waits a full interval even if the wall
                // clock jumped forward. A rollback keeps the whole backoff.
                next=plus(mono.getAsLong(),Math.max(INTERVAL,age<0?wait:wait-age));
            }
            initialized=true;
        }
        private long remaining(){long now=mono.getAsLong();return next<=now?0:next-now;}
        synchronized long retryIn(){return Math.max(remaining(),busy||waiters>0?250:0);}
        synchronized Lease acquire(SharedPreferences p,boolean wait,BooleanSupplier cancelled)throws IOException,InterruptedException {
            init(p);
            if(!wait&&(busy||waiters>0||remaining()>0))return null;
            if(wait)waiters++;
            long deadline=plus(mono.getAsLong(),10000);
            try {
                while(busy||remaining()>0){
                    if(!wait||cancelled.getAsBoolean()||mono.getAsLong()>=deadline)return null;
                    // A long Retry-After is a skip, not a blocked JobService.
                    if(remaining()>deadline-mono.getAsLong())return null;
                    this.wait(Math.max(1,Math.min(250,deadline-mono.getAsLong())));
                }
                if(cancelled.getAsBoolean())return null;
                // Persist before the request can send a byte. A failed disk
                // write is a fail-closed skip, not a rate-limit bypass.
                if(!p.edit().putLong(AT,wall.getAsLong()).putLong(WAIT,INTERVAL).commit())
                    throw new IOException("API rate marker unavailable");
                if(cancelled.getAsBoolean())return null;
                busy=true;
                return new Lease(this,p);
            } finally {if(wait){waiters--;notifyAll();}}
        }
        synchronized void headers(){next=Math.max(next,plus(mono.getAsLong(),INTERVAL));}
        synchronized void failed(SharedPreferences p,Exception error){
            long retry=error instanceof HttpFailure?((HttpFailure)error).retry:0;
            long delay=Math.max(BACKOFF,retry);
            next=Math.max(next,plus(mono.getAsLong(),delay));
            // Even if persistence now fails, the in-memory cooldown remains
            // and the previous preflight marker still guards process restart.
            p.edit().putLong(AT,wall.getAsLong()).putLong(WAIT,delay).commit();
        }
        synchronized void release(boolean headers){
            if(!headers)next=Math.max(next,plus(mono.getAsLong(),INTERVAL));
            busy=false;notifyAll();
        }
    }
    static final class Lease implements AutoCloseable {
        final Gate gate;final SharedPreferences prefs;
        private boolean heads,closed;
        Lease(Gate gate,SharedPreferences prefs){this.gate=gate;this.prefs=prefs;}
        void headers(){if(!closed){heads=true;gate.headers();}}
        void failed(Exception e){if(!closed)gate.failed(prefs,e);}
        @Override public void close(){if(!closed){closed=true;gate.release(heads);}}
    }
    static final class HttpFailure extends IOException {
        final long retry;
        HttpFailure(int status,long retry){super("HTTP "+status);this.retry=retry;}
    }
    static long retryAfter(String value,long now){
        if(value==null)return 0;
        value=value.trim();
        if(value.matches("\\d+")){
            try{return Math.multiplyExact(Long.parseLong(value),1000L);}
            catch(ArithmeticException|NumberFormatException large){return Long.MAX_VALUE;}
        }
        try{
            SimpleDateFormat date=new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz",Locale.US);
            date.setTimeZone(TimeZone.getTimeZone("GMT"));date.setLenient(false);
            return Math.max(0,date.parse(value).getTime()-now);
        }catch(Exception invalid){return 0;}
    }
    static HttpURLConnection open(String url,int connect,int read)throws IOException {
        // WebView cookies are separate. Refuse rather than borrow any Java
        // global cookie handler a future dependency might install.
        if(CookieHandler.getDefault()!=null)throw new IOException("Unexpected cookie handler");
        URL target=new URL(url);
        if(!"https".equals(target.getProtocol())||!"codeforces.com".equals(target.getHost())||target.getUserInfo()!=null||
            !("/api/contest.list".equals(target.getPath())||"/api/user.status".equals(target.getPath())))
            throw new IOException("Unexpected API endpoint");
        HttpURLConnection conn=(HttpURLConnection)target.openConnection();
        conn.setInstanceFollowRedirects(false);conn.setConnectTimeout(connect);conn.setReadTimeout(read);
        conn.setUseCaches(false);conn.setRequestProperty("Cache-Control","no-cache");
        conn.setRequestProperty("User-Agent","CarbonRounds/1.0.3 Android");
        return conn;
    }
    static void checkHTTP(HttpURLConnection conn,Lease lease)throws IOException {
        int status=conn.getResponseCode();
        // The actual request has already started. This conservative stamp
        // cannot permit the next request <2010 ms after the previous start.
        lease.headers();
        if(status!=HttpURLConnection.HTTP_OK)throw new HttpFailure(status,
            status==429||status==503?retryAfter(conn.getHeaderField("Retry-After"),System.currentTimeMillis()):0);
    }
}
