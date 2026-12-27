package com.krikbuzz.push;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class PushStore {
    public record Subscription(String hash,String endpoint,String p256dh,String auth) {}
    private final JdbcTemplate jdbc;
    public PushStore(JdbcTemplate jdbc) { this.jdbc=jdbc; }

    public void save(long user,Subscription s) {
        jdbc.update("""
            INSERT INTO push_subscriptions(endpoint_hash,user_id,endpoint,p256dh,auth_secret)
            VALUES (?,?,?,?,?) ON DUPLICATE KEY UPDATE user_id=VALUES(user_id),
            endpoint=VALUES(endpoint),p256dh=VALUES(p256dh),auth_secret=VALUES(auth_secret)
            """,s.hash(),user,s.endpoint(),s.p256dh(),s.auth());
    }
    public void remove(long user,String hash) {
        jdbc.update("DELETE FROM push_subscriptions WHERE user_id=? AND endpoint_hash=?",user,hash);
    }
    public int count(long user) {
        Integer n=jdbc.queryForObject("SELECT COUNT(*) FROM push_subscriptions WHERE user_id=?",Integer.class,user);
        return n==null ? 0 : n;
    }
    public boolean owns(long user,String hash) {
        Integer n=jdbc.queryForObject("SELECT COUNT(*) FROM push_subscriptions WHERE user_id=? AND endpoint_hash=?",
                Integer.class,user,hash);
        return n!=null && n>0;
    }
    public void expired(String hash) {
        jdbc.update("DELETE FROM push_subscriptions WHERE endpoint_hash=?",hash);
    }
    public boolean claim(String match,long seq) {
        return jdbc.update("INSERT IGNORE INTO push_wicket_events(match_id,seq) VALUES (?,?)",match,seq)==1;
    }
    public List<Subscription> all() {
        return jdbc.query("SELECT endpoint_hash,endpoint,p256dh,auth_secret FROM push_subscriptions",
                (rs,n)->new Subscription(rs.getString(1),rs.getString(2),rs.getString(3),rs.getString(4)));
    }
}
