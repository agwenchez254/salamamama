-- DEV ONLY. Weekly duty roster for the demo clinicians (facility 1), and a facility for the demo admin.
-- The facility admin needs a facility to manage that facility's roster and staff lists.
UPDATE app_user SET facility_id = '00000000-0000-0000-0000-0000000000f1' WHERE username = 'admin';

-- Dr. Njeri Kamau (obgyn): Monday to Friday 08:00 - 17:00
INSERT INTO duty_shift (id, facility_id, user_id, day_of_week, start_minute, end_minute)
SELECT gen_random_uuid(), '00000000-0000-0000-0000-0000000000f1', '00000000-0000-0000-0000-0000000000c2', d, 480, 1020
FROM generate_series(1, 5) d;

-- Grace Achieng (midwife): Monday to Saturday 07:00 - 15:00
INSERT INTO duty_shift (id, facility_id, user_id, day_of_week, start_minute, end_minute)
SELECT gen_random_uuid(), '00000000-0000-0000-0000-0000000000f1', '00000000-0000-0000-0000-0000000000c3', d, 420, 900
FROM generate_series(1, 6) d;

-- Peter Otieno (nurse): Monday to Friday 14:00 - 22:00
INSERT INTO duty_shift (id, facility_id, user_id, day_of_week, start_minute, end_minute)
SELECT gen_random_uuid(), '00000000-0000-0000-0000-0000000000f1', '00000000-0000-0000-0000-0000000000c4', d, 840, 1320
FROM generate_series(1, 5) d;
