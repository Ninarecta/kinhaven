package kinhaven.resident;

/** The order is saved with residents: only add at the end. */
public enum Race {
    HUMAN("村人族",1.0,1.0), COW("ウシ族",1.2,.95), WOLF("オオカミ族",1.0,1.15), BEAR("シロクマ族",1.6,.9), RABBIT("ウサギ族",.85,1.25);
    public final String label;public final double health,speed;
    Race(String label,double health,double speed){this.label=label;this.health=health;this.speed=speed;}
    public static Race of(int i){return values()[Math.floorMod(i,values().length)];}
    public String key(){return name().toLowerCase(java.util.Locale.ROOT);}
}
