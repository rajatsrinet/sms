-- Local dev cluster (superuser root/root, port 5433, data in D:\school-management-project\pgdata):
--   psql -h localhost -p 5433 -U root -d postgres -f scripts/local-db-setup.sql
CREATE DATABASE sms_student;
CREATE DATABASE sms_staff;
