package kinhaven.resident;
import kinhaven.Tr;

/** The order is saved with residents: only add at the end. */
public enum Race {
    HUMAN(Tr.of("村人族"),1.0,1.0), COW(Tr.of("ウシ族"),1.2,.95), WOLF(Tr.of("オオカミ族"),1.0,1.15), BEAR(Tr.of("シロクマ族"),1.6,.9), RABBIT(Tr.of("ウサギ族"),.85,1.25);
    public final String label;public final double health,speed;
    Race(String label,double health,double speed){this.label=label;this.health=health;this.speed=speed;}
    public static Race of(int i){return values()[Math.floorMod(i,values().length)];}
    public String key(){return name().toLowerCase(java.util.Locale.ROOT);}
}
