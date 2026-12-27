package com.krikbuzz.sim;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ScheduleDelayTest {
    @Test void boundsActualScheduledDelay() throws Exception {
        assertEquals(3000,SimulatorService.scheduleDelay(9000));
        assertEquals(250,SimulatorService.scheduleDelay(0));
        assertEquals(2500,SimulatorService.scheduleDelay(2500));
        var scheduled=SimulatorService.class.getMethod("tick")
                .getAnnotation(org.springframework.scheduling.annotation.Scheduled.class);
        assertTrue(scheduled.fixedDelayString().contains("scheduleDelay"));
    }
}
