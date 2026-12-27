package com.krikbuzz.ai;

import com.krikbuzz.match.*;
import com.krikbuzz.realtime.LiveHub;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CommentaryWorkerTest {
    private BallEntity ball(long seq, int runs) {
        BallEntity b = new BallEntity();
        b.seq = seq; b.game = 1; b.innings = 1; b.overNo = 1; b.ballInOver = (int) seq;
        b.striker = "A. Rao"; b.nonStriker = "V. Iyer"; b.bowler = "M. Khan";
        b.runsBat = runs; b.runsTotal = runs; b.legal = true;
        return b;
    }
    @Test void noConnectedClientDoesNotCallTheModel() {
        var balls = mock(BallRepository.class);
        var llm = mock(LlmClient.class);
        var hub = mock(LiveHub.class);
        var worker = new CommentaryWorker(balls, llm, new CommentaryValidator(), hub,
                new ObjectMapper(), new LlmBudget(null, false));
        worker.process();
        verifyNoInteractions(balls, llm);
    }
    @Test void validatesEachLineAndLeavesInvalidBallsAsTemplates() {
        var balls = mock(BallRepository.class);
        var llm = mock(LlmClient.class);
        var hub = mock(LiveHub.class);
        when(hub.hasClients("demo")).thenReturn(true);
        when(llm.available(LlmClient.Purpose.COMMENTARY)).thenReturn(true);
        when(balls.findTop48ByMatchIdAndCommentarySourceOrderBySeqDesc("demo","template")).thenReturn(List.of(ball(2, 0), ball(1, 4)));
        when(llm.complete(eq(LlmClient.Purpose.COMMENTARY), anyString(), anyString(), any()))
                .thenReturn(Optional.of("Here are the lines:\n```json\n[{\"seq\":1,\"text\":\"A. Rao finds the boundary.\"}," +
                        "{\"seq\":2,\"text\":\"A. Rao hits six.\"}]\n```\nDone."));
        when(balls.updateCommentary("demo", 1, "A. Rao finds the boundary.")).thenReturn(1);
        var worker = new CommentaryWorker(balls, llm, new CommentaryValidator(), hub,
                new ObjectMapper(), new LlmBudget(null, false));
        worker.process();
        verify(balls).updateCommentary("demo", 1, "A. Rao finds the boundary.");
        verify(balls, never()).updateCommentary(eq("demo"), eq(2L), anyString());
    }
    @Test void failedBatchRemainsEligibleForTheNextAttempt() {
        var balls=mock(BallRepository.class);
        var llm=mock(LlmClient.class);
        var hub=mock(LiveHub.class);
        var budget=mock(LlmBudget.class);
        when(hub.hasClients("demo")).thenReturn(true);
        when(llm.available(LlmClient.Purpose.COMMENTARY)).thenReturn(true);
        when(balls.findTop48ByMatchIdAndCommentarySourceOrderBySeqDesc("demo","template")).thenReturn(List.of(ball(1,4)));
        when(budget.reserveCommentary(1)).thenReturn(0L,1L);
        when(llm.complete(eq(LlmClient.Purpose.COMMENTARY),anyString(),anyString(),any()))
                .thenReturn(Optional.empty(),Optional.of("[{\"seq\":1,\"text\":\"A. Rao finds the boundary.\"}]"));
        var first=new CommentaryWorker(balls,llm,new CommentaryValidator(),hub,new ObjectMapper(),budget);
        var second=new CommentaryWorker(balls,llm,new CommentaryValidator(),hub,new ObjectMapper(),budget);
        first.process(); second.process();
        verify(balls).updateCommentary("demo",1,"A. Rao finds the boundary.");
    }
}
