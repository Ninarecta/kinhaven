package kinhaven;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;

/**
 * Words in the language of whoever reads them. The Japanese sentence itself is the key: {@code lang/en_us.json} has the English for it, and where nothing is found, the Japanese stays.
 * The server does not know who will read a sentence, so {@link #of} gives a String which still has the key and what goes into it. Such Strings can be joined, sent and saved like any other.
 * Only the client makes them readable: {@link #show} for what is drawn, {@link #text} for chat, buttons and names. After a change, run {@code python tools/lang.py}.
 */
public final class Tr {
    private Tr(){}
    /** The longest sentence in a message to the client: with its keys it is longer than what is read in the end. */
    public static final int MOST=8192;
    private static final char FROM='\u0001',NEXT='\u0002',TO='\u0003';

    /** {@code key}: Japanese, with %s for each of {@code args}, and %% for a percent sign. What follows ## is not shown: it tells apart the same Japanese with different meanings. */
    public static String of(String key,Object... args){
        StringBuilder s=new StringBuilder().append(FROM).append(key);for(Object a:args)s.append(NEXT).append(a instanceof Component c?of(c):known(String.valueOf(a)));return s.append(TO).toString();
    }
    /** The name of an item or a block, in the language of the reader. */
    public static String of(Component c){
        String s=c.getContents() instanceof TranslatableContents t?of(t.getKey(),t.getArgs()):c.getContents() instanceof PlainTextContents p?p.text():c.plainCopy().getString();
        for(Component x:c.getSiblings())s+=of(x);return s;
    }
    public static String list(Collection<String> all){return join(of("、"),all);}
    public static String join(String between,Collection<String> all){return String.join(between,all.stream().map(Tr::known).toList());}

    /** For the screen. Client only. */
    public static String show(String s){return s==null?"":open(known(s),k->Language.getInstance().getOrDefault(k,bare(k))).stripTrailing();}
    /** In Japanese, whatever the language is. Names of items stay in the language of the game. */
    public static String ja(String s){return open(s,k->japanese(k)?bare(k):Language.getInstance().getOrDefault(k,k));}
    /** For chat, buttons and names over heads: the game of each reader finds the words. */
    public static MutableComponent text(String s){
        s=known(s);List<Object> parts=parts(s,Tr::part);if(parts.size()==1)return parts.getFirst() instanceof MutableComponent c?c:Component.literal((String)parts.getFirst());
        MutableComponent all=Component.empty();for(Object p:parts)all.append(p instanceof Component c?c:Component.literal((String)p));return all;
    }
    private static Object part(String key,List<String> args){return Component.translatableWithFallback(key,bare(key),args.stream().map(a->a.indexOf(FROM)<0?a:(Object)text(a)).toArray());}
    private static String open(String s,UnaryOperator<String> words){
        if(s.indexOf(FROM)<0)return s;StringBuilder out=new StringBuilder();for(Object p:parts(s,(k,args)->fill(words.apply(k),args.stream().map(a->open(a,words)).toList())))out.append(p);return out.toString();
    }

