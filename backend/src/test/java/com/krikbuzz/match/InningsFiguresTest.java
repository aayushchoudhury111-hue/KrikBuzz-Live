package com.krikbuzz.match;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class InningsFiguresTest {
    @Test
    void retainsDismissedBattersAfterReplacementEnters() {
        BallEntity dismissal = ball("Asha", "Bela", "Chandra", 0, 0, null, true, "caught");
        BallEntity next = ball("Nina", "Bela", "Chandra", 4, 0, null, true, null);
        assertEquals(List.of(new InningsFigures.Batter("Asha", 0, 1, 0, 0),
                new InningsFigures.Batter("Bela", 0, 0, 0, 0),
                new InningsFigures.Batter("Nina", 4, 1, 1, 0)), InningsFigures.batting(List.of(dismissal, next)));
    }

    @Test
    void computesCurrentInningsBattingAndBowlingFigures() {
        BallEntity four = ball("Asha", "Bela", "Chandra", 4, 0, null, true, null);
        BallEntity wide = ball("Asha", "Bela", "Chandra", 0, 1, "wide", false, null);
        BallEntity runOut = ball("Bela", "Asha", "Chandra", 1, 0, null, true, "run out");
        BallEntity wicket = ball("Bela", "Asha", "Deepak", 6, 0, null, true, "bowled");
        List<BallEntity> deliveries = List.of(four, wide, runOut, wicket);

        assertEquals(new InningsFigures.Batter("Asha", 4, 1, 1, 0), InningsFigures.batting(deliveries).get(0));
        assertEquals(new InningsFigures.Batter("Bela", 7, 2, 0, 1), InningsFigures.batting(deliveries).get(1));
        assertEquals(new InningsFigures.Bowler("Chandra", "0.2", 2, 6, 0), InningsFigures.bowling(deliveries).get(0));
        assertEquals(new InningsFigures.Bowler("Deepak", "0.1", 1, 6, 1), InningsFigures.bowling(deliveries).get(1));
    }

    private BallEntity ball(String striker, String nonStriker, String bowler, int runs, int extras,
                            String extraType, boolean legal, String wicket) {
        BallEntity ball = new BallEntity();
        ball.striker = striker;
        ball.nonStriker = nonStriker;
        ball.bowler = bowler;
        ball.runsBat = runs;
        ball.extras = extras;
        ball.extraType = extraType;
        ball.legal = legal;
        ball.wicketType = wicket;
        return ball;
    }
}
