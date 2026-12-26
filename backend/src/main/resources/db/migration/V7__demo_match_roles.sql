ALTER TABLE matches ADD COLUMN team_a_captain VARCHAR(255) NULL;
ALTER TABLE matches ADD COLUMN team_b_captain VARCHAR(255) NULL;
ALTER TABLE matches ADD COLUMN team_a_wicketkeeper VARCHAR(255) NULL;
ALTER TABLE matches ADD COLUMN team_b_wicketkeeper VARCHAR(255) NULL;
ALTER TABLE matches ADD COLUMN venue_city VARCHAR(255) NULL;
UPDATE matches SET team_a_captain = 'A. Rao', team_b_captain = 'N. Shah',
    team_a_wicketkeeper = 'V. Iyer', team_b_wicketkeeper = 'K. Patel', venue_city = 'Mumbai'
    WHERE id = 'demo';
