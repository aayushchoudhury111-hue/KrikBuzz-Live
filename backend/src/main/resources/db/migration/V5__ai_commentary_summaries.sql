ALTER TABLE balls ADD COLUMN commentary_source VARCHAR(16) NOT NULL DEFAULT 'template';
CREATE TABLE innings_summaries (match_id VARCHAR(64) NOT NULL, game INT NOT NULL, innings INT NOT NULL, text VARCHAR(2000) NOT NULL, highlights JSON NOT NULL, created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY(match_id,game,innings), FOREIGN KEY(match_id) REFERENCES matches(id));
