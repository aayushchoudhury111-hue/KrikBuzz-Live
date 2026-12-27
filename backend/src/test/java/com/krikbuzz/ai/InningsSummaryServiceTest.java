package com.krikbuzz.ai;

import com.krikbuzz.match.BallEntity;
import java.util.List;
import java.util.Optional;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class InningsSummaryServiceTest {
    @Test void acceptsGroundedSummaryFromFencedReply() {
        BallEntity b=new BallEntity();
        b.innings=1; b.overNo=1; b.striker="A. Rao"; b.nonStriker="V. Iyer";
        b.bowler="M. Khan"; b.runsBat=4; b.runsTotal=4; b.legal=true;
        LlmClient llm=mock(LlmClient.class);
        when(llm.available(LlmClient.Purpose.SUMMARY)).thenReturn(true);
        when(llm.complete(eq(LlmClient.Purpose.SUMMARY),anyString(),anyString(),any(Duration.class)))
                .thenReturn(Optional.of("Summary:\n```json\n{\"highlights\":["
                        +"\"Score 4/0. A. Rao scored 4 runs from 1 balls.\","
                        +"\"M. Khan took 0 wickets for 4 runs.\","
                        +"\"Over 1 scored 4 runs.\"]}\n```"));
        var service=new InningsSummaryService(null,null,null,new ObjectMapper(),llm,new CommentaryValidator());
        assertEquals("Score 4/0. A. Rao scored 4 runs from 1 balls.",
                service.summarize(List.of(b)).getFirst());
    }
    @Test void rejectsInventedSummaryAndUsesFixedFallback() {
        BallEntity b=new BallEntity();
        b.innings=1; b.overNo=1; b.striker="A. Rao"; b.nonStriker="V. Iyer";
        b.bowler="M. Khan"; b.runsBat=4; b.runsTotal=4; b.legal=true;
        LlmClient llm=mock(LlmClient.class);
        when(llm.available(LlmClient.Purpose.SUMMARY)).thenReturn(true);
        when(llm.complete(eq(LlmClient.Purpose.SUMMARY),anyString(),anyString(),any(Duration.class)))
                .thenReturn(Optional.of("{\"highlights\":[\"A. Rao scored 99 runs\",\"fake\",\"fake\"]}"));
        var service=new InningsSummaryService(null,null,null,new ObjectMapper(),llm,new CommentaryValidator());
        assertEquals(InningsSummaryService.highlights(List.of(b)),service.summarize(List.of(b)));
        verify(llm).complete(eq(LlmClient.Purpose.SUMMARY),anyString(),anyString(),any(Duration.class));
    }
    @Test void summaryUsesRecordedNamesAndDigits() {
        BallEntity b = new BallEntity();
        b.innings = 1; b.overNo = 1; b.striker = "A. Rao"; b.nonStriker = "V. Iyer";
        b.bowler = "M. Khan"; b.runsBat = 4; b.runsTotal = 4;
        b.legal = true; b.legalBallsTotal = 1;
        var lines = InningsSummaryService.highlights(List.of(b));
        assertTrue(lines.getFirst().contains("4/0"));
        assertTrue(lines.getFirst().contains("A. Rao made 4 runs"));
        assertTrue(lines.get(1).contains("M. Khan"));
        assertTrue(lines.get(2).contains("1, 4 runs"));
    }
}
