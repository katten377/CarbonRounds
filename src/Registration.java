package app.carbon.rounds;

import android.content.SharedPreferences;
import java.io.*;
import java.util.*;
import java.util.regex.*;
import java.net.*;

final class Registration {
    enum State { OPEN, WAIT, CLOSED, UNKNOWN }
    private static final Pattern ROW=Pattern.compile("(?is)<tr\\b[^>]*\\bdata-contestid\\s*=\\s*[\"'](\\d+)[\"'][^>]*>(.*?)</tr>");
    private static final Pattern CLOCK=Pattern.compile("(\\d{1,5}):(\\d\\d):(\\d\\d)");
    private static final Pattern LINK=Pattern.compile("(?i)<a\\b[^>]*?\\shref\\s*=\\s*[\"'](?:https://codeforces\\.com)?/contestRegistration/(\\d+)/?(?:[?#][^\"']*)?[\"']");
    static final long TTL=35*60_000L;

    static Map<Integer,String> parse(String html,long now) {
        Map<Integer,String> values=new HashMap<>();
        Matcher row=ROW.matcher(html);
        while(row.find()) {
            int id=Integer.parseInt(row.group(1));
            String body=row.group(2);
            String cell=body.substring(Math.max(0,body.lastIndexOf("<td")));
            State state;
            Matcher link=LINK.matcher(cell);
            boolean open=false;
            while(link.find())if(row.group(1).equals(link.group(1))){open=true;break;}
            if(open) state=State.OPEN;
            else if(cell.contains("Before registration") || cell.contains("До регистрации")) state=State.WAIT;
            else if(cell.contains("Registration closed") || cell.contains("Регистрация закрыта")) state=State.CLOSED;
            else continue;
            Matcher timer=CLOCK.matcher(cell);
            long end=Long.MAX_VALUE;
            if(timer.find()) end=now+1000L*(3600L*Long.parseLong(timer.group(1))+60*Integer.parseInt(timer.group(2))+Integer.parseInt(timer.group(3)));
            values.put(id,state.name()+":"+end);
        }
        return values;
    }
    static void update(SharedPreferences p,List<Plan.Round> rounds,Sync.Request request) throws IOException {
        HttpURLConnection conn=(HttpURLConnection)new URL("https://codeforces.com/contests?locale=en&mobile=false").openConnection();
        try {
            if(!request.attach(conn))return;
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(5000);conn.setReadTimeout(7000);
            conn.setRequestProperty("User-Agent","CarbonRounds/1.0.3 Android");
            Sync.checkHTTP(conn);
            String body=Sync.readText(conn.getInputStream(),2*1024*1024);
            long now=System.currentTimeMillis();
            Map<Integer,String> found=parse(body,now);
            if(found.isEmpty())return;
            synchronized(request) {
                if(request.cancelled())return;
                SharedPreferences.Editor e=p.edit();
                for(String key:p.getAll().keySet()) if(key.startsWith("reg:"))e.remove(key);
                for(Plan.Round r:rounds) if(found.containsKey(r.id)) e.putString("reg:"+r.key(),found.get(r.id));
                e.putLong("regAt",now).apply();
            }
        } finally {request.detach(conn);conn.disconnect();}
    }
    private static final class CachedStatus {
        final State state;final long until;
        CachedStatus(State state,long until){this.state=state;this.until=until;}
    }
    private static CachedStatus cachedStatus(SharedPreferences p,Plan.Round r) {
        try {
            String val=p.getString("reg:"+r.key(),"");
            int colon=val.indexOf(':');
            if(colon<=0)return null;
            State state=State.valueOf(val.substring(0,colon));
            long until=Long.parseLong(val.substring(colon+1));
            return until>0?new CachedStatus(state,until):null;
        }catch(IllegalArgumentException|ClassCastException e){return null;}
    }
    static long until(SharedPreferences p,Plan.Round r) {
        CachedStatus value=cachedStatus(p,r);
        return value==null?Long.MAX_VALUE:value.until;
    }
    static State state(SharedPreferences p,Plan.Round r,long now) {
        try {
            CachedStatus value=cachedStatus(p,r);
            long age=now-p.getLong("regAt",0);
            if(value==null || age<0 || age>TTL)return State.UNKNOWN;
            if(now>=value.until)return value.state==State.OPEN?State.CLOSED:State.UNKNOWN;
            return value.state;
        }catch(ClassCastException e){return State.UNKNOWN;}
    }
}
