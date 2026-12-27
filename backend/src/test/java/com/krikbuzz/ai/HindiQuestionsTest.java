package com.krikbuzz.ai;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HindiQuestionsTest {
    @Test void mapsHindiAndRomanisedQuestions() {
        String[][] cases={
            {"अब कौन सी टीम खेल रही है","BATTING_TEAM"},
            {"ab konsi team khel rhi hai","BATTING_TEAM"},
            {"कौन सी टीम गेंदबाजी कर रही है","BOWLING_TEAM"},
            {"ab kaun batting kar raha hai","CURRENT_BATTERS"},
            {"कौन गेंदबाजी कर रहा है","CURRENT_BOWLER"},
            {"score kya hai","SCORE"},
            {"सबसे ज्यादा रन किसने बनाए","TOP_SCORER"},
            {"sabse zyada wickets kisne liye","TOP_WICKET_TAKER"},
            {"कितने विकेट गिरे हैं","WICKETS_COUNT"},
            {"लक्ष्य कितना है","TARGET"},
            {"ab konsa over chal raha hai","CURRENT_OVER"},
            {"kitne run chahiye","RUNS_NEEDED"}
        };
        for(String[] pair:cases) {
            assertNotEquals(HindiQuestions.Language.ENGLISH,HindiQuestions.language(pair[0]));
            assertEquals(pair[1],HindiQuestions.resolve(pair[0]).intent(),pair[0]);
        }
    }
    @Test void refusesPredictionsAndPreservesNumbers() {
        assertTrue(HindiQuestions.prediction("kaun jeetega"));
        assertTrue(HindiQuestions.prediction("कौन जीतेगा"));
        var answer=HindiQuestions.localize(new AskService.Answer("Score: 37/2 in 5.0 overs.",true),
                HindiQuestions.Language.HINDI);
        assertTrue(answer.answer().contains("37/2"));
        assertTrue(answer.answer().contains("5.0"));
        var progress=HindiQuestions.localize(new AskService.Answer("Target: 171 runs. Current over: 15 (14.4 overs completed).",true),
                HindiQuestions.Language.HINDI);
        assertTrue(progress.answer().contains("171"));
        assertTrue(progress.answer().contains("14.4"));
        assertTrue(progress.answer().contains("मौजूदा ओवर"));
    }
}
