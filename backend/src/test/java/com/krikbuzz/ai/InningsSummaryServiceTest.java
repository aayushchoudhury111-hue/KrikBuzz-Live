package com.krikbuzz.ai;

import com.krikbuzz.match.*;
import com.krikbuzz.realtime.LiveHub;
import java.time.Duration;
import java.util.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class InningsSummaryServiceTest {
    private final ObjectMapper json=new ObjectMapper();
    private final LlmClient llm=mock(LlmClient.class);
    private final InningsSummaryService service=new InningsSummaryService(null,null,null,null,json,llm,new CommentaryValidator());

    private BallEntity ball() {
        BallEntity b=new BallEntity();
        b.innings=1; b.overNo=1; b.striker="A. Rao"; b.nonStriker="V. Iyer";
        b.bowler="M. Khan"; b.runsBat=4; b.runsTotal=4; b.legal=true; b.legalBallsTotal=1;
        return b;
    }
    private List<String> validLines() {
        return List.of("A. Rao made 4 runs from 1 ball. Innings score: 4/0.",
                "M. Khan took 0 wickets for 4 runs.", "Over 1 scored 4 runs.");
    }
    private List<String> orderedLines() {
        return List.of("Innings score: 4/0. A. Rao scored 4 runs from 1 ball.",
                "M. Khan took 0 wickets for 4 runs.", "Over 1 scored 4 runs.");
    }
    private void reply(String raw) {
        when(llm.available(LlmClient.Purpose.SUMMARY)).thenReturn(true);
        when(llm.complete(eq(LlmClient.Purpose.SUMMARY),anyString(),anyString(),any(Duration.class)))
                .thenReturn(Optional.of(raw));
    }
    private String response(List<String> lines) {
        return json.writeValueAsString(Map.of("summary",String.join(" ",lines),"highlights",lines));
    }
    @Test void acceptsValidAiAndUsesOnlyComputedFacts() {
        var lines=orderedLines();
        reply(response(lines));
        var result=service.summarize(List.of(ball()));
        assertEquals(lines,result.highlights());
        assertEquals(String.join(" ",lines),result.summary());
        assertEquals("ai",result.source());
        verify(llm,times(1)).complete(eq(LlmClient.Purpose.SUMMARY),anyString(),anyString(),any(Duration.class));
    }
    @Test void rejectsInventedNumberWrongPlayerAndUnknownNamePerLine() {
        for(String bad:List.of("M. Khan took 99 wickets for 4 runs.",
                "A. Rao took 0 wickets for 4 runs.", "S. Singh took 0 wickets for 4 runs.")) {
            var lines=new ArrayList<>(orderedLines());
            lines.set(1,bad);
            reply(response(lines));
            var result=service.summarize(List.of(ball()));
            assertEquals(InningsSummaryService.highlights(List.of(ball())).get(1),result.highlights().get(1));
            assertEquals(String.join(" ",InningsSummaryService.highlights(List.of(ball()))),result.summary());
        }
    }
    @Test void rejectsNumbersSwappedBetweenPlayersAndAnInventedSummary() {
        var b=ball();
        var lines=new ArrayList<>(orderedLines());
        lines.set(0,"Innings score: 4/0. M. Khan scored 4 runs from 1 ball.");
        reply(response(lines));
        assertEquals(InningsSummaryService.highlights(List.of(b)).getFirst(),service.summarize(List.of(b)).highlights().getFirst());
        reply(json.writeValueAsString(Map.of("summary","A. Rao took 99 wickets.","highlights",orderedLines())));
        assertEquals(String.join(" ",InningsSummaryService.highlights(List.of(b))),service.summarize(List.of(b)).summary());
    }
    @Test void malformedJsonAndNoProviderUseComputedText() {
        reply("{broken");
        var expected=InningsSummaryService.highlights(List.of(ball()));
        assertEquals(expected,service.summarize(List.of(ball())).highlights());
        reset(llm);
        assertEquals(expected,service.summarize(List.of(ball())).highlights());
        verify(llm,never()).complete(any(),anyString(),anyString(),any());
    }
    @Test void liveAndCompletedFallbacksHaveThreeHighlightsWithoutCallingAProvider() {
        var result=service.computedHighlights(2,1,List.of(ball()));
        assertEquals(2,result.game());
        assertEquals(1,result.innings());
        assertEquals(3,result.highlights().size());
        assertEquals("computed",result.source());
        verifyNoInteractions(llm);
    }
    @Test void repeatedGenerationDoesNotCallProvider() {
        var summaries=mock(InningsSummaryRepository.class);
        when(summaries.existsById(new InningsSummaryKey("demo",1,1))).thenReturn(true);
        var balls=mock(BallRepository.class);
        var hub=mock(LiveHub.class);
        var svc=new InningsSummaryService(balls,summaries,null,hub,json,llm,new CommentaryValidator());
        svc.generate("demo",1,1);
        verifyNoInteractions(balls,llm,hub);
    }
    @Test void acceptsSummaryWithMixedCaseTeamName() {
        var balls=mock(BallRepository.class);
        var matches=mock(MatchRepository.class);
        var summaries=mock(InningsSummaryRepository.class);
        var hub=mock(LiveHub.class);
        when(balls.findByMatchIdAndGameAndInningsOrderBySeqAsc("demo",1,1)).thenReturn(List.of(ball()));
        when(matches.findById("demo")).thenReturn(Optional.of(new MatchEntity("demo","Live","Mumbai Meteors","Delhi Dynamos","LIVE")));
        when(llm.available(LlmClient.Purpose.SUMMARY)).thenReturn(true);
        when(llm.complete(eq(LlmClient.Purpose.SUMMARY),anyString(),anyString(),any(Duration.class)))
                .thenAnswer(call->{
                    String[] facts=json.readValue((String)call.getArgument(2),String[].class);
                    return Optional.of(response(List.of(facts)));
                });
        new InningsSummaryService(balls,summaries,matches,hub,json,llm,new CommentaryValidator()).generate("demo",1,1);
        verify(summaries).updateResult(eq("demo"),eq(1),eq(1),contains("Mumbai Meteors"),anyString(),eq("ai"));
    }
    @Test void concurrentClaimPreventsDuplicateCall() {
        var summaries=mock(InningsSummaryRepository.class);
        var balls=mock(BallRepository.class);
        var matches=mock(MatchRepository.class);
        var hub=mock(LiveHub.class);
        when(balls.findByMatchIdAndGameAndInningsOrderBySeqAsc("demo",1,1)).thenReturn(List.of(ball()));
        when(summaries.claim(anyString(),anyInt(),anyInt(),anyString(),anyString()))
                .thenThrow(new org.springframework.dao.DataIntegrityViolationException("duplicate"));
        when(summaries.existsById(new InningsSummaryKey("demo",1,1))).thenReturn(false,true);
        new InningsSummaryService(balls,summaries,matches,hub,json,llm,new CommentaryValidator()).generate("demo",1,1);
        verifyNoInteractions(llm,hub);
    }
}
