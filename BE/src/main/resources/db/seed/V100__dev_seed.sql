-- DEV ONLY (loaded when the 'dev' profile adds classpath:db/seed). All demo accounts use the password: ChangeMe!123
-- Never enable this location in production.
INSERT INTO facility (id, code, name) VALUES
  ('00000000-0000-0000-0000-0000000000f1', 'MFL-10001', 'Demo Referral Hospital'),
  ('00000000-0000-0000-0000-0000000000f2', 'MFL-10002', 'Demo Sub-County Clinic');

INSERT INTO ward (id, facility_id, code, name, type) VALUES
  ('00000000-0000-0000-0000-0000000000a1', '00000000-0000-0000-0000-0000000000f1', 'ANC',  'Antenatal Clinic', 'ANC_CLINIC'),
  ('00000000-0000-0000-0000-0000000000a2', '00000000-0000-0000-0000-0000000000f1', 'MAT',  'Maternity Ward',   'MATERNITY'),
  ('00000000-0000-0000-0000-0000000000a3', '00000000-0000-0000-0000-0000000000f1', 'PNC',  'Postnatal Clinic', 'PNC_CLINIC'),
  ('00000000-0000-0000-0000-0000000000a4', '00000000-0000-0000-0000-0000000000f1', 'EMER', 'Emergency',        'EMERGENCY');

INSERT INTO bed (id, ward_id, label)
SELECT gen_random_uuid(), '00000000-0000-0000-0000-0000000000a2', 'M-' || g FROM generate_series(1, 6) g;

INSERT INTO patient (id, mrn, given_name, family_name, birth_date, sex, facility_id) VALUES
  ('00000000-0000-0000-0000-0000000000b1', 'MRN000001', 'Amina', 'Wanjiru', DATE '1995-04-12', 'female', '00000000-0000-0000-0000-0000000000f1');

INSERT INTO app_user (id, username, password_hash, full_name, email, facility_id, patient_id) VALUES
  ('00000000-0000-0000-0000-0000000000c1', 'admin',     crypt('ChangeMe!123', gen_salt('bf', 10)), 'System Admin',       'admin@demo.hms',     NULL, NULL),
  ('00000000-0000-0000-0000-0000000000c2', 'obgyn',     crypt('ChangeMe!123', gen_salt('bf', 10)), 'Dr. Njeri Kamau',    'obgyn@demo.hms',     '00000000-0000-0000-0000-0000000000f1', NULL),
  ('00000000-0000-0000-0000-0000000000c3', 'midwife',   crypt('ChangeMe!123', gen_salt('bf', 10)), 'Grace Achieng',      'midwife@demo.hms',   '00000000-0000-0000-0000-0000000000f1', NULL),
  ('00000000-0000-0000-0000-0000000000c4', 'nurse',     crypt('ChangeMe!123', gen_salt('bf', 10)), 'Peter Otieno',       'nurse@demo.hms',     '00000000-0000-0000-0000-0000000000f1', NULL),
  ('00000000-0000-0000-0000-0000000000c5', 'reception', crypt('ChangeMe!123', gen_salt('bf', 10)), 'Mary Mwangi',        'reception@demo.hms', '00000000-0000-0000-0000-0000000000f1', NULL),
  ('00000000-0000-0000-0000-0000000000c6', 'billing',   crypt('ChangeMe!123', gen_salt('bf', 10)), 'Brian Kiprop',       'billing@demo.hms',   '00000000-0000-0000-0000-0000000000f1', NULL),
  ('00000000-0000-0000-0000-0000000000c7', 'mother',    crypt('ChangeMe!123', gen_salt('bf', 10)), 'Amina Wanjiru',      'mother@demo.hms',    '00000000-0000-0000-0000-0000000000f1', '00000000-0000-0000-0000-0000000000b1'),
  ('00000000-0000-0000-0000-0000000000c8', 'nurse2',    crypt('ChangeMe!123', gen_salt('bf', 10)), 'Other-Facility Nurse','nurse2@demo.hms',   '00000000-0000-0000-0000-0000000000f2', NULL);

INSERT INTO user_role (user_id, role) VALUES
  ('00000000-0000-0000-0000-0000000000c1', 'ADMIN'),
  ('00000000-0000-0000-0000-0000000000c2', 'OB_GYN'),
  ('00000000-0000-0000-0000-0000000000c3', 'MIDWIFE'),
  ('00000000-0000-0000-0000-0000000000c4', 'NURSE'),
  ('00000000-0000-0000-0000-0000000000c5', 'RECEPTIONIST'),
  ('00000000-0000-0000-0000-0000000000c6', 'BILLING'),
  ('00000000-0000-0000-0000-0000000000c7', 'PATIENT_MOTHER'),
  ('00000000-0000-0000-0000-0000000000c8', 'NURSE');

-- Entitlements (V9 backfill ran before these facilities existed). HRMS_PAYROLL_ADDON is deliberately NOT granted:
-- activate it post-deployment with PUT /api/v1/entitlements/facilities/{id}/HRMS_PAYROLL_ADDON to see the gate open.
INSERT INTO subscription (id, facility_id, feature, status)
SELECT gen_random_uuid(), f.id, x.feature, 'ACTIVE'
FROM facility f CROSS JOIN (VALUES ('CORE_HMS'), ('MATERNAL_SALAMAMAMA'), ('ETIMS_SHA_CONNECTOR')) AS x(feature)
ON CONFLICT (facility_id, feature) DO NOTHING;

-- HR & payroll demo staff (only usable once HRMS_PAYROLL_ADDON is activated for the facility).
INSERT INTO app_user (id, username, password_hash, full_name, email, facility_id) VALUES
  ('00000000-0000-0000-0000-0000000000d1', 'hr',      crypt('ChangeMe!123', gen_salt('bf', 10)), 'Hannah HR',        'hr@demo.hms',      '00000000-0000-0000-0000-0000000000f1'),
  ('00000000-0000-0000-0000-0000000000d2', 'payprep', crypt('ChangeMe!123', gen_salt('bf', 10)), 'Paul Preparer',    'payprep@demo.hms', '00000000-0000-0000-0000-0000000000f1'),
  ('00000000-0000-0000-0000-0000000000d3', 'finance', crypt('ChangeMe!123', gen_salt('bf', 10)), 'Faith Finance',    'finance@demo.hms', '00000000-0000-0000-0000-0000000000f1'),
  ('00000000-0000-0000-0000-0000000000d4', 'auditor', crypt('ChangeMe!123', gen_salt('bf', 10)), 'Alex Auditor',     'auditor@demo.hms', '00000000-0000-0000-0000-0000000000f1'),
  ('00000000-0000-0000-0000-0000000000d5', 'staff',   crypt('ChangeMe!123', gen_salt('bf', 10)), 'Esther Employee',  'staff@demo.hms',   '00000000-0000-0000-0000-0000000000f1');
INSERT INTO user_role (user_id, role) VALUES
  ('00000000-0000-0000-0000-0000000000d1', 'HR_MANAGER'),
  ('00000000-0000-0000-0000-0000000000d2', 'PAYROLL_PREPARER'),
  ('00000000-0000-0000-0000-0000000000d3', 'FINANCE_APPROVER'),
  ('00000000-0000-0000-0000-0000000000d4', 'AUDITOR'),
  ('00000000-0000-0000-0000-0000000000d5', 'EMPLOYEE');