    private interface Make {Object of(String key,List<String> args);}
    /** Plain text and sentences in turn. One which was cut off ends where the text ends. */
    private static List<Object> parts(String s,Make make){
        List<Object> out=new ArrayList<>();int at=0;
        while(at<s.length()){
            int from=s.indexOf(FROM,at);if(from<0)from=s.length();if(from>at)out.add(s.substring(at,from));if(from==s.length())break;
            List<String> in=new ArrayList<>();int deep=1,start=from+1,i=start;
            for(;i<s.length();i++){char c=s.charAt(i);if(c==FROM)deep++;else if(c==TO){if(--deep==0)break;}else if(c==NEXT&&deep==1){in.add(s.substring(start,i));start=i+1;}}
            in.add(s.substring(start,i));out.add(make.of(in.getFirst(),in.subList(1,in.size())));at=i+1;
        }
        if(out.isEmpty())out.add("");return out;
    }
    private static final Pattern PLACE=Pattern.compile("%(?:(\\d)\\$)?([s%])");
    private static String fill(String format,List<String> args){
        if(format.indexOf('%')<0)return format;Matcher m=PLACE.matcher(format);StringBuilder out=new StringBuilder();int n=0,at=0;
        while(m.find()){out.append(format,at,m.start());at=m.end();if(m.group(2).equals("%")){out.append('%');continue;}int i=m.group(1)==null?n++:Integer.parseInt(m.group(1))-1;if(i>=0&&i<args.size())out.append(args.get(i));}
        return out.append(format,at,format.length()).toString();
    }
    private static String bare(String key){int i=key.indexOf("##");return i<0?key:key.substring(0,i);}
    private static boolean japanese(String s){for(int i=0;i<s.length();i++)if(s.charAt(i)>='\u3000')return true;return false;}

    // ---- names, which are saved in Japanese ----
    /** Apart, because the classes with the names use this one while they are loaded. */
    private static final class Names {
        static final Pattern TAG=Pattern.compile("\\[([^\\]]+)\\] (.+)"),PERSON=Pattern.compile("("+String.join("|",ResidentProfile.NAMES)+"|"+String.join("|",kinhaven.npc.People.NAMES)+")(?:・(\\d+))?"),
            TOWN=Pattern.compile("("+String.join("|",kinhaven.npc.Theme.BEFORE)+")("+String.join("|",kinhaven.npc.Theme.FIRST)+")("+String.join("|",kinhaven.npc.Theme.SECOND)+")(村|町|の都)"),
            REALM=Pattern.compile("("+String.join("|",kinhaven.realm.Realms.NAMES)+")の国"),OWNED=Pattern.compile("([A-Za-z0-9_]{1,16})の村"),HOUSE=Pattern.compile("自分の家(?: (\\d+))?");
    }
    private static final java.util.Set<String> USUAL=java.util.Set.of("住民","村","家","捕虜");
    /** A name which the mod gave, so that it can be read in other languages. Anything else stays as it is. */
    public static String known(String s){
        if(s.isEmpty()||s.length()>60||!japanese(s)||s.indexOf(FROM)>=0)return s;if(USUAL.contains(s))return of(s);
        Matcher m=Names.PERSON.matcher(s);if(m.matches())return m.group(2)==null?of(m.group(1)):of("%s・%s",of(m.group(1)),m.group(2));
        m=Names.TOWN.matcher(s);if(m.matches()){String name=of(m.group(2)+"%s",of(m.group(3)));return of("%s"+m.group(4),m.group(1).isEmpty()?name:of(m.group(1)+"%s",name));}
        m=Names.REALM.matcher(s);if(m.matches())return of("%sの国",of(m.group(1)));m=Names.OWNED.matcher(s);if(m.matches())return of("%sの村",m.group(1));
        m=Names.HOUSE.matcher(s);if(m.matches())return of("自分の家")+(m.group(1)==null?"":" "+m.group(1));
        m=Names.TAG.matcher(s);if(m.matches()&&label(m.group(1)))return tag(of(m.group(1)),label(m.group(2))?of(m.group(2)):m.group(2));return s;
    }
    /** A name over a head which was saved before there were other languages. Null when it can stay. */
    public static Component renewed(Component c){if(c==null||!(c.getContents() instanceof PlainTextContents p)||!c.getSiblings().isEmpty())return null;String s=known(p.text());return s.equals(p.text())?null:text(s);}
    /** Over the head of somebody. */
    public static String tag(String label,String name){return "["+label+"] "+known(name);}
    private static boolean label(String s){return s.equals("捕虜")||java.util.Arrays.stream(kinhaven.resident.Race.values()).anyMatch(r->ja(r.label).equals(s))||kinhaven.npc.Town.isJob(s);}
}
