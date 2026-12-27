ALTER TABLE balls ADD COLUMN next_game INT NULL,
    ADD COLUMN next_innings INT NULL,
    ADD COLUMN next_striker VARCHAR(255) NULL,
    ADD COLUMN next_non_striker VARCHAR(255) NULL,
    ADD COLUMN next_bowler VARCHAR(255) NULL,
    ADD COLUMN next_target INT NULL,
    ADD COLUMN next_runs INT NULL,
    ADD COLUMN next_wickets INT NULL,
    ADD COLUMN next_legal_balls INT NULL;
