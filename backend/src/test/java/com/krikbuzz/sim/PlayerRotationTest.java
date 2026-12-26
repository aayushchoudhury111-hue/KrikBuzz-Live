package com.krikbuzz.sim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import org.junit.jupiter.api.Test;

class PlayerRotationTest {
    @Test void bowlersNeverConsecutiveOvers() {
        String bowler = PlayerRotation.firstBowler();
        for (int over = 2; over <= 20; over++) {
            String next = PlayerRotation.nextBowler(bowler, over);
            assertNotEquals(bowler, next);
            bowler = next;
        }
        assertNotEquals("M. Khan", PlayerRotation.nextBowler("M. Khan", 2));
    }
    @Test void newBattersEnterAfterDismissals() {
        assertEquals("N. Shah", PlayerRotation.nextBatter(1));
        assertEquals("K. Patel", PlayerRotation.nextBatter(2));
    }
}
