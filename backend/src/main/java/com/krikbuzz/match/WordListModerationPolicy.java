package com.krikbuzz.match;
import java.text.Normalizer; import java.util.*; import org.springframework.stereotype.Component;
@Component public class WordListModerationPolicy implements ModerationPolicy {
 private static final Set<String> WORDS=Set.of("idiot","moron","bastard","asshole","fuck","shit","bitch","cunt","rape","chutiya","madarchod","mc","bhenchod","gaand","randi","harami");
 @Override public boolean blocked(String text){String n=Normalizer.normalize(text.toLowerCase(Locale.ROOT),Normalizer.Form.NFKD).replaceAll("[\\p{M}]","").replace('0','o').replace('1','i').replace('3','e').replace('4','a').replace('5','s').replace('7','t').replace('@','a').replace('$','s').replaceAll("(.)\\1{2,}","$1$1");for(String w:WORDS){String regex="(?iu)(?<![a-z])"+String.join("[^a-z\\p{IsDevanagari}]*",w.chars().mapToObj(c->String.valueOf((char)c)).toList())+"(?![a-z])";if(n.matches("(?s).*"+regex+".*"))return true;}return false;}
}
