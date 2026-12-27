package com.krikbuzz.match;

import jakarta.persistence.*;
import java.time.Instant;

@Entity @Table(name="balls") @IdClass(BallKey.class)
public class BallEntity {
    @Id @Column(name="match_id") public String matchId;
    @Id public long seq;
    public int game, innings;
    @Column(name="over_no") public int overNo;
    @Column(name="ball_in_over") public int ballInOver;
    public String striker;
    @Column(name="non_striker") public String nonStriker;
    public String bowler;
    @Column(name="runs_bat") public int runsBat;
    public int extras;
    @Column(name="extra_type") public String extraType;
    public boolean legal;
    @Column(name="wicket_type") public String wicketType;
    @Column(name="player_out") public String playerOut;
    @Column(name="runs_total") public int runsTotal;
    @Column(name="wickets_total") public int wicketsTotal;
    @Column(name="legal_balls_total") public int legalBallsTotal;
    public Integer target;
    public String commentary;
    @Column(name="commentary_source",nullable=false) public String commentarySource="template";
    @Column(name="created_at") public Instant createdAt=Instant.now();
    @Column(name="next_game") public Integer nextGame;
    @Column(name="next_innings") public Integer nextInnings;
    @Column(name="next_striker") public String nextStriker;
    @Column(name="next_non_striker") public String nextNonStriker;
    @Column(name="next_bowler") public String nextBowler;
    @Column(name="next_target") public Integer nextTarget;
    @Column(name="next_runs") public Integer nextRuns;
    @Column(name="next_wickets") public Integer nextWickets;
    @Column(name="next_legal_balls") public Integer nextLegalBalls;

    public void recordStateAfter(MatchState s) {
        nextGame=s.game; nextInnings=s.innings; nextStriker=s.striker;
        nextNonStriker=s.nonStriker; nextBowler=s.bowler; nextTarget=s.target;
        nextRuns=s.runs; nextWickets=s.wickets; nextLegalBalls=s.legalBalls;
    }
}
