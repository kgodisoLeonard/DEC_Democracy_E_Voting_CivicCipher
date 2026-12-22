CREATE TABLE IF NOT EXISTS dataset_metadata (
    singleton boolean PRIMARY KEY CHECK (singleton),
    mode text NOT NULL CHECK (mode IN ('generated','import')),
    key_fingerprint char(64) NOT NULL
);
CREATE TABLE IF NOT EXISTS voters (
    voter_key char(64) PRIMARY KEY,
    province text NOT NULL CHECK (province IN ('BALLOTIA','LIBERIA','VOTARA','FRANCHISIA')),
    voted boolean NOT NULL DEFAULT false
);
-- Non-destructive migration: preserve the existing roll and all historical ballots.
ALTER TABLE voters ADD COLUMN IF NOT EXISTS registered_at timestamptz;
CREATE INDEX IF NOT EXISTS voters_province_participation ON voters(province,voted);
CREATE TABLE IF NOT EXISTS accounts (
    account_key char(64) PRIMARY KEY,
    role text NOT NULL CHECK (role IN ('ANALYST','ADMIN')),
    password_hash text NOT NULL
);
CREATE TABLE IF NOT EXISTS sessions (
    digest char(64) PRIMARY KEY,
    role text NOT NULL CHECK (role IN ('VOTER','ANALYST','ADMIN')),
    subject_key char(64) NOT NULL,
    province text CHECK (province IN ('BALLOTIA','LIBERIA','VOTARA','FRANCHISIA')),
    expires_at timestamptz NOT NULL,
    CHECK ((role='VOTER' AND province IS NOT NULL) OR (role <> 'VOTER' AND province IS NULL))
);
CREATE INDEX IF NOT EXISTS sessions_expiry ON sessions(expires_at);
-- The ballot table intentionally has no voter ID/key, foreign key to the voter, or timestamp.
CREATE TABLE IF NOT EXISTS ballots (
    id uuid PRIMARY KEY,
    province text NOT NULL CHECK (province IN ('BALLOTIA','LIBERIA','VOTARA','FRANCHISIA')),
    party text NOT NULL CHECK (party IN ('RED','BLUE','GOLD','GREEN'))
);
CREATE INDEX IF NOT EXISTS ballots_province_party ON ballots(province,party);

-- Singleton schedule shared across all API instances. Existing registry/ballots are untouched.
CREATE TABLE IF NOT EXISTS election_schedule (
    singleton boolean PRIMARY KEY CHECK (singleton),
    registration_opens timestamptz,
    registration_closes timestamptz,
    voting_opens timestamptz,
    voting_closes timestamptz,
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    updated_at timestamptz,
    CHECK ((registration_opens IS NULL AND registration_closes IS NULL AND voting_opens IS NULL AND voting_closes IS NULL)
        OR (registration_opens IS NOT NULL AND registration_closes IS NOT NULL AND voting_opens IS NOT NULL AND voting_closes IS NOT NULL
            AND registration_opens < registration_closes AND registration_closes <= voting_opens AND voting_opens < voting_closes))
);
CREATE TABLE IF NOT EXISTS election_schedule_audit (
    version bigint PRIMARY KEY CHECK (version > 0),
    actor_key char(64) NOT NULL REFERENCES accounts(account_key),
    action text NOT NULL CHECK (action IN ('SAVE','OPEN_REGISTRATION','CLOSE_REGISTRATION','OPEN_VOTING','CLOSE_VOTING')),
    changed_at timestamptz NOT NULL,
    old_schedule jsonb NOT NULL,
    new_schedule jsonb NOT NULL
);
-- The Java backend is the only intended access path, not the Supabase Data API.
ALTER TABLE election_schedule ENABLE ROW LEVEL SECURITY;
ALTER TABLE election_schedule_audit ENABLE ROW LEVEL SECURITY;
