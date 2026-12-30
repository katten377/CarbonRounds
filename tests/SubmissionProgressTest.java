package app.carbon.rounds;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={32,36})
public class SubmissionProgressTest {
    static final String OWN="https://codeforces.com/submissions/MyHandle", MY="https://codeforces.com/contest/2301/my?locale=ru&mobile=false";
    static final String ROW="{\"id\":123,\"contestId\":2301,\"index\":\"C1\"}";
    static final String PROBE="{\"handle\":\"myhandle\",\"ticket\":1,\"rows\":["+ROW+"]}";
    static final String API="{\"id\":123,\"contestId\":2301,\"verdict\":\"TESTING\",\"testset\":\"TESTS\",\"passedTestCount\":8,\"creationTimeSeconds\":1700000000,\"author\":{\"contestId\":2301,\"participantType\":\"PRACTICE\",\"ghost\":false,\"members\":[{\"handle\":\"MyHandle\"}]},\"problem\":{\"contestId\":2301,\"index\":\"C1\",\"type\":\"PROGRAMMING\"}}";
    static JSONObject envelope(String rows)throws JSONException{return new JSONObject("{\"status\":\"OK\",\"result\":["+rows+"]}");}
    private SharedPreferences prefs(){Context c=RuntimeEnvironment.getApplication();SharedPreferences p=c.getSharedPreferences("gate-test",Context.MODE_PRIVATE);p.edit().clear().commit();return p;}

