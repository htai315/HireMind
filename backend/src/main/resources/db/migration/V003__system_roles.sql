-- Only the catalogue. Account grants are separate, including ADMIN.
INSERT INTO roles (code, title) VALUES
    ('CANDIDATE', 'Ứng viên'),
    ('RECRUITER', 'Nhà tuyển dụng'),
    ('ADMIN', 'Quản trị viên')
ON CONFLICT (code) DO NOTHING;
