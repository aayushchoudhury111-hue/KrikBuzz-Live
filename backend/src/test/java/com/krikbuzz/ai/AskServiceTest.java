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
    @Test void answersTargetAndCurrentOverWithoutCallingTheModelOrFetchingBalls() {
        assertEquals("No chase target has been set in this innings.",service.ask("demo","a","What is the target?").answer());
        state.innings=2; state.target=171; state.runs=128; state.legalBalls=88;
        assertEquals("Target: 171 runs.",service.ask("demo","b","What's the target?").answer());
        assertEquals("Current over: 15 (14.4 overs completed).",service.ask("demo","c","What is the current over?").answer());
        assertEquals("Target: 171 runs. Current over: 15 (14.4 overs completed).",
                service.ask("demo","d","What is the target and what is the current over?").answer());
        assertEquals("Need 43 runs from 32 balls.",service.ask("demo","e","How many runs are needed to win?").answer());
        state.legalBalls=90;
        assertEquals("Current over: 16 (15.0 overs completed).",service.ask("demo","f","Which over are we in?").answer());
        verifyNoInteractions(balls);
    }
    @Test void contributionUsesStoredDeliveries() {
        BallEntity b=new BallEntity(); b.innings=1; b.striker="Asha"; b.nonStriker="Bela"; b.bowler="Chandra"; b.runsBat=6;
        when(balls.findByMatchIdAndGameOrderBySeqAsc("demo",1)).thenReturn(List.of(b));
        var answer=service.ask("demo","fan","Which batsman has contributed the most?");
        assertTrue(answer.grounded()); assertTrue(answer.answer().contains("Asha, 6"));
    }
    @Test void onlyTiesUseEach() {
        BallEntity a=new BallEntity(); a.innings=1; a.striker="Asha"; a.bowler="M. Khan";
        a.runsBat=6; a.wicketType="bowled";
        BallEntity b=new BallEntity(); b.innings=1; b.striker="Bela"; b.bowler="N. Shah";
        b.runsBat=4;
        when(balls.findByMatchIdAndGameOrderBySeqAsc("demo",1)).thenReturn(List.of(a,b));
        assertEquals("Top scorer: Asha, 6.",service.ask("demo","a","Who is the top scorer?").answer());
        assertEquals("Top wicket taker: M. Khan, 1.",service.ask("demo","b","Who has the most wickets?").answer());
        b.runsBat=6; b.wicketType="caught";
        assertTrue(service.ask("demo","c","Who is the top scorer?").answer().endsWith("each."));
        assertTrue(service.ask("demo","d","Who has the most wickets?").answer().endsWith("each."));
    }
    @Test void missingVenueIsNotInvented() {
        when(matches.findById("demo")).thenReturn(Optional.of(new MatchEntity("demo","Live","A","B","LIVE")));
        assertFalse(service.ask("demo","fan","Where is the match happening?").grounded());
    }
    @Test void answersRecordedRolesAndVenueDetails() {
        MatchEntity match=new MatchEntity("demo","Live","Mumbai Meteors","Delhi Dynamos","LIVE");
        match.teamACaptain="A. Rao"; match.teamBCaptain="N. Shah";
        match.teamAWicketkeeper="V. Iyer"; match.teamBWicketkeeper="K. Patel";
        match.venueName="Meteors Cricket Ground, Mumbai"; match.venueCity="Mumbai";
        match.stadiumType="Open-air cricket ground";
        when(matches.findById("demo")).thenReturn(Optional.of(match));
        assertTrue(service.ask("demo","a","Who is the captain?").answer().contains("N. Shah"));
        assertEquals("Delhi Dynamos wicketkeeper: K. Patel.",
                service.ask("demo","b","Who is the wicket keeper of Delhi?").answer());
        assertEquals("Mumbai Meteors captain: A. Rao.",
                service.ask("demo","c","Who is the Mumbai Meteors captain?").answer());
        assertEquals("Venue city: Mumbai.",service.ask("demo","d","Where is the stadium?").answer());
        assertEquals("Stadium type: Open-air cricket ground.",
                service.ask("demo","e","What is the stadium type?").answer());
        assertTrue(service.ask("demo","f","Tell me about the stadium").answer().contains("Meteors Cricket Ground"));
        assertFalse(service.ask("demo","g","What is the stadium capacity?").grounded());
        assertFalse(service.ask("demo","h","Who is the captain of Australia?").grounded());
        assertFalse(service.ask("demo","i","Who will win?").grounded());
    }
    @Test void answersCurrentBattingAndBowlingTeamsForBothInnings() {
        MatchEntity match=new MatchEntity("demo","Live","Mumbai Meteors","Delhi Dynamos","LIVE");
        when(matches.findById("demo")).thenReturn(Optional.of(match));
        assertEquals("At the crease: A. Rao and V. Iyer.",
                service.ask("demo","a","Who is batting right now?").answer());
        assertEquals("Batting team: Mumbai Meteors.",
                service.ask("demo","b","Which team is batting right now?").answer());
        assertEquals("Bowling team: Delhi Dynamos.",
                service.ask("demo","c","Which team is bowling?").answer());
        state.innings=2;
        assertEquals("Batting: Delhi Dynamos. Bowling: Mumbai Meteors.",
                service.ask("demo","d","Which team is batting and which team is bowling?").answer());
        assertEquals("At the crease: A. Rao and V. Iyer.",
                service.ask("demo","e","Who is the current batsman?").answer());
    }
    @Test void answersHindiAndHinglishFromStoredTeams() {
        MatchEntity match=new MatchEntity("demo","Live","Mumbai Meteors","Delhi Dynamos","LIVE");
        when(matches.findById("demo")).thenReturn(Optional.of(match));
        var hindi=service.ask("demo","a","अब कौन सी टीम खेल रही है");
        assertTrue(hindi.grounded());
        assertTrue(hindi.answer().contains("Mumbai Meteors"));
        state.innings=2;
        var hinglish=service.ask("demo","b","ab konsi team khel rhi hai");
        assertTrue(hinglish.grounded());
        assertTrue(hinglish.answer().contains("Delhi Dynamos"));
        assertFalse(service.ask("demo","c","kaun jeetega").grounded());
        assertFalse(service.ask("demo","d","कौन जीतेगा").grounded());
    }
}
