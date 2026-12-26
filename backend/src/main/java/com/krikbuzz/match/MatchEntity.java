package com.krikbuzz.match;

import jakarta.persistence.*;

@Entity
@Table(name = "matches")
public class MatchEntity {
    @Id public String id;
    public String title;
    @Column(name = "team_a") public String teamA;
    @Column(name = "team_b") public String teamB;
    public String status;
    @Column(name = "venue_name") public String venueName;
    @Column(name = "stadium_type") public String stadiumType;
    @Column(name = "venue_city") public String venueCity;
    @Column(name = "team_a_captain") public String teamACaptain;
    @Column(name = "team_b_captain") public String teamBCaptain;
    @Column(name = "team_a_wicketkeeper") public String teamAWicketkeeper;
    @Column(name = "team_b_wicketkeeper") public String teamBWicketkeeper;

    protected MatchEntity() {}
    public MatchEntity(String id, String title, String a, String b, String status) {
        this.id = id;
        this.title = title;
        this.teamA = a;
        this.teamB = b;
        this.status = status;
    }
}
