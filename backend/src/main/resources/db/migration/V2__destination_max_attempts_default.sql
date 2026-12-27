-- V2: Align destinations.max_attempts default with demo retry profile (5 attempts)
ALTER TABLE destinations
    ALTER COLUMN max_attempts SET DEFAULT 5;
