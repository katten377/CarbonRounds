package app.carbon.rounds;

import java.time.*;
import java.util.*;

final class Plan {
    static final long MIN = 60000L;
    static final class Round {
        final int id, seconds;
        final String name;
        final long start;
        Round(int id, String name, long start, int seconds) {
            this.id=id; this.name=name; this.start=start; this.seconds=seconds;
        }
        String key() { return id+"@"+start; }
        ZonedDateTime local(ZoneId zone) { return Instant.ofEpochMilli(start).atZone(zone); }
    }

    long next=Long.MAX_VALUE;
    final List<Round> today=new ArrayList<>(), live=new ArrayList<>();
    final Map<Round,Integer> due=new LinkedHashMap<>();
    final Set<String> valid=new HashSet<>();
    String day;
    boolean digest;

    static SortedSet<Integer> intervals(String input) {
        SortedSet<Integer> values=new TreeSet<>(Collections.reverseOrder());
        for(String part:input.trim().split("[, ;]+")) {
            int n=Integer.parseInt(part);
            if(n<1 || n>10080) throw new IllegalArgumentException();
            values.add(n);
        }
        return values;
    }

    Plan(List<Round> rounds, Set<String> skip, Set<String> sent, Set<Integer> offsets,
         int morning, ZoneId zone, long now, boolean enabled) {
        LocalDate date=Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        day="day:"+date;
        if(!enabled) return;
        for(Round r:rounds) {
            if(r.start<=now || skip.contains(""+r.id)) continue;
            final boolean isToday=r.local(zone).toLocalDate().equals(date);
            if(isToday) today.add(r);
            long countdown=r.start-30*MIN;
            if(countdown>now) next=Math.min(next,countdown);
            else {
                next=Math.min(next,r.start);
                if(!sent.contains("hide:"+r.key())) live.add(r);
            }
            // Coalesce overdue alarms to the latest relevant interval.
            int latest=Integer.MAX_VALUE;
            for(int minutes:offsets) {
                String key=r.key()+"/"+minutes;
                valid.add(key);
                long at=r.start-minutes*MIN;
                if(at>now) next=Math.min(next,at);
                else latest=Math.min(latest,minutes);
            }
            if(latest!=Integer.MAX_VALUE && !sent.contains(r.key()+"/"+latest)
                && now-(r.start-latest*MIN)<Math.max(10, Math.min(30,latest))*MIN)
                due.put(r,latest);
            long summary=r.local(zone).toLocalDate().atStartOfDay().plusMinutes(morning)
                    .atZone(zone).toInstant().toEpochMilli();
            if(summary>now && summary<r.start && !sent.contains("day:"+r.local(zone).toLocalDate()))
                next=Math.min(next,summary);
            if(summary<=now && now-summary<60*MIN && isToday && !sent.contains(day))
                digest=true;
        }
    }
}
