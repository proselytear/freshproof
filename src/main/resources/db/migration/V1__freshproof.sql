CREATE SCHEMA canon;
CREATE SCHEMA projection;
CREATE SEQUENCE canon.outbox_seq START 1041;
CREATE TABLE canon.person (
 person_id bigint PRIMARY KEY, revision bigint NOT NULL, epoch text NOT NULL, accepted_at timestamptz NOT NULL
);
CREATE TABLE canon.employment (person_id bigint PRIMARY KEY REFERENCES canon.person, status text NOT NULL CHECK (status IN ('ACTIVE','TERMINATED')));
CREATE TABLE canon.assignment (person_id bigint PRIMARY KEY REFERENCES canon.person, department text NOT NULL);
CREATE TABLE canon.contact (person_id bigint PRIMARY KEY REFERENCES canon.person, phone text NOT NULL);
CREATE TABLE canon.supplier_fact (person_id bigint PRIMARY KEY REFERENCES canon.person, category text NOT NULL);
CREATE TABLE canon.outbox (
 seq bigint PRIMARY KEY DEFAULT nextval('canon.outbox_seq'), person_id bigint NOT NULL,
 revision bigint NOT NULL, payload text NOT NULL, event_type text NOT NULL DEFAULT 'PERSON', published boolean NOT NULL DEFAULT false
);
CREATE TABLE canon.delivery_obligation (
 seq bigint PRIMARY KEY, scope text NOT NULL, entity_id text NOT NULL, revision bigint NOT NULL,
 txid xid8 NOT NULL DEFAULT pg_current_xact_id(), created_at timestamptz NOT NULL,
 deadline_at timestamptz NOT NULL, status text NOT NULL DEFAULT 'OPEN',
 confirmed_at timestamptz, violated_at timestamptz, detail text
);
CREATE INDEX ON canon.delivery_obligation (deadline_at) WHERE status = 'OPEN';
CREATE TABLE projection.person_card (
 person_id bigint PRIMARY KEY, revision bigint NOT NULL, epoch text NOT NULL, payload text NOT NULL,
 applied_seq bigint NOT NULL, applied_at timestamptz NOT NULL
);
CREATE TABLE canon.trip (trip_id bigint PRIMARY KEY, person_id bigint NOT NULL);
CREATE TABLE canon.decision (
 command_id text PRIMARY KEY, person_id bigint NOT NULL, trip_id bigint NOT NULL, result text NOT NULL,
 basis_revision bigint NOT NULL, decided_at timestamptz NOT NULL, basis_accepted_at timestamptz NOT NULL,
 contract text NOT NULL, external_completeness text NOT NULL, source_complete_up_to timestamptz,
 needs_review boolean NOT NULL DEFAULT false
);
CREATE TABLE canon.source_watermark (source text PRIMARY KEY, complete_up_to timestamptz NOT NULL, received_at timestamptz NOT NULL);
CREATE TABLE canon.blocked_key (person_id bigint PRIMARY KEY);
CREATE TABLE canon.parked_event (seq bigint PRIMARY KEY, person_id bigint NOT NULL, payload text NOT NULL);
CREATE TABLE canon.discrepancy (person_id bigint PRIMARY KEY, revision bigint NOT NULL, expected text NOT NULL, actual text NOT NULL, detected_at timestamptz NOT NULL);
