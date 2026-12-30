-- Emergency-access grants belong to a facility (the grantee's), so only that facility's administrators can review them.
ALTER TABLE break_glass_grant ADD COLUMN facility_id uuid REFERENCES facility (id);
UPDATE break_glass_grant g SET facility_id = u.facility_id FROM app_user u WHERE u.id = g.user_id;
CREATE INDEX break_glass_review_idx ON break_glass_grant (facility_id, granted_at DESC) WHERE reviewed_at IS NULL;

-- Symptom escalation keys are now "sym-<patientId>-<client key>" (up to 4 + 36 + 1 + 70 characters).
ALTER TABLE escalation ALTER COLUMN idempotency_key TYPE varchar(120);
