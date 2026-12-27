import java.nio.file.*;import java.time.*;import java.util.*;import jdk.jfr.consumer.*;

/** Reads results/start100-*.jfr: time per tick in the field search and in the path search. Usage: java tools/StartPeaks.java file... */
public final class StartPeaks {
    record Call(Instant from,Instant to,String kind){}
    public static void main(String[] files)throws Exception{
        System.out.println("run,window,tick_max_ms,tick_max_at,field_max_ms,field_max_at,path_max_ms,path_max_at,work_system_max_ms,field_calls,path_calls,field_total_ms,path_total_ms,over50_ticks,tick_mean_ms");
        for(String f:files){
            TreeMap<Instant,RecordedEvent> ticks=new TreeMap<>();List<Call> calls=new ArrayList<>();
            try(var in=new RecordingFile(Path.of(f))){while(in.hasMoreEvents()){
                RecordedEvent e=in.readEvent();String n=e.getEventType().getName();
                if(n.equals("colony.StartTick"))ticks.put(e.getStartTime(),e);
                else if(n.equals("jdk.MethodTrace")&&e.getThread()!=null&&"Server thread".equals(e.getThread().getJavaName())){
                    String m=e.<RecordedMethod>getValue("method").getName();calls.add(new Call(e.getStartTime(),e.getEndTime(),switch(m){case "scan","getNearbyBlocks"->"field";case "createPath","findPath"->"path";default->"work";}));
                }
            }}
            Map<Integer,Map<String,Double>> ms=new TreeMap<>();Map<String,int[]> count=new HashMap<>();
            calls.sort(Comparator.comparing(Call::from).thenComparing(Comparator.comparing(Call::to).reversed()));Map<String,Instant> open=new HashMap<>();
            for(Call c:calls){
                // A path call inside another path call is already part of it.
                Instant end=open.get(c.kind);if(end!=null&&!c.to.isAfter(end))continue;open.put(c.kind,c.to);
                var at=ticks.floorEntry(c.from);if(at==null)continue;int t=at.getValue().getInt("elapsed");ms.computeIfAbsent(t,k->new HashMap<>()).merge(c.kind,Duration.between(c.from,c.to).toNanos()/1e6,Double::sum);count.computeIfAbsent(c.kind+(t<400?"a":"b"),k->new int[1])[0]++;
            }
            Map<Integer,Double> total=new TreeMap<>();for(String l:Files.readAllLines(Path.of(f.replace(".jfr",".csv"))))if(Character.isDigit(l.charAt(0))){String[] p=l.split(",");total.put(Integer.parseInt(p[0])-1,Double.parseDouble(p[1]));}
            for(int w=0;w<2;w++){
                int from=w==0?0:400,to=w==0?400:1400;double[] max=new double[4],sum=new double[4];int[] at=new int[4];int over=0;
                for(int t=from;t<to;t++){double[] v={total.getOrDefault(t,0.),0,0,0};var m=ms.getOrDefault(t,Map.of());v[1]=m.getOrDefault("field",0.);v[2]=m.getOrDefault("path",0.);v[3]=m.getOrDefault("work",0.);if(v[0]>50)over++;for(int i=0;i<4;i++){sum[i]+=v[i];if(v[i]>max[i]){max[i]=v[i];at[i]=t;}}}
                String s=w==0?"a":"b";System.out.printf(Locale.ROOT,"%s,%d-%d,%.1f,%d,%.1f,%d,%.1f,%d,%.1f,%d,%d,%.0f,%.0f,%d,%.2f%n",Path.of(f).getFileName().toString().replace(".jfr","").replace("start100-",""),from,to,max[0],at[0],max[1],at[1],max[2],at[2],max[3],count.getOrDefault("field"+s,new int[1])[0],count.getOrDefault("path"+s,new int[1])[0],sum[1],sum[2],over,sum[0]/(to-from));
            }
        }
    }
}
