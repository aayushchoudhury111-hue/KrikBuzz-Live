package com.krikbuzz.match;
import static org.junit.jupiter.api.Assertions.*; import org.junit.jupiter.api.Test;
class WordListModerationPolicyTest {
 private final ModerationPolicy policy=new WordListModerationPolicy();
 @Test void blocksAbuseWithCaseSpacingAndLeetspeak(){assertTrue(policy.blocked("YOU IDIOT"));assertTrue(policy.blocked("f u c k"));assertTrue(policy.blocked("b@stard"));assertTrue(policy.blocked("chutiya"));}
 @Test void allowsOrdinaryCricketLanguage(){assertFalse(policy.blocked("He killed that bowling attack"));assertFalse(policy.blocked("What a brilliant six from the opener"));}
}
