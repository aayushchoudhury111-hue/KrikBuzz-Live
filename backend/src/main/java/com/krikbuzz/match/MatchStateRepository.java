package com.krikbuzz.match;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MatchStateRepository extends JpaRepository<MatchState, String> {
    @Query(value = "SELECT * FROM match_state WHERE match_id = :id FOR UPDATE", nativeQuery = true)
    Optional<MatchState> locked(@Param("id") String id);
}
