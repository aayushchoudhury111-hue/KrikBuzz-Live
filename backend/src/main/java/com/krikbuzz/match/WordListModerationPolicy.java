package com.krikbuzz.match;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class WordListModerationPolicy implements ModerationPolicy {
    private static final String WORD = "[\\p{L}\\p{M}\\p{N}]";
    private static final String SEPARATOR = "[\\s*._#-]*";
    private static final List<String> ROOTS = List.of(
            "idiot", "moron", "bastard", "asshole", "fuck", "fck", "fuk", "shit",
            "bullshit", "motherfuck", "dumbfuck", "bitch", "cunt", "rape",
            "chutiya", "chutiye", "chutia", "chutiyaa", "madarchod", "behenchod",
            "bhenchod", "bahenchod", "gandu", "gaand", "bhosdike", "bhosdi",
            "bhosadike", "randi", "harami", "haramkhor");
    private static final String SUFFIX =
            "(?:s|es|ed|ing|in|er(?:s)?|ers|y|iya|iye|iyan|iyon)?";
    private static final Pattern ABUSE = Pattern.compile(
            "(?<!"+WORD+")(?:" + ROOTS.stream().map(WordListModerationPolicy::spaced)
                    .collect(Collectors.joining("|")) + ")" + SUFFIX + "(?!"+WORD+")",
            Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern SHORT = Pattern.compile(
            "(?<!"+WORD+")(?:bc|f[*#]+k(?:ing|ed|ers?|s)?)(?!"+WORD+")");
    private static final Pattern HINDI = Pattern.compile(
            "(?<!"+WORD+")(?:चूति(?:या|ये|यों)|चुति(?:या|ये|यों)|मादरचोद|मादरचोदों|"
            +"बहनचोद|भेंचोद|भेनचोद|गांडू|गाण्डू|गांड|भोसड़ीके|भोसडीके|भोसड़ी|"
            +"रंडी|हरामी|हरामखोर|कुत्ते|कुत्ता)(?!"+WORD+")");
    private static final Pattern THREAT = Pattern.compile(
            "(?<!"+WORD+")(?:i(?: will|'ll| am going to| gonna| am gonna) (?:kill|murder|hurt) you"
            +"|go (?:and )?die|kill yourself|i'll find you and (?:kill|hurt) you"
            +"|(?:main|mai) (?:tujhe|tumhe|tumko|tujhko) (?:maar|mar) (?:dunga|doonga|dungi)"
            +"|(?:तुझे|तुम्हें|तुमको) (?:मार दूँगा|मार दूंगा|मार डालूँगा)"
            +")(?!"+WORD+")");

    private static String spaced(String word) {
        return word.chars().mapToObj(c -> Pattern.quote(String.valueOf((char)c)))
                .collect(Collectors.joining(SEPARATOR));
    }

    @Override public boolean blocked(String text) {
        if (text == null || text.isBlank()) return false;
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT).replace('\u2019', '\'')
                .replaceAll("[\\p{Cf}]", "")
                .replace('@','a').replace('$','s')
                .replace('0','o').replace('1','i').replace('3','e')
                .replace('4','a').replace('5','s').replace('7','t')
                .replaceAll("\\s+", " ");
        return ABUSE.matcher(normalized).find() || SHORT.matcher(normalized).find()
                || HINDI.matcher(normalized).find() || THREAT.matcher(normalized).find();
    }
}
