package com.krikbuzz.match;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

class MatchStateRepositoryQueryTest {
    @Test
    void lockedUsesNativeSqlWithPlainForUpdate() throws Exception {
        var method = MatchStateRepository.class.getMethod("locked", String.class);
        var query = method.getAnnotation(Query.class);

        assertTrue(query.nativeQuery());
        assertEquals("SELECT * FROM MATCH_STATE WHERE MATCH_ID = :ID FOR UPDATE",
                query.value().trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT));
        assertFalse(method.isAnnotationPresent(Lock.class));
    }
}