    @Test public void exactOwnRouteAndBoundNativeAccount()throws Exception {
        assertEquals(Long.valueOf(0),SubmissionProgress.context(OWN,"MYHANDLE"));
        assertEquals(Long.valueOf(2301),SubmissionProgress.context(MY,"MyHandle"));
        SubmissionProgress.Probe p=SubmissionProgress.probe(PROBE,MY,"MyHandle");
        assertNotNull(p);assertEquals("myhandle",p.handle);assertEquals(1,p.ticket);assertEquals("C1",p.rows.get(0).index);
        assertEquals("https://codeforces.com/api/user.status?handle=myhandle&from=1&count=30",SubmissionProgress.endpoint(p));
        for(String url:new String[]{"https://evil.example/submissions/MyHandle","https://codeforces.com.evil/submissions/MyHandle",
            "https://codeforces.com/submissions/Other","https://codeforces.com/group/ABC/contest/2301/my","https://codeforces.com/gym/2301/my",
            "https://codeforces.com/contest/2301/status","https://codeforces.com/submissions/MyHandle?groupCode=ABC",
            "https://codeforces.com/submissions/MyHandle?locale=ru&locale=en","https://codeforces.com/contest/2301/my?mobile=bad"})
            assertNull(url,SubmissionProgress.probe(PROBE,url,"MyHandle"));
        assertNull(SubmissionProgress.probe(PROBE,OWN,"Other"));assertNull(SubmissionProgress.probe(PROBE,OWN,""));
        assertNull(SubmissionProgress.probe(PROBE,MY.replace("2301","42"),"MyHandle"));
        for(String bad:new String[]{PROBE.replace("myhandle","Other"),PROBE.replace("123","0"),PROBE.replace("123","123.1"),
            PROBE.replace("C1","C?1"),PROBE.replace(ROW,ROW+","+ROW),PROBE.replace("\"ticket\":1","\"ticket\":\"1\""),"null"})
            assertNull(bad,SubmissionProgress.probe(bad,OWN,"MyHandle"));
    }
    @Test public void publicResultOnlyExactSoloPracticeAndPretests()throws Exception {
        SubmissionProgress.Probe p=SubmissionProgress.probe(PROBE,OWN,"MyHandle");
        JSONObject sample=SubmissionProgress.decode(envelope(API),p).getJSONArray("rows").getJSONObject(0);
        assertEquals(123,sample.getLong("id"));assertEquals("C1",sample.getString("index"));assertEquals("TESTS",sample.getString("testset"));assertEquals(8,sample.getInt("passed"));
        assertFalse(sample.has("author"));assertFalse(sample.has("problem"));assertFalse(sample.has("handle"));
        JSONObject pre=SubmissionProgress.decode(envelope(API.replace("TESTING","OK").replace("TESTS","PRETESTS")),p).getJSONArray("rows").getJSONObject(0);
        assertEquals("PRETESTS",pre.getString("testset"));assertEquals("OK",pre.getString("verdict"));
        String[] invalid={API.replace("PRACTICE","CONTESTANT"),API.replace("PRACTICE","VIRTUAL"),API.replace("MyHandle","Foreign"),
            API.replace("\"ghost\":false","\"ghost\":true"),API.replace("\"ghost\":false,",""),API.replace("\"ghost\":false","\"ghost\":\"false\""),API.replace("\"ghost\":false","\"ghost\":false,\"teamId\":2"),
            API.replace("{\"handle\":\"MyHandle\"}","{\"handle\":\"MyHandle\"},{\"handle\":\"Foreign\"}"),
            API.replace("C1","D2"),API.replace("2301","42"),API.replace("PROGRAMMING","QUESTION"),API.replace("TESTS","SAMPLES"),
            API.replace("TESTING","PARTIAL"),API.replace("\"passedTestCount\":8","\"passedTestCount\":-1"),
            API.replace("\"passedTestCount\":8","\"passedTestCount\":1.5")};
        for(String bad:invalid){JSONObject r=SubmissionProgress.decode(envelope(bad),p);assertEquals(bad,0,r.getJSONArray("rows").length());assertEquals(123,r.getJSONArray("blocked").getLong(0));}
        JSONObject absent=SubmissionProgress.decode(envelope(API.replace("123","999")),p);assertEquals(0,absent.getJSONArray("rows").length());assertEquals(0,absent.getJSONArray("blocked").length());
        for(String dup:new String[]{API+","+API,API+","+invalid[0],invalid[0]+","+API}){
            JSONObject r=SubmissionProgress.decode(envelope(dup),p);assertEquals(0,r.getJSONArray("rows").length());assertEquals(123,r.getJSONArray("blocked").getLong(0));
        }
        try{SubmissionProgress.decode(new JSONObject("{\"status\":\"FAILED\"}"),p);fail();}catch(java.io.IOException expected){}
    }
    @Test public void monotonicRateSpacingWholeResponseRestartAndLongRetry()throws Exception {
        SharedPreferences p=prefs();AtomicLong mono=new AtomicLong(1000),wall=new AtomicLong(1700000000000L);
        ApiRate.Gate gate=new ApiRate.Gate(mono::get,wall::get);
        ApiRate.Lease first=gate.acquire(p,false,()->false);assertNotNull(first);assertNull(gate.acquire(p,false,()->false));
        mono.set(1100);first.headers();mono.set(2200);assertNull(gate.acquire(p,false,()->false));first.close();
        mono.set(3109);wall.addAndGet(100000000);assertNull(gate.acquire(p,false,()->false));mono.set(3110);
        try(ApiRate.Lease next=gate.acquire(p,false,()->false)){assertNotNull(next);next.headers();next.failed(new ApiRate.HttpFailure(429,600000));}
        mono.addAndGet(599999);assertNull(gate.acquire(p,false,()->false));mono.incrementAndGet();
        try(ApiRate.Lease next=gate.acquire(p,false,()->false)){assertNotNull(next);next.headers();}
        assertEquals(2,p.getAll().size());assertTrue(p.contains(ApiRate.AT));assertTrue(p.contains(ApiRate.WAIT));
        // Forward wall jump/restart cannot skip the full monotonic interval.
        wall.addAndGet(100000000);AtomicLong sinceRestart=new AtomicLong(0);
        ApiRate.Gate restarted=new ApiRate.Gate(sinceRestart::get,wall::get);
        assertNull(restarted.acquire(p,false,()->false));sinceRestart.set(2009);assertNull(restarted.acquire(p,false,()->false));sinceRestart.set(2010);
        try(ApiRate.Lease next=restarted.acquire(p,false,()->false)){assertNotNull(next);next.failed(new ApiRate.HttpFailure(429,600000));}
        // Rollback/restart retains the whole long server cooldown.
        wall.addAndGet(-200000000);sinceRestart.set(0);ApiRate.Gate rollback=new ApiRate.Gate(sinceRestart::get,wall::get);
        assertNull(rollback.acquire(p,false,()->false));sinceRestart.set(599999);assertNull(rollback.acquire(p,false,()->false));sinceRestart.incrementAndGet();
        try(ApiRate.Lease next=rollback.acquire(p,false,()->false)){assertNotNull(next);}
        assertEquals(600000,ApiRate.retryAfter("600",wall.get()));assertEquals(Long.MAX_VALUE,ApiRate.retryAfter("999999999999999999999",wall.get()));
    }
    @Test public void stockJavaCookieHandlerAbsentAndConnectionAnonymous()throws Exception {
        assertNull(java.net.CookieHandler.getDefault());
        SubmissionProgress.Probe probe=SubmissionProgress.probe(PROBE,OWN,"MyHandle");
        java.net.HttpURLConnection connection=ApiRate.open(SubmissionProgress.endpoint(probe),5000,8000);
        try {
            // openConnection is lazy; do not connect or getResponseCode.
            assertFalse(connection.getInstanceFollowRedirects());
            assertFalse(connection.getUseCaches());
            assertNull(connection.getRequestProperty("Cookie"));
            assertNull(connection.getRequestProperty("Authorization"));
            assertNull(connection.getRequestProperty("Referer"));
            assertEquals("CarbonRounds/1.0.3 Android",connection.getRequestProperty("User-Agent"));
        }finally{connection.disconnect();}
    }
    @Test public void oneLeaseAcrossConcurrentCallersAndCancelledBeforeSend()throws Exception {
        SharedPreferences p=prefs();ApiRate.Gate gate=new ApiRate.Gate(()->0L,()->1700000000000L);
        assertNull(gate.acquire(p,false,()->true));assertTrue(p.getAll().isEmpty());
        int n=12;ExecutorService executor=Executors.newFixedThreadPool(n);CyclicBarrier start=new CyclicBarrier(n),hold=new CyclicBarrier(n);AtomicInteger winners=new AtomicInteger();List<Future<?>> futures=new java.util.ArrayList<>();
        try{
            for(int i=0;i<n;i++)futures.add(executor.submit(()->{try{start.await();try(ApiRate.Lease lease=gate.acquire(p,false,()->false)){if(lease!=null)winners.incrementAndGet();hold.await();}}catch(Exception e){throw new RuntimeException(e);}}));
            for(Future<?> f:futures)f.get(10,TimeUnit.SECONDS);assertEquals(1,winners.get());
        }finally{executor.shutdownNow();}
    }
}
