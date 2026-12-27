package com.krikbuzz.match;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
public interface BallRepository extends JpaRepository<BallEntity,BallKey> {
 List<BallEntity> findByMatchIdAndSeqGreaterThanOrderBySeqAsc(String matchId,long seq);
 List<BallEntity> findByMatchIdAndGameAndInningsAndOverNoOrderBySeqAsc(String matchId,int game,int innings,int overNo);
 List<BallEntity> findByMatchIdAndGameAndInningsOrderBySeqAsc(String matchId,int game,int innings);
 List<BallEntity> findByMatchIdAndGameOrderBySeqAsc(String matchId,int game);
 List<BallEntity> findByMatchIdAndSeqInOrderBySeqAsc(String matchId,Collection<Long> seqs);
 List<BallEntity> findTop20ByMatchIdOrderBySeqDesc(String matchId);
 List<BallEntity> findTop12ByMatchIdOrderBySeqDesc(String matchId);
 List<BallEntity> findTop48ByMatchIdOrderBySeqDesc(String matchId);
 List<BallEntity> findTop48ByMatchIdAndCommentarySourceOrderBySeqAsc(String matchId,String source);
 List<BallEntity> findTop48ByMatchIdAndCommentarySourceOrderBySeqDesc(String matchId,String source);
 List<BallEntity> findTop6ByCommentarySourceOrderBySeqAsc(String source);
 BallEntity findTopByMatchIdOrderBySeqDesc(String matchId);
 BallEntity findTopByMatchIdAndGameAndInningsOrderBySeqDesc(String matchId,int game,int innings);
 @Modifying @Transactional
 @Query("update BallEntity b set b.commentary=:text, b.commentarySource='ai' where b.matchId=:match and b.seq=:seq and b.commentarySource<>'ai'")
 int updateCommentary(@Param("match") String match,@Param("seq") long seq,@Param("text") String text);
}
