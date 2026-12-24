package com.krikbuzz.match;
import static org.junit.jupiter.api.Assertions.*; import org.junit.jupiter.api.Test;
class PredictionScoringTest {
 @Test void mapsRunsIntoInclusiveBuckets(){assertEquals("0-5",PredictionService.bucketFor(0));assertEquals("0-5",PredictionService.bucketFor(5));assertEquals("6-10",PredictionService.bucketFor(6));assertEquals("6-10",PredictionService.bucketFor(10));assertEquals("11+",PredictionService.bucketFor(11));}
 @Test void awardsExactAdjacentAndMissScores(){assertEquals(10,PredictionService.pointsFor("6-10","6-10"));assertEquals(3,PredictionService.pointsFor("0-5","6-10"));assertEquals(0,PredictionService.pointsFor("0-5","11+"));}
}
