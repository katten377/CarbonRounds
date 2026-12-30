package app.carbon.rounds;

import android.app.job.*;
import android.content.*;
import android.os.*;
import java.util.*;
import java.util.concurrent.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

public class Sync extends JobService {
    private static final ExecutorService io=Executors.newSingleThreadExecutor();
    private static final Handler ui=new Handler(Looper.getMainLooper());
    static final String URL="https://codeforces.com/api/contest.list?gym=false";
    static final int MAX_RESPONSE=32*1024*1024;
    private final Map<Integer,Request> jobs=new HashMap<>();

    static final class Request {
        private volatile boolean cancelled;
        private HttpURLConnection connection;
        private Future<?> future;
        boolean cancelled(){return cancelled;}
        synchronized boolean attach(HttpURLConnection c){
            if(cancelled)return false;
            connection=c;return true;
        }
        synchronized void detach(HttpURLConnection c){if(connection==c)connection=null;}
        synchronized void setFuture(Future<?> f){
            future=f;if(cancelled)f.cancel(true);
        }
        void cancel(){
            HttpURLConnection c;Future<?> f;
            synchronized(this){cancelled=true;c=connection;f=future;}
            if(c!=null)c.disconnect();
            if(f!=null)f.cancel(true);
            Account.cancel(this);
        }
    }

    static void schedule(Context c) {
        JobScheduler js=c.getSystemService(JobScheduler.class);
        if(js.getPendingJob(77)==null)
            js.schedule(new JobInfo.Builder(77,new ComponentName(c,Sync.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true)
                .setPeriodic(30*60_000L).build());
    }

    private static long integer(JSONObject row,String field) throws JSONException {
        Object value=row.get(field);
        if(!(value instanceof Integer || value instanceof Long))throw new JSONException("Invalid integer: "+field);
        return ((Number)value).longValue();
    }
    static List<Plan.Round> parse(JSONArray data) throws JSONException {
        Map<Integer,Plan.Round> seen=new HashMap<>();
        Map<Integer,String> phases=new HashMap<>();
        for(int i=0;i<data.length();i++) {
            JSONObject o=data.getJSONObject(i);
            Object rawPhase=o.get("phase");
            if(!(rawPhase instanceof String))throw new JSONException("Invalid phase");
            String phase=(String)rawPhase;
            // History may omit metadata, but a valid contest ID cannot be in
            // two different phases in the same response.
            if(o.has("id")){
                long n=integer(o,"id");
                if(n<=0 || n>Integer.MAX_VALUE)throw new JSONException("Invalid contest ID");
                String previous=phases.putIfAbsent((int)n,phase);
                if(previous!=null && !previous.equals(phase))throw new JSONException("Conflicting contest phase "+n);
            }
            switch(phase) {
                case "CODING": case "PENDING_SYSTEM_TEST": case "SYSTEM_TEST": case "FINISHED": continue;
                case "BEFORE": break;
                default: throw new JSONException("Unknown contest phase");
            }
            long rawId=integer(o,"id"), rawDuration=integer(o,"durationSeconds");
            if(rawId<=0||rawId>Integer.MAX_VALUE||rawDuration<=0||rawDuration>Integer.MAX_VALUE)
                throw new JSONException("Invalid contest integer");
            int id=(int)rawId, duration=(int)rawDuration;
            Object rawName=o.get("name");
            if(!(rawName instanceof String))throw new JSONException("Invalid name");
            String name=(String)rawName;
            if(duration<=0 || name.trim().isEmpty() || name.length()>1024 || id<=0)
                throw new JSONException("Incomplete contest");
            long start=0;
            if(o.has("startTimeSeconds")) {
                start=integer(o,"startTimeSeconds");
                if(start<=0 || start>253402300799L) throw new JSONException("Invalid contest start");
            }
            Plan.Round round=new Plan.Round(id,name,start*1000L,duration);
            Plan.Round prior=seen.putIfAbsent(id,round);
            if(prior!=null && (prior.start!=round.start || prior.seconds!=round.seconds || !prior.name.equals(round.name)))
                throw new JSONException("Conflicting contest "+id);
        }
        List<Plan.Round> list=new ArrayList<>();
        for(Plan.Round r:seen.values())if(r.start>0)list.add(r);
        list.sort(Comparator.comparingLong((Plan.Round r)->r.start).thenComparingInt(r->r.id));
        return list;
    }

    static List<Plan.Round> cachedChecked(Context c) throws JSONException {
        try{return parse(new JSONArray(Wake.prefs(c).getString("list","[]")));}
        catch(ClassCastException e){throw new JSONException("Invalid saved schedule");}
    }
    static List<Plan.Round> cached(Context c) {
        try{return cachedChecked(c);}
        catch(JSONException e){
            Wake.prefs(c).edit().putBoolean("offline",true).apply();
            return Collections.emptyList();
        }
    }

    static String readText(InputStream stream,int maxBytes) throws IOException {
        try(InputStream in=stream;ByteArrayOutputStream text=new ByteArrayOutputStream()) {
            byte[] b=new byte[8192];
            for(int n;(n=in.read(b))!=-1;) {
                if(n>maxBytes-text.size()) throw new IOException("Response too large");
                text.write(b,0,n);
            }
            return StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(text.toByteArray())).toString();
        }
    }

