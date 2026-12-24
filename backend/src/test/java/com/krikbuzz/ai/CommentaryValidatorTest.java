package com.krikbuzz.ai;
import static org.junit.jupiter.api.Assertions.*;
import com.krikbuzz.match.BallEntity;
import org.junit.jupiter.api.Test;
class CommentaryValidatorTest {
 private final CommentaryValidator validator=new CommentaryValidator();
 private BallEntity four(){BallEntity b=new BallEntity();b.seq=10;b.game=1;b.innings=1;b.overNo=2;b.ballInOver=4;b.striker="A. Rao";b.nonStriker="V. Iyer";b.bowler="M. Khan";b.runsBat=4;b.runsTotal=24;b.wicketsTotal=1;b.legalBallsTotal=16;return b;}
 @Test void rejectsInventedNumbersAndNames(){assertTrue(validator.validate(four(),"A. Rao finds the gap for 9.").isEmpty());assertTrue(validator.validate(four(),"A. Rao is out, Rohit takes the catch.").isEmpty());}
 @Test void acceptsGroundedOutcomeText(){assertEquals("A. Rao finds the boundary.",validator.validate(four(),"A. Rao finds the boundary.").orElseThrow());assertTrue(validator.validate(four(),"SIX! Sent over the boundary.").isEmpty());}
}
