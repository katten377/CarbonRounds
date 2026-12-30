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
    final ValidReminders valid;
    String day;
    boolean digest;

    // Notification tags encode an occurrence and an interval. Keep their two
    // component sets, not every combination (up to 10,080 offsets per round).
    static final class ValidReminders {
        private final Set<String> occurrences=new HashSet<>();
        private final Set<Integer> offsets;
        ValidReminders(Set<Integer> offsets){this.offsets=new HashSet<>(offsets);}
        void addRound(String key){occurrences.add(key);}
        boolean contains(String tag){
            if(tag==null)return false;
            int slash=tag.lastIndexOf('/');
            if(slash<=0 || !occurrences.contains(tag.substring(0,slash)))return false;
            String suffix=tag.substring(slash+1);
            try {
                int minutes=Integer.parseInt(suffix);
                return suffix.equals(Integer.toString(minutes)) && offsets.contains(minutes);
            } catch(NumberFormatException e){return false;}
        }
    }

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
        valid=new ValidReminders(offsets);
        if(!enabled) return;
        for(Round r:rounds) {
            if(r.start<=now || skip.contains(""+r.id)) continue;
            final LocalDate roundDay=r.local(zone).toLocalDate();
            final String key=r.key();
            valid.addRound(key);
            final boolean isToday=roundDay.equals(date);
            if(isToday) today.add(r);
            long countdown=r.start-30*MIN;
            if(countdown>now) next=Math.min(next,countdown);
            else {
                next=Math.min(next,r.start);
                if(!sent.contains("hide:"+key)) live.add(r);
            }
            // Coalesce overdue alarms to the latest relevant interval.
            int latest=Integer.MAX_VALUE;
            for(int minutes:offsets) {
                long at=r.start-minutes*MIN;
                if(at>now) next=Math.min(next,at);
                else latest=Math.min(latest,minutes);
            }
            if(latest!=Integer.MAX_VALUE && !sent.contains(key+"/"+latest)
                && now-(r.start-latest*MIN)<Math.max(10, Math.min(30,latest))*MIN)
                due.put(r,latest);
            long summary=roundDay.atStartOfDay().plusMinutes(morning)
                    .atZone(zone).toInstant().toEpochMilli();
            if(summary>now && summary<r.start && !sent.contains("day:"+roundDay))
                next=Math.min(next,summary);
            if(summary<=now && now-summary<60*MIN && isToday && !sent.contains(day))
                digest=true;
        }
    }
}
