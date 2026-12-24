package com.krikbuzz.match;
import java.util.*; import org.springframework.data.jpa.repository.JpaRepository;
public interface PredictionRepository extends JpaRepository<Prediction,Long>{Optional<Prediction> findByUserIdAndMatchIdAndGameAndInningsAndOverNo(Long u,String m,int g,int i,int o);List<Prediction> findByMatchIdAndGameAndInningsAndOverNo(String m,int g,int i,int o);List<Prediction> findByMatchId(String m);List<Prediction> findByMatchIdAndGame(String m,int g);}
