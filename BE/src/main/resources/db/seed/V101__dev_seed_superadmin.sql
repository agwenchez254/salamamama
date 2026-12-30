-- DEV ONLY. Platform operator: can switch add-on modules per facility (no clinical, billing or HR access). Password: ChangeMe!123
INSERT INTO app_user (id, username, password_hash, full_name, email, facility_id) VALUES
  ('00000000-0000-0000-0000-0000000000d6', 'superadmin', crypt('ChangeMe!123', gen_salt('bf', 10)), 'Platform Super Admin', 'superadmin@demo.hms', NULL);
INSERT INTO user_role (user_id, role) VALUES ('00000000-0000-0000-0000-0000000000d6', 'SUPER_ADMIN');
