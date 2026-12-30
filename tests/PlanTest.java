package app.carbon.rounds;

import java.time.*;
import java.util.*;
import static app.carbon.rounds.Plan.*;
public class PlanTest {
    static final ZoneId zone=ZoneId.of("Europe/Moscow");
    static final long ten=LocalDate.of(2026,12,22).atTime(10,0).atZone(zone).toInstant().toEpochMilli();
    static final Round a=new Round(1,"A",ten+120*MIN,7200), b=new Round(2,"B",ten+180*MIN,3600);
    static final Set<String> skip=new HashSet<>(), sent=new HashSet<>();
    static List<Round> rounds=Arrays.asList(a,b);
    static Plan at(int m){return new Plan(rounds,skip,sent,intervals("30,10"),600,zone,ten+m*MIN,true);}
    static void digestGap(String timeZone,LocalDate day,int morning,int hour,int minute){
        ZoneId z=ZoneId.of(timeZone);
        long midnight=day.atStartOfDay(z).toInstant().toEpochMilli();
        Round round=new Round(1,"DST",day.atTime(12,0).atZone(z).toInstant().toEpochMilli(),7200);
        Plan plan=new Plan(Collections.singletonList(round),Collections.emptySet(),Collections.emptySet(),intervals("10"),morning,z,midnight,true);
        assert plan.next==day.atTime(hour,minute).atZone(z).toInstant().toEpochMilli();
    }
    static void boundedReminderTags(){
        Set<Integer> offsets=new HashSet<>();
        for(int i=1;i<=10080;i++)offsets.add(i);
        List<Round> many=new ArrayList<>();
        for(int i=1;i<=300;i++)many.add(new Round(i,"R",ten+(120+i)*MIN,7200));
        many.add(new Round(301,"Past",ten-MIN,7200));
        Plan plan=new Plan(many,Collections.singleton("1"),Collections.emptySet(),offsets,600,zone,ten,true);
        String key=many.get(299).key();
        assert plan.valid.contains(key+"/1") && plan.valid.contains(key+"/10080");
        assert !plan.valid.contains(many.get(0).key()+"/1") && !plan.valid.contains(many.get(300).key()+"/1");
        assert !plan.valid.contains(null) && !plan.valid.contains(key) && !plan.valid.contains(key+"/10081");
        assert !plan.valid.contains(key+"/01") && !plan.valid.contains(key+"/+1") && !plan.valid.contains(key+"/garbage");
        assert !new Plan(many,Collections.emptySet(),Collections.emptySet(),offsets,600,zone,ten,false).valid.contains(key+"/1");
    }
    public static void main(String[] args) {
        if(!PlanTest.class.desiredAssertionStatus())throw new IllegalStateException("Run with -ea");
        assert at(-10).next==ten;
        assert at(0).today.size()==2 && at(0).digest;
        sent.add(at(0).day);assert !at(1).digest;
        skip.add("1");assert at(0).today.size()==1 && at(90).due.isEmpty() && at(90).live.isEmpty();
        skip.add("2");sent.clear();assert !at(0).digest;
        skip.clear();assert at(90).due.get(a)==30 && at(90).live.contains(a);
        sent.add(a.key()+"/30");assert at(90).due.isEmpty() && at(90).next==ten+110*MIN;
        assert at(110).due.get(a)==10 && at(119).due.size()==1;
        assert at(120).due.isEmpty() && !at(120).live.contains(a);
        assert at(200).next==Long.MAX_VALUE;
        assert intervals("17, 7, 17").size()==2;
        assert new Plan(rounds,skip,sent,intervals("17,7"),600,zone,ten+103*MIN,true).due.get(a)==17;
        assert new Plan(rounds,skip,sent,intervals("17"),600,zone,ten,false).next==Long.MAX_VALUE;
        assert !new Plan(rounds,skip,sent,intervals("30"),600,ZoneId.of("America/New_York"),ten,true).digest;
        rounds=Collections.singletonList(new Round(1,"A",ten+200*MIN,7200));
        assert at(90).next==ten+170*MIN && at(90).live.isEmpty();
        assert at(170).due.size()==1;
        rounds=Collections.emptyList();assert !at(0).digest && at(0).next==Long.MAX_VALUE;
        digestGap("America/New_York",LocalDate.of(2027,3,14),150,3,30);
        digestGap("Australia/Lord_Howe",LocalDate.of(2027,10,3),135,2,45);
        boundedReminderTags();
        System.out.println("PlanTest OK");
    }
}