    static JSONArray read(InputStream stream) throws Exception {
        JSONObject reply=new JSONObject(readText(stream,MAX_RESPONSE));
        if(!"OK".equals(reply.getString("status"))) throw new IOException("Codeforces API");
        JSONArray all=reply.getJSONArray("result"), keep=new JSONArray();
        if(all.length()==0) throw new IOException("Missing history");
        parse(all);
        Set<Integer> ids=new HashSet<>();
        for(int i=0;i<all.length();i++) {
            JSONObject item=all.getJSONObject(i);
            if(!"BEFORE".equals(item.getString("phase")) || !ids.add(item.getInt("id")))continue;
            JSONObject row=new JSONObject().put("phase","BEFORE").put("id",item.getInt("id"))
                .put("name",item.getString("name")).put("durationSeconds",item.getInt("durationSeconds"));
            if(item.has("startTimeSeconds"))row.put("startTimeSeconds",item.getLong("startTimeSeconds"));
            keep.put(row);
        }
        return keep;
    }

    static void checkHTTP(HttpURLConnection conn) throws IOException {
        int status=conn.getResponseCode();
        if(status!=HttpURLConnection.HTTP_OK)throw new IOException("HTTP "+status);
    }
    @SuppressWarnings("unchecked")
    private static void restore(SharedPreferences.Editor editor,String key,Object value){
        if(value instanceof String)editor.putString(key,(String)value);
        else if(value instanceof Long)editor.putLong(key,(Long)value);
        else if(value instanceof Integer)editor.putInt(key,(Integer)value);
        else if(value instanceof Boolean)editor.putBoolean(key,(Boolean)value);
        else if(value instanceof Float)editor.putFloat(key,(Float)value);
        else if(value instanceof Set)editor.putStringSet(key,(Set<String>)value);
        else editor.remove(key);
    }
    static void saveSchedule(SharedPreferences p,String rows,long now) throws IOException {
        synchronized(Wake.class){
            Map<String,?> previous=p.getAll();
            if(p.edit().putString("list",rows).putLong("updated",now).putBoolean("offline",false).commit())return;
            // commit() updates the in-memory map before attempting the disk write.
            // Restore the previous snapshot before reminder reconciliation can read it.
            SharedPreferences.Editor rollback=p.edit().putBoolean("offline",true);
            restore(rollback,"list",previous.get("list"));
            restore(rollback,"updated",previous.get("updated"));
            rollback.commit();
            throw new IOException("Schedule save failed");
        }
    }
    static void load(Context context,Runnable done){load(context,new Request(),done);}
    private static void load(Context context,Request request,Runnable done) {
        Context c=context.getApplicationContext();
        request.setFuture(io.submit(()->{
            SharedPreferences p=Wake.prefs(c);
            HttpURLConnection conn=null;
            try {
                if(request.cancelled())return;
                long last=p.getLong("attempt",0), now=System.currentTimeMillis();
                if(now>=last && now-last<2500)return;
                JSONArray rows;
                try(ApiRate.Lease lease=ApiRate.acquire(c,true,request::cancelled)){
                    // A busy gate or a server cooldown does not invalidate
                    // the existing contest cache or mark it offline.
                    if(lease==null||request.cancelled())return;
                    p.edit().putLong("attempt",System.currentTimeMillis()).apply();
                    try {
                        conn=ApiRate.open(URL,12000,18000);
                        if(!request.attach(conn)||request.cancelled())return;
                        ApiRate.checkHTTP(conn,lease);
                        rows=read(conn.getInputStream());
                    }catch(Exception unavailable){
                        if(!request.cancelled())lease.failed(unavailable);
                        throw unavailable;
                    }finally{
                        if(conn!=null){request.detach(conn);conn.disconnect();conn=null;}
                    }
                }
                synchronized(request) {
                    if(request.cancelled())return;
                    saveSchedule(p,rows.toString(),System.currentTimeMillis());
                }
                // The cache and its alarms must move forward together even if the
                // subsequent registration request is canceled or fails.
                try{Wake.refresh(c);}catch(RuntimeException e){android.util.Log.w("CarbonRounds","Reminder refresh failed",e);}
                if(!request.cancelled()) {
                    try {Registration.update(p,parse(rows),request);}
                    catch(Exception unavailable) {
                        if(!request.cancelled())android.util.Log.i("CarbonRounds","Registration status unavailable");
                    }
                }
            } catch(Exception e) {
                if(!request.cancelled()) {
                    android.util.Log.w("CarbonRounds","Schedule unavailable",e);
                    p.edit().putBoolean("offline",true).apply();
                }
            } finally {
                if(conn!=null){request.detach(conn);conn.disconnect();}
                if(!request.cancelled()){
                    try{Wake.refresh(c);}
                    catch(RuntimeException e){android.util.Log.w("CarbonRounds","Reminder refresh failed",e);}
                    finally{
                        if(!request.cancelled()){
                            if(Account.linked(p))Account.sync(c,false,request,done);else done.run();
                        }
                    }
                }
            }
        }));
    }
    public boolean onStartJob(JobParameters params) {
        Request request=new Request();
        Request previous=jobs.put(params.getJobId(),request);
        if(previous!=null)previous.cancel();
        load(this,request,()->ui.post(()->{
            if(jobs.get(params.getJobId())!=request||request.cancelled())return;
            jobs.remove(params.getJobId());
            boolean retry=true;
            try{retry=Wake.prefs(this).getBoolean("offline",false);}catch(ClassCastException ignored){}
            jobFinished(params,retry);
        }));
        return true;
    }
    public boolean onStopJob(JobParameters params) {
        Request request=jobs.remove(params.getJobId());
        if(request!=null)request.cancel();
        return true;
    }
    @Override public void onDestroy(){
        for(Request request:jobs.values())request.cancel();
        jobs.clear();super.onDestroy();
    }
}
