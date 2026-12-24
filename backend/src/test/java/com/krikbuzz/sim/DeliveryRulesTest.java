package com.krikbuzz.sim;
import static org.junit.jupiter.api.Assertions.*; import org.junit.jupiter.api.Test;
class DeliveryRulesTest {
 @Test void oversAreOneBasedAndExtrasDoNotAdvanceLegalBall(){assertEquals(1,DeliveryRules.over(0));assertEquals(1,DeliveryRules.over(5));assertEquals(2,DeliveryRules.over(6));assertEquals(6,DeliveryRules.ballInOver(5));assertEquals(1,DeliveryRules.ballInOver(6));var wide=DeliveryRules.outcome(0);var noBall=DeliveryRules.outcome(1);assertFalse(wide.legal());assertEquals("wide",wide.extraType());assertFalse(noBall.legal());assertEquals("no-ball",noBall.extraType());}
 @Test void strikeRotatesOnOddRunsAndOverEnd(){assertTrue(DeliveryRules.rotates(1,true,1));assertFalse(DeliveryRules.rotates(2,true,2));assertTrue(DeliveryRules.rotates(0,true,6));assertFalse(DeliveryRules.rotates(0,false,6));}
 @Test void inningsEndsAtWicketsOversOrTarget(){assertTrue(DeliveryRules.inningsEnded(10,0,0,null));assertTrue(DeliveryRules.inningsEnded(0,120,0,null));assertTrue(DeliveryRules.inningsEnded(0,10,100,100));assertFalse(DeliveryRules.inningsEnded(9,119,99,100));}
}
