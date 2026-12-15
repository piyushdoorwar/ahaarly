-- Frozen version 2: executed engineering evidence receipts (RSI-06/08/11).
CREATE TABLE learning.engineering_reproductions (
    "Id" uuid NOT NULL,
    "CandidateId" uuid NOT NULL,
    "Fingerprint" varchar(64) NOT NULL,
    "FixtureVersion" integer NOT NULL,
    "Code" integer NOT NULL,
    "Result" integer NOT NULL,
    "CreatedAt" timestamptz NOT NULL, "UpdatedAt" timestamptz NOT NULL, "CreatedBy" varchar(32) NOT NULL, "UpdatedBy" varchar(32) NOT NULL,
    PRIMARY KEY ("Id"),
    FOREIGN KEY ("CandidateId") REFERENCES learning.candidates ("Id") ON DELETE RESTRICT
);
CREATE UNIQUE INDEX learning_reproduction_candidate_fixture ON learning.engineering_reproductions ("CandidateId", "FixtureVersion");
