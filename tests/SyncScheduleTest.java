package app.carbon.rounds;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** Frozen public API envelope fixtures; no network, WebView or device. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={32,36})
public class SyncScheduleTest {
    private static final String UNSCHEDULED="{\"id\":42,\"name\":\"Not scheduled\",\"durationSeconds\":7200,\"phase\":\"BEFORE\"}";
    private static final String TIMED="{\"id\":43,\"name\":\"Scheduled\",\"durationSeconds\":7200,\"phase\":\"BEFORE\",\"startTimeSeconds\":1893456000}";

    private static JSONArray response(String rows) throws Exception {
        String body="{\"status\":\"OK\",\"result\":["+rows+"]}";
        return Sync.read(new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)));
    }
    private static void mustReject(String rows) throws Exception {
        try {
            response(rows);
            fail("Invalid row must not replace the last known good cache");
        } catch(JSONException expected) {}
    }
    @Test public void optionalStartLeavesOtherTimedRoundsAvailable() throws Exception {
        // Keep the untimed native row in the cache, but never schedule it.
        JSONArray cached=response(UNSCHEDULED+","+TIMED);
        assertEquals(2,cached.length());
        List<Plan.Round> timed=Sync.parse(cached);
        assertEquals(1,timed.size());
        assertEquals(43,timed.get(0).id);
        assertEquals(1893456000000L,timed.get(0).start);
        assertEquals(7200,timed.get(0).seconds);
    }
    @Test public void noTimeMeansNoMadeUpReminder() throws Exception {
        assertTrue(Sync.parse(response(UNSCHEDULED)).isEmpty());
    }
    @Test public void omittedRequiredFieldsStillRejectWholeResponse() throws Exception {
        for(String invalid:new String[]{
            "{\"phase\":\"BEFORE\",\"id\":42,\"name\":\"Missing duration\"}",
            "{\"phase\":\"BEFORE\",\"id\":42,\"durationSeconds\":7200}",
            "{\"phase\":\"BEFORE\",\"name\":\"Missing id\",\"durationSeconds\":7200}",
            UNSCHEDULED.replace("\"id\":42","\"id\":0"),
            UNSCHEDULED.replace("7200","0"),
            UNSCHEDULED.replace("Not scheduled"," ")
        }) mustReject(invalid+","+TIMED);
    }
    @Test public void explicitInvalidStartStillRejectsWholeResponse() throws Exception {
        for(String invalid:new String[]{"0","-1","null","\"n/a\"","9223372036854775807"})
            mustReject(UNSCHEDULED.substring(0,UNSCHEDULED.length()-1)+",\"startTimeSeconds\":"+invalid+"},"+TIMED);
    }
}
