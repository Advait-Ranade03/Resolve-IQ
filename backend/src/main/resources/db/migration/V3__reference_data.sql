-- Reference data the application cannot run without. Demo users and tickets are seeded
-- separately (DemoDataSeeder) and only when explicitly enabled.
INSERT INTO roles (id, name) VALUES
    (gen_random_uuid(), 'ADMIN'),
    (gen_random_uuid(), 'SUPPORT_ENGINEER'),
    (gen_random_uuid(), 'EMPLOYEE');

INSERT INTO sla_policies (id, priority, response_minutes, resolution_minutes, created_at, updated_at) VALUES
    (gen_random_uuid(), 'CRITICAL', 60,   480,  now(), now()),
    (gen_random_uuid(), 'HIGH',     240,  1440, now(), now()),
    (gen_random_uuid(), 'MEDIUM',   480,  4320, now(), now()),
    (gen_random_uuid(), 'LOW',      1440, 10080, now(), now());

INSERT INTO ticket_categories (id, code, display_name, description, default_team, created_at, updated_at) VALUES
    (gen_random_uuid(), 'NETWORK',    'Network',    'VPN, Wi-Fi, DNS, connectivity and bandwidth',      'NETWORK_OPERATIONS',  now(), now()),
    (gen_random_uuid(), 'HARDWARE',   'Hardware',   'Laptops, monitors, printers and peripherals',      'DESKTOP_SUPPORT',     now(), now()),
    (gen_random_uuid(), 'SOFTWARE',   'Software',   'Application errors, installs and licences',        'APPLICATION_SUPPORT', now(), now()),
    (gen_random_uuid(), 'DATABASE',   'Database',   'Query performance, connectivity and data issues',  'DATABASE_ADMINISTRATION', now(), now()),
    (gen_random_uuid(), 'SECURITY',   'Security',   'Phishing, malware and suspicious activity',        'SECURITY_OPERATIONS', now(), now()),
    (gen_random_uuid(), 'ACCESS',     'Access',     'Passwords, MFA, permissions and account lockouts', 'IDENTITY_ACCESS',     now(), now()),
    (gen_random_uuid(), 'DEPLOYMENT', 'Deployment', 'CI/CD pipelines, releases and environments',       'PLATFORM_ENGINEERING', now(), now()),
    (gen_random_uuid(), 'OTHER',      'Other',      'Anything that does not fit another category',      'SERVICE_DESK',        now(), now());
