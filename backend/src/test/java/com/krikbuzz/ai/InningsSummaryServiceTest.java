package com.krikbuzz.ai;

import com.krikbuzz.match.BallEntity;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class InningsSummaryServiceTest {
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
