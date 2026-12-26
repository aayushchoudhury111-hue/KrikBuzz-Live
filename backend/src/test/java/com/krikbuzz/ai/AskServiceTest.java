package com.krikbuzz.ai;

import com.krikbuzz.match.*;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AskServiceTest {
    private MatchRepository matches;
    private MatchStateRepository states;
    private BallRepository balls;
    private MatchState state;
    private AskService service;
    @BeforeEach void setup() {
        matches=mock(MatchRepository.class); states=mock(MatchStateRepository.class); balls=mock(BallRepository.class);
        state=new MatchState("demo"); state.runs=37; state.wickets=2; state.legalBalls=30;
        when(matches.existsById("demo")).thenReturn(true);
        when(states.findById("demo")).thenReturn(Optional.of(state));
        when(balls.findByMatchIdAndGameOrderBySeqAsc("demo",1)).thenReturn(List.of());
        service=new AskService(matches,states,balls);
    }
    @Test void answersSupportedQuestionsFromState() {
        assertEquals(new AskService.Answer("Score: 37/2 in 5.0 overs.",true),service.ask("demo","fan","What is the score?"));
        assertEquals("At the crease: A. Rao and V. Iyer.",service.ask("demo","fan","Who are the current batters?").answer());
        assertEquals("Current bowler: M. Khan.",service.ask("demo","fan","Who is the current bowler?").answer());
        assertEquals("Run rate: 7.40.",service.ask("demo","fan","What is the current run rate?").answer());
        verifyNoInteractions(balls);
    }
    @Test void unrelatedQuestionsNeverBecomeMatchAnswers() {
        for(String question:List.of("Are u able to understand what i am asking?",
                "What is your score at understanding me?", "Who will win?", "Tell me a story about cricket")) {
            var answer=service.ask("demo","fan",question);
            assertFalse(answer.grounded(),question);
            assertFalse(answer.answer().contains("Score:"),question);
        }
    }
    @Test void contributionUsesStoredDeliveries() {
        BallEntity b=new BallEntity(); b.innings=1; b.striker="Asha"; b.nonStriker="Bela"; b.bowler="Chandra"; b.runsBat=6;
        when(balls.findByMatchIdAndGameOrderBySeqAsc("demo",1)).thenReturn(List.of(b));
        var answer=service.ask("demo","fan","Which batsman has contributed the most?");
        assertTrue(answer.grounded()); assertTrue(answer.answer().contains("Asha, 6"));
    }
    @Test void missingVenueIsNotInvented() {
        when(matches.findById("demo")).thenReturn(Optional.of(new MatchEntity("demo","Live","A","B","LIVE")));
        assertFalse(service.ask("demo","fan","Where is the match happening?").grounded());
    }
}
