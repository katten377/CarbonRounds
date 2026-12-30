package app.carbon.rounds;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import org.json.*;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URLEncoder;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;
import java.util.function.Consumer;

/** Read-only public API. Only a native validated probe may invoke it. */
final class SubmissionProgress {
    static final long LIFETIME=120000L, SAFE_ID=9007199254740991L;
    static final int MAX_BYTES=1024*1024;
    private static final ExecutorService io=Executors.newSingleThreadExecutor();
    private static final Handler ui=new Handler(Looper.getMainLooper());
    static final Set<String> FINAL=new HashSet<>(Arrays.asList("OK","FAILED","COMPILATION_ERROR","RUNTIME_ERROR","WRONG_ANSWER","PRESENTATION_ERROR","TIME_LIMIT_EXCEEDED","MEMORY_LIMIT_EXCEEDED","IDLENESS_LIMIT_EXCEEDED","SECURITY_VIOLATED","CRASHED","INPUT_PREPARATION_CRASHED","SKIPPED","REJECTED"));
    private static final Pattern CONTEST=Pattern.compile("^/contest/([1-9]\\d{0,15})/my(?:/page/[1-9]\\d*)?/?$");
    private static final Pattern OWN=Pattern.compile("^/submissions/([A-Za-z0-9._-]{1,24})(?:/page/[1-9]\\d*)?/?$");
    static String owner(String value){return value!=null&&value.matches("[A-Za-z0-9._-]{1,24}")?value.toLowerCase(Locale.ROOT):"";}
    private static Long id(String value){try{long n=Long.parseLong(value);return n>0&&n<=SAFE_ID?n:null;}catch(Exception invalid){return null;}}
    /** Null is ineligible; 0 means the user's general submission list. */
    static Long context(String url,String handle){
        if(!Account.trusted(url)||owner(handle).isEmpty())return null;
        try {
            Uri page=Uri.parse(url);
            for(String key:page.getQueryParameterNames()){
                String value=page.getQueryParameter(key);
                if(!("locale".equals(key)&&("en".equals(value)||"ru".equals(value))||
                     "mobile".equals(key)&&("false".equals(value)||"true".equals(value))))return null;
                if(page.getQueryParameters(key).size()!=1)return null;
            }
            String path=page.getEncodedPath();
            if(path==null)return null;
            Matcher contest=CONTEST.matcher(path);
            if(contest.matches())return id(contest.group(1));
            Matcher own=OWN.matcher(path);
            return own.matches()&&owner(own.group(1)).equals(owner(handle))?0L:null;
        }catch(RuntimeException invalid){return null;}
    }
    private static Long integer(JSONObject o,String key){
        Object n=o==null?null:o.opt(key);
        return n instanceof Integer||n instanceof Long?((Number)n).longValue():null;
    }
    private static boolean eq(Long value,long expected){return value!=null&&value==expected;}
    static final class Row {
        final long id,contest;final String index;
        Row(long id,long contest,String index){this.id=id;this.contest=contest;this.index=index;}
        JSONObject json()throws JSONException{return new JSONObject().put("id",id).put("contestId",contest).put("index",index);}
    }
    static final class Probe {
        final String handle;final long ticket;final List<Row> rows;
        Probe(String handle,long ticket,List<Row> rows){this.handle=handle;this.ticket=ticket;this.rows=Collections.unmodifiableList(rows);}
    }
    static Probe probe(String raw,String url,String linked){
        Long contest=context(url,linked);
        if(contest==null||raw==null||raw.length()>16000)return null;
        try {
            JSONObject data=new JSONObject(raw);
            Object rawHandle=data.opt("handle");
            String handle=rawHandle instanceof String?owner((String)rawHandle):"";
            if(data.length()!=3||!handle.equals(owner(linked)))return null;
            Long ticket=integer(data,"ticket");JSONArray rows=data.optJSONArray("rows");
            if(ticket==null||ticket<=0||ticket>SAFE_ID||rows==null||rows.length()==0||rows.length()>30)return null;
            List<Row> out=new ArrayList<>();Set<Long> seen=new HashSet<>();
            for(int i=0;i<rows.length();i++){
                JSONObject row=rows.getJSONObject(i);
                Long id=integer(row,"id"),c=integer(row,"contestId");Object idx=row.opt("index");
                if(row.length()!=3||id==null||id<=0||id>SAFE_ID||c==null||c<=0||c>SAFE_ID||contest!=0&&!contest.equals(c)||
                    !(idx instanceof String)||!((String)idx).matches("[A-Za-z0-9]{1,8}")||!seen.add(id))return null;
                out.add(new Row(id,c,(String)idx));
            }
            return new Probe(handle,ticket,out);
        }catch(JSONException invalid){return null;}
    }
    static JSONObject decode(JSONObject raw,Probe probe)throws IOException,JSONException {
        if(!"OK".equals(raw.optString("status")))throw new IOException("Codeforces API");
        JSONArray all=raw.optJSONArray("result");
        if(all==null||all.length()>30)throw new IOException("Invalid submission history");
        Map<Long,Row> wanted=new HashMap<>();for(Row row:probe.rows)wanted.put(row.id,row);
        Map<Long,JSONObject> found=new LinkedHashMap<>();Set<Long> present=new HashSet<>();
        for(int i=0;i<all.length();i++){
            JSONObject item=all.optJSONObject(i);Long id=integer(item,"id");Row row=id==null?null:wanted.get(id);
            if(row==null)continue;
            if(!present.add(id)){found.remove(id);continue;}
            JSONObject a=item.optJSONObject("author"),p=item.optJSONObject("problem");
            JSONArray members=a==null?null:a.optJSONArray("members");JSONObject member=members!=null&&members.length()==1?members.optJSONObject(0):null;
            if(!eq(integer(item,"contestId"),row.contest)||p==null||!eq(integer(p,"contestId"),row.contest)||
                !row.index.equals(p.opt("index"))||!"PROGRAMMING".equals(p.opt("type"))||a==null||
                a.has("contestId")&&!eq(integer(a,"contestId"),row.contest)||!"PRACTICE".equals(a.opt("participantType"))||
                !Boolean.FALSE.equals(a.opt("ghost"))||a.has("teamId")||member==null||!(member.opt("handle") instanceof String)||
                !probe.handle.equals(owner((String)member.opt("handle"))))continue;
            String verdict=item.optString("verdict"),testset=item.optString("testset");Long passed=integer(item,"passedTestCount"),created=integer(item,"creationTimeSeconds");
            if(!("TESTS".equals(testset)||"PRETESTS".equals(testset))||!("TESTING".equals(verdict)||FINAL.contains(verdict))||
                passed==null||passed<0||passed>100000||created==null||created<=0||created>253402300799L)continue;
            found.put(id,row.json().put("verdict",verdict).put("testset",testset).put("passed",passed).put("created",created*1000L));
        }
        JSONArray result=new JSONArray(),blocked=new JSONArray();
        for(Row row:probe.rows){JSONObject verified=found.get(row.id);if(verified!=null)result.put(verified);else if(present.contains(row.id))blocked.put(row.id);}
        return new JSONObject().put("status","ok").put("rows",result).put("blocked",blocked);
    }
    static String endpoint(Probe probe)throws IOException {
        return "https://codeforces.com/api/user.status?handle="+URLEncoder.encode(probe.handle,"UTF-8")+"&from=1&count=30";
    }
    private static JSONObject status(String code,long retry){
        try{return new JSONObject().put("status",code).put("retryIn",retry);}catch(JSONException impossible){throw new AssertionError(impossible);}
    }
    static final class Request {
        private volatile boolean cancelled;
        private HttpURLConnection conn;private Future<?> future;
        boolean cancelled(){return cancelled;}
        synchronized boolean attach(HttpURLConnection c){if(cancelled)return false;conn=c;return true;}
        synchronized void detach(HttpURLConnection c){if(conn==c)conn=null;}
        synchronized void future(Future<?> f){future=f;if(cancelled)f.cancel(true);}
        void cancel(){
            HttpURLConnection c;Future<?> f;
            synchronized(this){cancelled=true;c=conn;f=future;}
            if(f!=null)f.cancel(true);
            if(c!=null)try{c.disconnect();}catch(RuntimeException ignored){}
        }
    }
    static Request request(Context context,Probe probe,Consumer<JSONObject> then){
        Request r=new Request();Context c=context.getApplicationContext();
        r.future(io.submit(()->{
            JSONObject reply=status("error",10000);HttpURLConnection conn=null;
            try(ApiRate.Lease lease=ApiRate.acquire(c,false,r::cancelled)){
                if(r.cancelled())return;
                if(lease==null)reply=status("busy",ApiRate.retryIn());
                else try{
                    conn=ApiRate.open(endpoint(probe),5000,8000);
                    if(!r.attach(conn)||r.cancelled())return;
                    ApiRate.checkHTTP(conn,lease);
                    if(conn.getContentLengthLong()>MAX_BYTES)throw new IOException("Response too large");
                    reply=decode(new JSONObject(Sync.readText(conn.getInputStream(),MAX_BYTES)),probe);
                }catch(Exception unavailable){if(!r.cancelled())lease.failed(unavailable);}
                finally{if(conn!=null){r.detach(conn);conn.disconnect();}}
            }catch(Exception unavailable){/* fail closed, no account/link content in logs */}
            if(!r.cancelled()){JSONObject ready=reply;ui.post(()->{if(!r.cancelled())then.accept(ready);});}
        }));
        return r;
    }
}
