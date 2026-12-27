package kinhaven;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

/** Verifies file draining, CSV shape, decimal formatting, and paused/background markers. */
public final class PerformanceLogCheck {
    public static void main(String[] args)throws Exception{
        Locale previous=Locale.getDefault();Locale.setDefault(Locale.GERMANY);
        try{
            Path path;PerformanceCsv csv=new PerformanceCsv(Path.of(args[0]));path=csv.path();
            try(csv){
                csv.sample(Instant.EPOCH,0,0,60,false,false,false,120,true,12,8,null);
                for(int i=1;i<=20;i++){
                    var server=new PerformanceSnapshot.Sample(i*1_000_000_000L,i*20L,12.5,24.75,51.25,1000,4,400,3000,4,20,7,1000,4,1,996,78,100);
                    csv.sample(Instant.EPOCH.plusSeconds(i),i*1_000_000_000L,i*1_000_000_000L,90,true,i==20,i!=20,120,true,12,8,server);
                }
            }
            List<String> lines=Files.readAllLines(path);if(lines.size()!=22)throw new IllegalStateException("CSV rows were lost");
            for(String line:lines)if(line.split(",",-1).length!=29)throw new IllegalStateException("CSV column count differs: "+line);
            String[] active=lines.get(2).split(",",-1),paused=lines.get(21).split(",",-1),menu=lines.get(1).split(",",-1);
            if(!active[2].equals("90")||!active[12].equals("12.500")||!active[17].equals("400"))throw new IllegalStateException("Metric value changed");
            if(!paused[4].equals("1")||!paused[5].equals("0")||!menu[3].equals("0")||!menu[12].isEmpty())throw new IllegalStateException("State markers are incorrect");
            if(csv.droppedSamples()!=0)throw new IllegalStateException("CSV queue dropped records");
            if(!active[23].equals("1000")||!active[28].equals("100")||!menu[28].isEmpty())throw new IllegalStateException("Raid metrics changed");
            System.out.println("Performance CSV verified: 21 synthetic samples, 29 columns, metric values and locale, pause/background states, all queued data flushed.");
        }finally{Locale.setDefault(previous);}
    }
}
