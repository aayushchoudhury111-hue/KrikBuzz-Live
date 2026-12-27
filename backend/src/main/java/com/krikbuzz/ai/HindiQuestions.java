package com.krikbuzz.ai;

import java.util.*;
import java.util.regex.*;

/** Local intent matching and factual response formatting for Hindi and Hinglish. */
final class HindiQuestions {
    enum Language { ENGLISH, HINDI, HINGLISH }
    private HindiQuestions() {}
    private static boolean any(String q,String... terms) {
        for(String term:terms)if(q.contains(term))return true;
        return false;
    }
    static Language language(String question) {
        if(question==null)return Language.ENGLISH;
        if(question.codePoints().anyMatch(c->c>=0x0900&&c<=0x097f))return Language.HINDI;
        String q=question.toLowerCase(Locale.ROOT);
        return Pattern.compile("\\b(ab|kya|kaun|konsi|kaunsi|kaunse|kitne|kitna|kitni|kiski|kiska|kisne|khel|raha|rahi|rha|rhi|genda?ba[az]*i|ballebaaz|jeetega|jeetegi|wicket.*liye)\\b")
                .matcher(q).find()?Language.HINGLISH:Language.ENGLISH;
    }
    static boolean prediction(String question) {
        String q=question.toLowerCase(Locale.ROOT);
        return any(q,"जीत","हारेंगे","हारेगा","हारेगी","भविष्य","अनुमान","अगला","अगली","लेगा","लेगी",
                "jeet","harega","haregi","haar jay","agla","agli","lega","legi","predict","prediction","will win","who wins","next");
    }
    static boolean matchRelated(String question) {
        return any(question.toLowerCase(Locale.ROOT),"मैच","टीम","स्कोर","विकेट","रन","बल्लेबाज","गेंदबाज",
                "मैच","ओवर","लक्ष्य","टारगेट","match","team","score","wicket","run","batting","bowling","batsman","bowler","target","over");
    }
    static AskService.Choice resolve(String question) {
        String q=question.toLowerCase(Locale.ROOT).replaceAll("\\s+"," ");
        if(prediction(q))return null;
        boolean target=any(q,"target","टारगेट","लक्ष्य");
        boolean over=any(q,"over","ovar","ओवर");
        if(any(q,"chahiye","chahie","चाहिए") && any(q,"run","रन"))return choice("RUNS_NEEDED");
        if(target&&over)return choice("MATCH_PROGRESS");
        if(target)return choice("TARGET");
        if(over && any(q,"konsa","konsi","kaunsa","kaunsi","kitne","kitna","chal","hua","hue","कौन","कितने","कितना","चल","हुआ","हुए"))
            return choice("CURRENT_OVER");
        boolean team=any(q,"टीम","team","दल","kiski batting","kiski bowling");
        boolean bowl=any(q,"गेंदबाज","गेंदबाज़","गेंदबाजी","गेंदबाज़ी","गेंद डाल","बॉलिंग","bowling","bowler","genda","gendba","balling","boling","ball daal","ball dal");
        boolean bat=any(q,"बल्लेबाज","बल्लेबाज़","बल्लेबाजी","बल्लेबाज़ी","बैटिंग","बल्ला","batting","batsman","batter","balleba","batting","khel","खेल");
        boolean top=any(q,"सबसे ज्यादा","सबसे ज़्यादा","सबसे अधिक","टॉप","sabse zyada","sabse jyada","sabse adhik","top","highest");
        boolean wicket=any(q,"विकेट","wicket");
        if(top&&wicket)return choice("TOP_WICKET_TAKER");
        if(top&&any(q,"रन","स्कोर","run","scorer","बल्लेबाज","batsman","batter"))return choice("TOP_SCORER");
        if(team&&bowl&&bat)return choice("TEAMS_IN_PLAY");
        if(team&&bowl)return choice("BOWLING_TEAM");
        if(team&&bat)return choice("BATTING_TEAM");
        if(wicket&&any(q,"कितने","kitne","kitna","गिरे","gire","fallen"))return choice("WICKETS_COUNT");
        if(bowl)return choice("CURRENT_BOWLER");
        if(bat)return choice("CURRENT_BATTERS");
        if(any(q,"स्कोर","score","रन","run"))return choice("SCORE");
        return null;
    }
    private static AskService.Choice choice(String intent) { return new AskService.Choice(intent,Map.of()); }
    static AskService.Answer localize(AskService.Answer answer,Language language) {
        if(language==Language.ENGLISH)return answer;
        boolean hi=language==Language.HINDI;
        if(!answer.grounded())return new AskService.Answer(hi
                ?"मेरे पास इसका जवाब देने के लिए पर्याप्त मैच जानकारी नहीं है।"
                :"Mere paas iska jawab dene ke liye kaafi match ki jaankari nahi hai.",false);
        String s=answer.answer();
        s=s.replace("No chase target has been set in this innings.",hi?"इस पारी में अभी लक्ष्य तय नहीं है।":"Is innings mein abhi target set nahi hua hai.")
                .replace("Target: ",hi?"लक्ष्य: ":"Target: ")
                .replace(" Current over: ",hi?" मौजूदा ओवर: ":" Abhi over: ")
                .replace("Current over: ",hi?"मौजूदा ओवर: ":"Abhi over: ")
                .replace(" overs completed)",hi?" ओवर पूरे)":" overs complete)")
                .replace("Innings complete: 20.0 overs bowled.",hi?"पारी पूरी: 20.0 ओवर।":"Innings poori: 20.0 overs.");
        if(answer.answer().startsWith("Target: ") && hi)s=s.replace(" runs."," रन।");
        Matcher needed=Pattern.compile("Need (\\d+) runs from (\\d+) balls\\.").matcher(s);
        if(needed.matches())s=hi?needed.group(2)+" गेंदों में "+needed.group(1)+" रन चाहिए।"
                :needed.group(2)+" balls mein "+needed.group(1)+" runs chahiye.";
        String[][] labels={
            {"At the crease: ","क्रीज़ पर: ","Crease par: "},
            {"Current bowler: ","अभी गेंदबाज: ","Abhi bowler: "},
            {"Batting team: ","बल्लेबाजी टीम: ","Batting team: "},
            {"Bowling team: ","गेंदबाजी टीम: ","Bowling team: "},
            {"Batting: ","बल्लेबाजी: ","Batting: "},
            {"Top scorer: ","सबसे ज्यादा रन: ","Sabse zyada runs: "},
            {"Top wicket taker: ","सबसे ज्यादा विकेट: ","Sabse zyada wickets: "},
            {"Score: ","स्कोर: ","Score: "},
            {"Wickets: ","विकेट: ","Wickets: "},
            {"On strike: ","स्ट्राइक पर: ","Strike par: "}
        };
        if(s.startsWith("Bowling: "))s=(hi?"गेंदबाजी: ":"Bowling: ")+s.substring(9);
        else for(String[] label:labels)if(s.startsWith(label[0])) {
            s=(hi?label[1]:label[2])+s.substring(label[0].length()); break;
        }
        if(answer.answer().startsWith("At the crease: "))s=s.replace(" and ",hi?" और ":" aur ");
        if(answer.answer().startsWith("Batting: "))s=s.replace(". Bowling: ",hi?". गेंदबाजी: ":". Bowling: ");
        if(answer.answer().startsWith("Score: "))s=s.replace(" in ",hi?" में ":" mein ").replace(" overs.",hi?" ओवर।":" overs.");
        if(answer.answer().startsWith("Top scorer: ")||answer.answer().startsWith("Top wicket taker: "))
            s=s.replace(" each.",hi?" प्रत्येक।":" har ek.");
        if(answer.answer().equals("No batter has scored yet."))s=hi?"अभी कोई रन दर्ज नहीं हुआ है।":"Abhi koi run darj nahi hua hai.";
        if(answer.answer().startsWith("No wickets recorded")||answer.answer().startsWith("No wickets credited"))
            s=hi?"गेंदबाज के खाते में अभी कोई विकेट दर्ज नहीं है।":"Bowler ke naam abhi koi wicket darj nahi hai.";
        return new AskService.Answer(s,true);
    }
}
