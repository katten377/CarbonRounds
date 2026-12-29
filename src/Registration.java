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
    static void update(SharedPreferences p,List<Plan.Round> rounds) throws IOException {
        HttpURLConnection conn=(HttpURLConnection)new URL("https://codeforces.com/contests?locale=en&mobile=false").openConnection();
        conn.setConnectTimeout(5000);conn.setReadTimeout(7000);
        conn.setRequestProperty("User-Agent","CarbonRounds/1.0.0 Android");
        try(Reader rd=new InputStreamReader(conn.getInputStream(),"UTF-8")) {
            StringBuilder body=new StringBuilder();
            char[] buf=new char[8192];
            for(int n;(n=rd.read(buf))!=-1 && body.length()<2000000;) body.append(buf,0,n);
            long now=System.currentTimeMillis();
            Map<Integer,String> found=parse(body.toString(),now);
            if(found.isEmpty())return;
            SharedPreferences.Editor e=p.edit();
            for(String key:p.getAll().keySet()) if(key.startsWith("reg:"))e.remove(key);
            for(Plan.Round r:rounds) if(found.containsKey(r.id)) e.putString("reg:"+r.key(),found.get(r.id));
            e.putLong("regAt",now).apply();
        } finally {conn.disconnect();}
    }
    static long until(SharedPreferences p,Plan.Round r) {
        String val=p.getString("reg:"+r.key(),"");
        if(val.isEmpty())return Long.MAX_VALUE;
        return Long.parseLong(val.substring(val.indexOf(':')+1));
    }
    static State state(SharedPreferences p,Plan.Round r,long now) {
        String val=p.getString("reg:"+r.key(),"");
        long age=now-p.getLong("regAt",0);
        if(val.isEmpty() || age<0 || age>TTL)return State.UNKNOWN;
        State state=State.valueOf(val.split(":")[0]);
        if(now>=until(p,r))return state==State.OPEN?State.CLOSED:State.UNKNOWN;
        return state;
    }
}
