import java.nio.file.*;import java.time.*;import java.util.*;import java.util.stream.*;import jdk.jfr.consumer.*;

/** Reads results/town-*.jfr: what the heaviest ticks of each phase were made of. Usage: java tools/TownPeaks.java file [phase prefix] [ticks] */
public final class TownPeaks {
    record Span(Instant from,Instant to,String kind,String caller){double ms(){return Duration.between(from,to).toNanos()/1e6;}}
    static String at(RecordedEvent e,int skip){var s=e.getStackTrace();if(s==null)return "?";return s.getFrames().stream().skip(skip).map(f->f.getMethod().getType().getName().replaceAll(".*\\.","")+"."+f.getMethod().getName()).filter(n->!n.startsWith("PathNav")&&!n.contains("PathNavigation")&&!n.startsWith("PathFinder")).limit(2).collect(Collectors.joining("<"));}
    public static void main(String[] a)throws Exception{
        String want=a.length>1?a[1]:"";int n=a.length>2?Integer.parseInt(a[2]):6;
        List<RecordedEvent> ticks=new ArrayList<>();List<Span> spans=new ArrayList<>();List<RecordedEvent> samples=new ArrayList<>();
        try(var in=new RecordingFile(Path.of(a[0]))){while(in.hasMoreEvents()){RecordedEvent e=in.readEvent();String k=e.getEventType().getName();
            if(k.equals("colony.TownTick"))ticks.add(e);
            else if(k.equals("jdk.GCPhasePause"))spans.add(new Span(e.getStartTime(),e.getEndTime(),"GC","GC"));
            else if(k.equals("jdk.MethodTrace")&&e.getThread()!=null&&"Server thread".equals(e.getThread().getJavaName())){String c=e.<RecordedMethod>getValue("method").getType().getName().replaceAll(".*\\.",""),m=e.<RecordedMethod>getValue("method").getName();spans.add(new Span(e.getStartTime(),e.getEndTime(),c+"."+m,at(e,0)));}
            else if(k.equals("jdk.ExecutionSample")&&e.<RecordedThread>getValue("sampledThread")!=null&&"Server thread".equals(e.<RecordedThread>getValue("sampledThread").getJavaName()))samples.add(e);}}
        for(String phase:ticks.stream().map(t->t.getString("phase")).filter(p->p!=null&&p.startsWith(want)).distinct().toList()){
            var mine=ticks.stream().filter(t->phase.equals(t.getString("phase"))).toList();System.out.println("=== "+phase+" "+mine.size()+" ticks");
            for(var t:mine.stream().sorted(Comparator.<RecordedEvent>comparingLong(x->-x.getDuration().toNanos())).limit(n).toList()){
                var in=spans.stream().filter(s->!s.from.isBefore(t.getStartTime())&&s.from.isBefore(t.getEndTime())).toList();
                Map<String,double[]> by=new TreeMap<>();for(Span s:in){var d=by.computeIfAbsent(s.kind,k->new double[2]);d[0]++;d[1]+=s.ms();}
                System.out.printf("tick %d (+%d) %.1fms:%s%n",t.getInt("at"),t.getInt("at")-mine.getFirst().getInt("at"),t.getDuration().toNanos()/1e6,by.entrySet().stream().filter(x->x.getValue()[1]>1).map(x->String.format(" %s %.0f回 %.1fms",x.getKey(),x.getValue()[0],x.getValue()[1])).collect(Collectors.joining(",")));
                Map<String,double[]> who=new HashMap<>();for(Span s:in)if(s.kind.endsWith(".findPath")){var d=who.computeIfAbsent(s.caller,k->new double[2]);d[0]++;d[1]+=s.ms();}
                who.entrySet().stream().sorted(Comparator.comparingDouble(x->-x.getValue()[1])).limit(4).forEach(x->System.out.printf("      %s %.0f回 %.1fms%n",x.getKey(),x.getValue()[0],x.getValue()[1]));
                var tops=samples.stream().filter(s->!s.getStartTime().isBefore(t.getStartTime())&&s.getStartTime().isBefore(t.getEndTime())&&s.getStackTrace()!=null).map(s->s.getStackTrace().getFrames().stream().map(f->f.getMethod().getType().getName().replaceAll(".*\\.","")+"."+f.getMethod().getName()).filter(f->f.contains("MCA")||f.contains("Colony")||f.contains("Task")||f.contains("Sensor")||f.contains("Behavior")||f.contains("Escape")||f.contains("Raid")||f.contains("Tracker")||f.contains("Chunk")).limit(2).collect(Collectors.joining("<"))).collect(Collectors.groupingBy(x->x,Collectors.counting()));
                tops.entrySet().stream().sorted((x,y)->Long.compare(y.getValue(),x.getValue())).limit(4).forEach(x->System.out.println("      標本"+x.getValue()+" "+x.getKey()));
            }
        }
    }
}
