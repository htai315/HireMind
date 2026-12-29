-- Isolated fixture projection of searchable_jobs. The live schema is untouched.
BEGIN;
CREATE TEMP TABLE lab_job (
    job text PRIMARY KEY, current_version int, allowed boolean, body tsvector
);
CREATE TEMP TABLE lab_embedding (
    job text, version int, section text, model_key text, embedding vector(384),
    PRIMARY KEY (job,version,section,model_key)
);
CREATE TEMP TABLE lab_query (id int PRIMARY KEY, terms tsquery, embedding vector(384));
CREATE TEMP TABLE lab_input (data jsonb);
-- INSERT_FIXTURE
INSERT INTO lab_job
SELECT d->>'id',3,true,to_tsvector('simple', d->>'text')
FROM lab_input, jsonb_array_elements(data->'jobs') d;
INSERT INTO lab_embedding
SELECT d->>'id',3,'summary',data->>'key',(d->>'vector')::vector(384)
FROM lab_input, jsonb_array_elements(data->'jobs') d;
INSERT INTO lab_query
SELECT (q->>'id')::int,
    to_tsquery('simple',(SELECT string_agg(quote_literal(term),' | ')
        FROM unnest(tsvector_to_array(to_tsvector('simple',q->>'text'))) term)),
    (q->>'vector')::vector(384)
FROM lab_input, jsonb_array_elements(data->'queries') q;

-- Decoys match the first query perfectly. None may reach a ranking.
INSERT INTO lab_job SELECT id,3,id<>'blocked',to_tsvector('simple','spring boot')
    FROM unnest(ARRAY['blocked','old','wrong-model']) id;
INSERT INTO lab_embedding
SELECT job,CASE WHEN job='old' THEN 2 ELSE 3 END,'summary',
    CASE WHEN job='wrong-model' THEN 'other' ELSE data->>'key' END, q.embedding
FROM lab_job CROSS JOIN lab_input CROSS JOIN lab_query q
WHERE job IN ('blocked','old','wrong-model') AND q.id=0;
-- A second chunk of one JD must never count as an additional hit.
INSERT INTO lab_embedding SELECT job,version,'title',model_key,embedding
    FROM lab_embedding WHERE job='java1';

WITH eligible AS (
    SELECT * FROM lab_job WHERE allowed
), dense AS (
    SELECT q.id, j.job, min(e.embedding <=> q.embedding) AS distance
    FROM eligible j JOIN lab_embedding e ON e.job=j.job AND e.version=j.current_version
    CROSS JOIN lab_query q CROSS JOIN lab_input
    WHERE e.model_key=data->>'key' GROUP BY q.id,j.job
), lexical AS (
    SELECT q.id,j.job,ts_rank_cd(j.body,q.terms) AS score
    FROM eligible j CROSS JOIN lab_query q WHERE j.body @@ q.terms
)
SELECT json_build_object('id',q.id,
    'vector',ARRAY(SELECT job FROM dense WHERE id=q.id ORDER BY distance,job COLLATE "C"),
    'keyword',ARRAY(SELECT job FROM lexical WHERE id=q.id ORDER BY score DESC,job COLLATE "C"))
FROM lab_query q ORDER BY q.id;
ROLLBACK;
