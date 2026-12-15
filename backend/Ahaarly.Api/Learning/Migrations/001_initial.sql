-- Frozen RSI-09/10 schema, version 1. Applied only by the explicit learning migrator.
CREATE TABLE learning.candidates (
    "Id" uuid NOT NULL,
    "Fingerprint" varchar(64) NOT NULL,
    "Version" integer NOT NULL,
    "ContractVersion" integer NOT NULL,
    "State" varchar(16) NOT NULL,
    "Skill" integer NOT NULL,
    "Trigger" integer NOT NULL,
    "Guidance" integer NOT NULL,
    "Risk" integer NOT NULL,
    "DefectCode" integer,
    "PromptDate" date NOT NULL,
    "PromptRevision" integer NOT NULL,
    "SkillVersion" integer NOT NULL,
    "Instruction" varchar(320) NOT NULL,
    "Rationale" varchar(320) NOT NULL,
    "EvidenceKind" integer NOT NULL,
    "SampleCount" integer,
    "FailureCount" integer,
    "Fixture" integer,
    "CreatedAt" timestamptz NOT NULL, "UpdatedAt" timestamptz NOT NULL, "CreatedBy" varchar(32) NOT NULL, "UpdatedBy" varchar(32) NOT NULL,
    PRIMARY KEY ("Id")
);
CREATE UNIQUE INDEX learning_candidates_fingerprint ON learning.candidates ("Fingerprint");
CREATE INDEX learning_candidates_created ON learning.candidates ("CreatedAt");
CREATE INDEX learning_candidates_scope ON learning.candidates ("Skill", "Trigger", "PromptDate", "PromptRevision", "SkillVersion");
CREATE TABLE learning.recall_enrollments (
    "SourceId" uuid NOT NULL,
    "Fingerprint" varchar(64) NOT NULL,
    "Revision" integer NOT NULL,
    "ExpiresUtcTicks" bigint NOT NULL,
    "CreatedAt" timestamptz NOT NULL, "UpdatedAt" timestamptz NOT NULL, "CreatedBy" varchar(32) NOT NULL, "UpdatedBy" varchar(32) NOT NULL,
    PRIMARY KEY ("SourceId")
);
CREATE INDEX learning_recall_expiry ON learning.recall_enrollments ("ExpiresUtcTicks");
CREATE TABLE learning.recall_invalidations (
    "SourceId" uuid NOT NULL,
    "CreatedAt" timestamptz NOT NULL, "UpdatedAt" timestamptz NOT NULL, "CreatedBy" varchar(32) NOT NULL, "UpdatedBy" varchar(32) NOT NULL,
    PRIMARY KEY ("SourceId")
);
CREATE TABLE learning.evidence_windows (
    "Id" uuid NOT NULL,
    "CandidateId" uuid NOT NULL,
    "UtcDay" integer NOT NULL,
    "Conflict" boolean NOT NULL,
    "Samples" integer NOT NULL,
    "Failures" integer NOT NULL,
    "CreatedAt" timestamptz NOT NULL, "UpdatedAt" timestamptz NOT NULL, "CreatedBy" varchar(32) NOT NULL, "UpdatedBy" varchar(32) NOT NULL,
    PRIMARY KEY ("Id"),
    FOREIGN KEY ("CandidateId") REFERENCES learning.candidates ("Id") ON DELETE RESTRICT
);
CREATE UNIQUE INDEX learning_evidence_window ON learning.evidence_windows ("CandidateId", "UtcDay", "Conflict");
CREATE TABLE learning.audit_entries (
    "Id" uuid NOT NULL,
    "CandidateId" uuid NOT NULL,
    "Action" varchar(32) NOT NULL,
    "CandidateVersion" integer NOT NULL,
    "CreatedAt" timestamptz NOT NULL, "UpdatedAt" timestamptz NOT NULL, "CreatedBy" varchar(32) NOT NULL, "UpdatedBy" varchar(32) NOT NULL,
    PRIMARY KEY ("Id")
);
CREATE INDEX learning_audit_candidate ON learning.audit_entries ("CandidateId");
CREATE TABLE learning.job_checkpoints (
    "Id" uuid NOT NULL,
    "Fingerprint" varchar(64) NOT NULL,
    "CandidateId" uuid,
    "State" varchar(16) NOT NULL,
    "Version" bigint NOT NULL,
    "Attempts" integer NOT NULL,
    "ReservedTokens" bigint NOT NULL,
    "ReservedCost" numeric(24,12) NOT NULL,
    "ReservedTimeMs" bigint NOT NULL,
    "Fence" uuid,
    "LeaseUntil" timestamptz,
    "NextAttemptAt" timestamptz NOT NULL,
    "CreatedAt" timestamptz NOT NULL, "UpdatedAt" timestamptz NOT NULL, "CreatedBy" varchar(32) NOT NULL, "UpdatedBy" varchar(32) NOT NULL,
    PRIMARY KEY ("Id")
);
CREATE UNIQUE INDEX learning_checkpoint_fingerprint ON learning.job_checkpoints ("Fingerprint");
CREATE INDEX learning_checkpoint_candidate ON learning.job_checkpoints ("CandidateId");
CREATE TABLE learning.worker_control (
    "Id" integer NOT NULL,
    "Restriction" varchar(16) NOT NULL,
    "Version" bigint NOT NULL,
    "CreatedAt" timestamptz NOT NULL, "UpdatedAt" timestamptz NOT NULL, "CreatedBy" varchar(32) NOT NULL, "UpdatedBy" varchar(32) NOT NULL,
    PRIMARY KEY ("Id"),
    CHECK ("Id" = 1)
);
INSERT INTO learning.worker_control ("Id","Restriction","Version","CreatedAt","UpdatedAt","CreatedBy","UpdatedBy") VALUES (1,'None',0,'1970-01-01T00:00:00Z','1970-01-01T00:00:00Z','system','system');
CREATE TABLE learning.evaluations (
    "Id" uuid NOT NULL,
    "CandidateId" uuid NOT NULL,
    "CandidateFingerprint" varchar(64) NOT NULL,
    "RunKey" varchar(64) NOT NULL,
    "Revision" integer NOT NULL,
    "FixtureVersion" integer NOT NULL,
    "ModelVersion" integer NOT NULL,
    "PromptDate" date NOT NULL,
    "PromptRevision" integer NOT NULL,
    "SkillVersion" integer NOT NULL,
    "CompletedAt" timestamptz NOT NULL,
    "CasesJson" varchar(16000) NOT NULL,
    "PolicyJson" varchar(2000) NOT NULL,
    "TotalCost" numeric(24,12) NOT NULL,
    "MaximumLatencyMs" bigint NOT NULL,
    "TargetCases" integer NOT NULL,
    "ImprovedCases" integer NOT NULL,
    "Block" varchar(40),
    "OfflineOnly" boolean NOT NULL,
    "CreatedAt" timestamptz NOT NULL, "UpdatedAt" timestamptz NOT NULL, "CreatedBy" varchar(32) NOT NULL, "UpdatedBy" varchar(32) NOT NULL,
    PRIMARY KEY ("Id"),
    FOREIGN KEY ("CandidateId") REFERENCES learning.candidates ("Id") ON DELETE RESTRICT
);
CREATE UNIQUE INDEX learning_evaluations_run ON learning.evaluations ("RunKey");
CREATE INDEX learning_evaluations_candidate ON learning.evaluations ("CandidateId");
CREATE TABLE learning.review_decisions (
    "Id" uuid NOT NULL,
    "CandidateId" uuid NOT NULL,
    "EvaluationId" uuid,
    "Fingerprint" varchar(64) NOT NULL,
    "CandidateVersion" integer NOT NULL,
    "Actor" varchar(254) NOT NULL,
    "Action" varchar(24) NOT NULL,
    "Reason" varchar(32) NOT NULL,
    "CreatedAt" timestamptz NOT NULL, "UpdatedAt" timestamptz NOT NULL, "CreatedBy" varchar(32) NOT NULL, "UpdatedBy" varchar(32) NOT NULL,
    PRIMARY KEY ("Id"),
    FOREIGN KEY ("CandidateId") REFERENCES learning.candidates ("Id") ON DELETE RESTRICT,
    FOREIGN KEY ("EvaluationId") REFERENCES learning.evaluations ("Id") ON DELETE RESTRICT
);
CREATE UNIQUE INDEX learning_review_candidate ON learning.review_decisions ("CandidateId");
CREATE INDEX learning_review_evaluation ON learning.review_decisions ("EvaluationId");
CREATE TABLE learning.revision_links (
    "Id" uuid NOT NULL,
    "PredecessorId" uuid NOT NULL,
    "SuccessorId" uuid NOT NULL,
    "DecisionId" uuid NOT NULL,
    "Actor" varchar(254) NOT NULL,
    "CreatedAt" timestamptz NOT NULL, "UpdatedAt" timestamptz NOT NULL, "CreatedBy" varchar(32) NOT NULL, "UpdatedBy" varchar(32) NOT NULL,
    PRIMARY KEY ("Id"),
    FOREIGN KEY ("PredecessorId") REFERENCES learning.candidates ("Id") ON DELETE RESTRICT,
    FOREIGN KEY ("SuccessorId") REFERENCES learning.candidates ("Id") ON DELETE RESTRICT,
    FOREIGN KEY ("DecisionId") REFERENCES learning.review_decisions ("Id") ON DELETE RESTRICT
);
CREATE UNIQUE INDEX learning_revision_predecessor ON learning.revision_links ("PredecessorId");
CREATE UNIQUE INDEX learning_revision_successor ON learning.revision_links ("SuccessorId");
CREATE INDEX learning_revision_decision ON learning.revision_links ("DecisionId");
CREATE TABLE learning.monitoring (
    "Id" uuid NOT NULL,
    "InputHash" varchar(64) NOT NULL,
    "InputJson" varchar(8192) NOT NULL,
    "Skill" integer NOT NULL,
    "BaselineTasks" bigint NOT NULL,
    "CurrentTasks" bigint NOT NULL,
    "Block" varchar(40),
    "Before" varchar(16) NOT NULL,
    "After" varchar(16) NOT NULL,
    "ControlVersion" bigint NOT NULL,
    "CreatedAt" timestamptz NOT NULL, "UpdatedAt" timestamptz NOT NULL, "CreatedBy" varchar(32) NOT NULL, "UpdatedBy" varchar(32) NOT NULL,
    PRIMARY KEY ("Id")
);
CREATE UNIQUE INDEX learning_monitoring_hash ON learning.monitoring ("InputHash");
