-- Design probe only, with temporary projections of the planned M3/M4 tables.
BEGIN;
CREATE TEMP TABLE lab_grant (
    id int PRIMARY KEY, candidate int, purpose text, cv int, jd int,
    revoked boolean DEFAULT false, rev bigint DEFAULT 1
);
CREATE TEMP TABLE lab_task (
    id int PRIMARY KEY, actor int, purpose text, cv int, jd int, grant_id int, expected_rev bigint
);
CREATE TEMP TABLE lab_chunk (
    id text PRIMARY KEY, task_id int, cv int, jd int, model_key text,
    CHECK (num_nonnulls(cv,jd)=1)
);
INSERT INTO lab_grant(id,candidate,purpose,cv,jd) VALUES
    (1,17,'CV_JD_MATCHING',2,3), (2,17,'CV_PARSING',2,NULL), (3,18,'CV_JD_MATCHING',2,3);
INSERT INTO lab_task VALUES
    (10,17,'CV_JD_MATCHING',2,3,1,1), (11,17,'CV_JD_MATCHING',2,3,2,1),
    (12,18,'CV_JD_MATCHING',2,3,3,1), (13,17,'CV_JD_MATCHING',2,3,3,1);
INSERT INTO lab_chunk VALUES
    ('cv2-s04',10,2,NULL,'mini'), ('jd3-J4',10,NULL,3,'mini'),
    ('wrong-jd',10,NULL,4,'mini'), ('wrong-cv',10,1,NULL,'mini'),
    ('old-model',10,2,NULL,'e5'), ('wrong-purpose',11,2,NULL,'mini'),
    ('other-owner',12,2,NULL,'mini'), ('wrong-grant',13,2,NULL,'mini');

-- Fixed synthetic actor 17 and request for CV v2 + JD v3. Repeat at publish and read.
CREATE TEMP VIEW visible_for_match AS
SELECT c.id FROM lab_chunk c JOIN lab_task t ON c.task_id=t.id
JOIN lab_grant g ON g.id=t.grant_id AND g.rev=t.expected_rev
WHERE t.actor=17 AND t.purpose='CV_JD_MATCHING' AND t.cv=2 AND t.jd=3
  AND g.candidate=t.actor AND NOT g.revoked AND g.purpose=t.purpose
  AND g.cv=t.cv AND g.jd=t.jd AND (c.cv=t.cv OR c.jd=t.jd) AND c.model_key='mini';

DO $$
BEGIN
    IF (SELECT array_agg(id ORDER BY id) FROM visible_for_match)
        IS DISTINCT FROM ARRAY['cv2-s04','jd3-J4'] THEN RAISE EXCEPTION 'scope mismatch'; END IF;
    UPDATE lab_grant SET rev=2 WHERE id=1;
    IF EXISTS (SELECT FROM visible_for_match) THEN RAISE EXCEPTION 'stale revision'; END IF;
    UPDATE lab_grant SET revoked=true,rev=3 WHERE id=1;
    INSERT INTO lab_grant(id,candidate,purpose,cv,jd) VALUES (4,17,'CV_JD_MATCHING',2,3);
    IF EXISTS (SELECT FROM visible_for_match) THEN RAISE EXCEPTION 'regrant exposed old task'; END IF;
    INSERT INTO lab_task VALUES (14,17,'CV_JD_MATCHING',2,3,4,1);
    INSERT INTO lab_chunk VALUES ('fresh',14,2,NULL,'mini');
    IF (SELECT array_agg(id) FROM visible_for_match)
        IS DISTINCT FROM ARRAY['fresh'] THEN RAISE EXCEPTION 'incorrect fresh grant'; END IF;
END $$;
ROLLBACK;
