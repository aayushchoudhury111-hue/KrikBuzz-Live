package com.krikbuzz.ai;

import com.krikbuzz.match.BallEntity;
import java.util.*;
import java.util.regex.*;
import org.springframework.stereotype.Component;

@Component
public class CommentaryValidator {
 private static final String UNIT="zero|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|fifteen|sixteen|seventeen|eighteen|nineteen";
 private static final String NUMBER_WORD="(?:"+UNIT+"|twenty|thirty|forty|fifty|sixty|seventy|eighty|ninety)(?:[- ](?:one|two|three|four|five|six|seven|eight|nine))?";
 private static final Pattern NUMBERS=Pattern.compile("(?i)\\b\\d+\\b");
 private static final Pattern NUMBER_PHRASE=Pattern.compile("(?i)\\b(?:"+NUMBER_WORD+"(?:\\s+hundred)?(?:\\s+and\\s+"+NUMBER_WORD+")?(?:\\s+thousand)?|hundred|thousand)\\b");
 private static final Map<String,Integer> WORDS=Map.ofEntries(Map.entry("zero",0),Map.entry("one",1),Map.entry("two",2),Map.entry("three",3),Map.entry("four",4),Map.entry("five",5),Map.entry("six",6),Map.entry("seven",7),Map.entry("eight",8),Map.entry("nine",9),Map.entry("ten",10),Map.entry("eleven",11),Map.entry("twelve",12),Map.entry("thirteen",13),Map.entry("fourteen",14),Map.entry("fifteen",15),Map.entry("sixteen",16),Map.entry("seventeen",17),Map.entry("eighteen",18),Map.entry("nineteen",19),Map.entry("twenty",20),Map.entry("thirty",30),Map.entry("forty",40),Map.entry("fifty",50),Map.entry("sixty",60),Map.entry("seventy",70),Map.entry("eighty",80),Map.entry("ninety",90));
 private static final Set<String> STARTERS=Set.of("a","an","the","what","brilliant","great","sharp","crisp","excellent","superb","beautiful","huge","massive","quick","clever","good","no","yes","well","and","but","that","this","another","he","she","they","it","here","there","runs","wicket","four","six","dot","wide","no-ball","bowled","caught","lbw","fielder","fielder's","bowler","batter","striker","top","best","biggest","over","innings","scorer");
 public Optional<String> validate(BallEntity ball,String candidate){return validateText(candidate,numbers(ball),List.of(ball.striker,ball.nonStriker,ball.bowler),ball.wicketType,ball.runsBat,true);}
 // Summary callers additionally check the complete word vocabulary and name
 // associations. Case folding here permits ordinary capitalized sentence openers.
 public Optional<String> validateSummaryLine(String candidate,Set<Integer> numbers,Collection<String> names){
  if(candidate==null)return Optional.empty();
  return validateText(candidate.toLowerCase(Locale.ROOT),numbers,names,null,0,false)
    .map(ignored->candidate.trim());
 }
 public Optional<String> validateText(String candidate,Set<Integer> allowedNumbers,Collection<String> allowedNames,String wicket,int runsBat,boolean checkOutcome){if(candidate==null)return Optional.empty();String text=candidate.trim();if(text.isBlank()||text.split("\\s+").length>20)return Optional.empty();Matcher nm=NUMBERS.matcher(text);while(nm.find())try{if(!allowedNumbers.contains(Integer.parseInt(nm.group())))return Optional.empty();}catch(NumberFormatException e){return Optional.empty();}Matcher phrase=NUMBER_PHRASE.matcher(text);while(phrase.find())if(!allowedNumbers.contains(parseNumber(phrase.group())))return Optional.empty();
  String lower=text.toLowerCase(Locale.ROOT);if(checkOutcome){if(containsWord(lower,"wickets?")||containsWord(lower,"out")||containsWord(lower,"dismiss(?:ed|al)")){if(wicket==null||wicket.isBlank())return Optional.empty();}if(containsWord(lower,"fours?")&&runsBat!=4)return Optional.empty();if(containsWord(lower,"six(?:es|er|ers)?")&&runsBat!=6)return Optional.empty();}
  Set<String> allowed=new HashSet<>();for(String name:allowedNames)if(name!=null&&!name.isBlank())allowed.add(name.toLowerCase(Locale.ROOT).replaceAll("[^a-z]",""));Matcher names=Pattern.compile("(?<![a-z])(?:[A-Z]\\.\\s*)?[A-Z][a-z]+(?:\\s+[A-Z][a-z]+)?").matcher(text);while(names.find()){String token=names.group();String normalized=token.toLowerCase(Locale.ROOT).replaceAll("[^a-z]","");int first=text.indexOf(token);if(first==0&&STARTERS.contains(normalized))continue;if(!allowed.contains(normalized))return Optional.empty();}return Optional.of(text);}
 public Set<Integer> numbers(BallEntity b){Set<Integer> values=new HashSet<>(List.of((int)b.seq,b.runsBat,b.extras,b.runsBat+b.extras,b.overNo,b.ballInOver,b.game,b.innings,b.runsTotal,b.wicketsTotal,b.legalBallsTotal));if(b.target!=null)values.add(b.target);return values;}
 private int parseNumber(String phrase){int total=0,current=0;String[] words=phrase.toLowerCase(Locale.ROOT).replace('-', ' ').split("\\s+");for(String word:words){if(word.equals("and"))continue;if(word.equals("hundred")){current=Math.max(1,current)*100;continue;}if(word.equals("thousand")){total+=Math.max(1,current)*1000;current=0;continue;}Integer n=WORDS.get(word);if(n!=null){current+=n;continue;}return Integer.MAX_VALUE;}return total+current;}
 private boolean containsWord(String text,String word){return Pattern.compile("(?i)(?<![a-z])"+word+"(?![a-z])").matcher(text).find();}
}
