package com.krikbuzz.ai;
import java.util.List;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
public interface InningsSummaryRepository extends JpaRepository<InningsSummary,InningsSummaryKey>{
    List<InningsSummary> findByMatchIdAndGameOrderByInningsAsc(String matchId,int game);
    List<InningsSummary> findByMatchIdAndGameBetweenOrderByGameDescInningsAsc(String matchId,int first,int last);
    @Modifying @Transactional
    @Query(value="INSERT INTO innings_summaries (match_id,game,innings,text,highlights,summary_source) VALUES (:match,:game,:innings,:text,:highlights,'computed')",nativeQuery=true)
    int claim(@Param("match") String match,@Param("game") int game,@Param("innings") int innings,
              @Param("text") String text,@Param("highlights") String highlights);
    @Modifying @Transactional
    @Query(value="UPDATE innings_summaries SET text=:text, highlights=:highlights, summary_source=:source WHERE match_id=:match AND game=:game AND innings=:innings",nativeQuery=true)
    int updateResult(@Param("match") String match,@Param("game") int game,@Param("innings") int innings,
                     @Param("text") String text,@Param("highlights") String highlights,@Param("source") String source);
}
