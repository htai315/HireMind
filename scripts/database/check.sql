SELECT extname, extversion FROM pg_extension WHERE extname = 'vector';
SELECT version, description, success FROM flyway_schema_history ORDER BY installed_rank;
