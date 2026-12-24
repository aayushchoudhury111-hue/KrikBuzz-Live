package com.krikbuzz.match;
import java.util.*; import org.springframework.data.jpa.repository.JpaRepository;
public interface ChatRepository extends JpaRepository<ChatMessage,Long>{List<ChatMessage> findTop50ByMatchIdAndStatusOrderByCreatedAtDesc(String matchId,String status);}
