package app.carbon.rounds;

import android.app.job.*;
import android.content.*;
import java.util.*;
import java.util.concurrent.*;
import java.io.*;
import java.net.*;
import org.json.*;

public class Sync extends JobService {
    private static final ExecutorService io=Executors.newSingleThreadExecutor();
    static final String URL="https://codeforces.com/api/contest.list?gym=false";

    static void schedule(Context c) {
        JobScheduler js=c.getSystemService(JobScheduler.class);
        if(js.getPendingJob(77)==null)
            js.schedule(new JobInfo.Builder(77,new ComponentName(c,Sync.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true)
                .setPeriodic(30*60_000L).build());
    }

    static List<Plan.Round> parse(JSONArray data) throws JSONException {
        List<Plan.Round> list=new ArrayList<>();
        Set<Integer> ids=new HashSet<>();
        for(int i=0;i<data.length();i++) {
            JSONObject o=data.getJSONObject(i);
            if(!"BEFORE".equals(o.getString("phase"))) continue;
            int id=o.getInt("id"), duration=o.getInt("durationSeconds");
            String name=o.getString("name");
            if(duration<=0 || name.trim().isEmpty() || id<=0)
                throw new JSONException("Incomplete contest");
            // Codeforces Contest.startTimeSeconds is optional. An unscheduled
            // contest has no safe reminder time; do not throw away other rounds.
            if(!o.has("startTimeSeconds")) continue;
            long start=o.getLong("startTimeSeconds");
            if(start<=0 || start>Long.MAX_VALUE/1000L)
                throw new JSONException("Invalid contest start");
            if(ids.add(id)) list.add(new Plan.Round(id,name,start*1000L,duration));
        }
        list.sort(Comparator.comparingLong(r->r.start));
        return list;
    }

    static List<Plan.Round> cached(Context c) {
        try {return parse(new JSONArray(Wake.prefs(c).getString("list","[]")));}
        catch(JSONException e) {return Collections.emptyList();}
    }

    static JSONArray read(InputStream stream) throws Exception {
        StringBuilder text=new StringBuilder();
        try(Reader rd=new InputStreamReader(stream,"UTF-8")) {
            char[] b=new char[8192];
            for(int n;(n=rd.read(b))!=-1;) text.append(b,0,n);
        }
        JSONObject reply=new JSONObject(text.toString());
        if(!"OK".equals(reply.getString("status"))) throw new IOException("Codeforces API");
        JSONArray all=reply.getJSONArray("result"), keep=new JSONArray();
        if(all.length()==0) throw new IOException("Missing history");
        parse(all);
        for(int i=0;i<all.length();i++) {
            JSONObject item=all.getJSONObject(i);
            if("BEFORE".equals(item.getString("phase"))) keep.put(item);
        }
        return keep;
    }

    static void load(Context context,Runnable done) {
        Context c=context.getApplicationContext();
        io.execute(()->{
            SharedPreferences p=Wake.prefs(c);
            HttpURLConnection conn=null;
            try {
                long last=p.getLong("attempt",0), now=System.currentTimeMillis();
                if(now>=last && now-last<2500) return;
                p.edit().putLong("attempt",now).apply();
                conn=(HttpURLConnection)new URL(URL).openConnection();
                conn.setConnectTimeout(12000);
                conn.setReadTimeout(18000);
                conn.setRequestProperty("User-Agent","CarbonRounds/1.0.0 Android");
                JSONArray rows=read(conn.getInputStream());
                synchronized(Wake.class) {
                    p.edit().putString("list",rows.toString()).putLong("updated",System.currentTimeMillis())
                       .putBoolean("offline",false).commit();
                }
                Wake.refresh(c);
                try {Registration.update(p,parse(rows));}
                catch(Exception unavailable) {android.util.Log.i("CarbonRounds","Registration status unavailable");}
            } catch(Exception e) {
                android.util.Log.w("CarbonRounds","Schedule unavailable",e);
                p.edit().putBoolean("offline",true).apply();
            } finally {
                if(conn!=null) conn.disconnect();
                Wake.refresh(c);
                if(Account.linked(p))Account.sync(c,done);else done.run();
            }
        });
    }
    public boolean onStartJob(JobParameters params) {
        load(this,()->jobFinished(params,Wake.prefs(this).getBoolean("offline",false)));
        return true;
    }
    public boolean onStopJob(JobParameters params) {return true;}
}
