package com.krikbuzz.match;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class WordListModerationPolicyTest {
    private final ModerationPolicy policy=new WordListModerationPolicy();

    @ParameterizedTest
    @ValueSource(strings={
            "you idiots", "fucking awful", "bullshit", "motherfucker", "f*ck", "fck", "fuk",
            "f**king", "f u c k", "b@stard", "bc", "I will kill you", "go die",
            "behenchod", "chutiye", "gandu", "bhosdike", "madarchod",
            "तुम चूतिया हो", "हरामी", "गांडू", "मैं तुम्हें मार दूंगा",
            "tu chutiya hai", "main tujhe maar dunga",
            "stupid", "loser", "scum", "trash player", "shut up", "fucker", "dickhead", "prick", "wanker",
            "fuuuuck", "i.d.i.o.t", "1d10t", "stup1d", "b!tch", "sh1t",
            "m@darchod", "bhenchod", "mc", "gaand", "lodu", "lawde", "kamina", "kutta", "saala", "bsdk",
            "मादरचोद", "बहनचोद", "भोसड़ीके", "कमीना", "कुत्ते", "रंडी",
            "kill yourself", "I will find you", "tujhe maar dunga"
    })
    void blocksAbuseAndThreats(String text) {
        assertTrue(policy.blocked(text),text);
    }

    @ParameterizedTest
    @ValueSource(strings={
            "he killed that bowling attack", "MC Mary Kom", "nightmare over",
            "grape", "Scunthorpe", "What a brilliant six from the opener",
            "He killed it with that shot", "Great bowling, bhai",
            "क्या शानदार चौका था", "बहुत अच्छी गेंदबाजी", "kya zabardast over tha",
            "ab kaun batting kar raha hai", "The score is 104/2"
    })
    void allowsCricketAndUnrelatedWords(String text) {
        assertFalse(policy.blocked(text),text);
    }
}
