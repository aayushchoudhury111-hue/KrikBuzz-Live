ALTER TABLE matches ADD COLUMN venue_name VARCHAR(255) NULL;
ALTER TABLE matches ADD COLUMN stadium_type VARCHAR(255) NULL;
UPDATE matches SET venue_name = 'Meteors Cricket Ground, Mumbai', stadium_type = 'Open-air cricket ground' WHERE id = 'demo';
