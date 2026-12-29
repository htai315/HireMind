"""Verify the M1-01 Flyway schema and its high-risk constraints in Compose PostgreSQL."""

from __future__ import annotations

from uuid import uuid4
import subprocess
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2]
COMPOSE = ["docker", "compose"]
MIGRATIONS = [
    ROOT / "backend/src/main/resources/db/migration/V001__enable_vector.sql",
    ROOT / "backend/src/main/resources/db/migration/V002__identity_and_sessions.sql",
]
COLUMNS = {
    "users": {"id", "email", "display_name", "email_verified_at", "state", "created_at", "rev"},
    "roles": {"id", "code", "title", "created_at", "rev"},
    "user_roles": {"id", "user_id", "role_id", "granted_by", "revoked_at", "created_at", "rev"},
    "auth_identities": {"id", "user_id", "provider", "subject", "password_hash", "linked_at", "created_at", "rev"},
    "sessions": {"id", "user_id", "token_hash", "active_role_id", "expires_at", "revoked_at", "created_at", "rev"},
    "verification_tokens": {"id", "user_id", "purpose", "target_email", "token_hash", "expires_at", "consumed_at", "created_at", "rev"},
}


def container_env(name: str) -> str:
    result = subprocess.run(
        COMPOSE + ["exec", "-T", "postgres", "printenv", name],
        cwd=ROOT,
        text=True,
        capture_output=True,
        check=True,
    )
    return result.stdout.strip()


def psql(sql: str, database: str | None = None, quiet: bool = True) -> str:
    user = container_env("POSTGRES_USER")
    database = database or container_env("POSTGRES_DB")
    args = COMPOSE + [
        "exec", "-T", "postgres", "psql", "-X", "-v", "ON_ERROR_STOP=1",
        "-U", user, "-d", database,
    ]
    if quiet:
        args.append("-Atq")
    result = subprocess.run(
        args,
        cwd=ROOT,
        input=sql,
        text=True,
        capture_output=True,
        check=True,
    )
    return result.stdout.strip()


def main() -> None:
    expected_tables = {
        "users",
        "roles",
        "user_roles",
        "auth_identities",
        "sessions",
        "verification_tokens",
    }
    tables = set(
        psql(
            """
            SELECT table_name
            FROM information_schema.tables
            WHERE table_schema = 'public'
              AND table_name IN ('users','roles','user_roles','auth_identities','sessions','verification_tokens');
            """
        ).splitlines()
    )
    assert tables == expected_tables, tables

    columns = set(
        psql(
            """
            SELECT table_name || '.' || column_name
            FROM information_schema.columns
            WHERE table_schema = 'public'
              AND table_name IN ('users','roles','user_roles','auth_identities','sessions','verification_tokens');
            """
        ).splitlines()
    )
    expected_columns = {table + "." + column for table, names in COLUMNS.items() for column in names}
    assert columns == expected_columns, (columns ^ expected_columns)

    checks = psql(
        """
        SELECT count(*)
        FROM pg_constraint c
        JOIN pg_class t ON t.oid = c.conrelid
        JOIN pg_namespace n ON n.oid = t.relnamespace
        WHERE n.nspname = 'public'
          AND t.relname IN ('users','roles','user_roles','auth_identities','sessions','verification_tokens')
          AND c.contype IN ('c', 'f', 'p', 'u');
        """
    )
    assert int(checks) >= 26, checks

    indexes = set(
        psql(
            """
            SELECT indexname
            FROM pg_indexes
            WHERE schemaname = 'public'
              AND indexname LIKE 'ix_01_%';
            """
        ).splitlines()
    )
    assert {
        "ix_01_03_1",
        "ix_01_03_2",
        "ix_01_03_3",
        "ix_01_03_4",
        "ix_01_05_5",
        "ix_01_05_6",
        "ix_01_05_7",
        "ix_01_06_8",
        "ix_01_06_9",
    } <= indexes, indexes

    psql(
        """
        BEGIN;
        DO $$
        DECLARE
            candidate uuid;
            recruiter uuid;
            first_user uuid := gen_random_uuid();
            second_user uuid := gen_random_uuid();
            role_candidate uuid;
            role_recruiter uuid;
        BEGIN
            INSERT INTO users (id, email, display_name)
            VALUES (first_user, 'm1-01-' || replace(first_user::text, '-', '') || '@example.test', 'M1 probe');
            INSERT INTO users (id, email, display_name)
            VALUES (second_user, 'm1-01-' || replace(second_user::text, '-', '') || '@example.test', 'M1 probe 2');

            INSERT INTO roles (code, title) VALUES ('CANDIDATE', 'Candidate')
            ON CONFLICT (code) DO UPDATE SET title = roles.title
            RETURNING id INTO role_candidate;
            IF role_candidate IS NULL THEN SELECT id INTO role_candidate FROM roles WHERE code = 'CANDIDATE'; END IF;
            INSERT INTO roles (code, title) VALUES ('RECRUITER', 'Recruiter')
            ON CONFLICT (code) DO UPDATE SET title = roles.title
            RETURNING id INTO role_recruiter;
            IF role_recruiter IS NULL THEN SELECT id INTO role_recruiter FROM roles WHERE code = 'RECRUITER'; END IF;

            INSERT INTO user_roles (user_id, role_id, granted_by)
            VALUES (first_user, role_candidate, second_user);
            INSERT INTO user_roles (user_id, role_id)
            VALUES (first_user, role_recruiter);

            BEGIN
                INSERT INTO user_roles (user_id, role_id) VALUES (first_user, role_candidate);
                RAISE EXCEPTION 'active user role duplicate was accepted';
            EXCEPTION WHEN unique_violation THEN NULL;
            END;

            INSERT INTO user_roles (user_id, role_id, revoked_at)
            VALUES (first_user, role_candidate, clock_timestamp());

            INSERT INTO auth_identities (user_id, provider, subject, password_hash, linked_at)
            VALUES (first_user, 'LOCAL', 'm1-local-' || first_user::text, 'hash', now());
            INSERT INTO auth_identities (user_id, provider, subject, linked_at)
            VALUES (first_user, 'GOOGLE', 'm1-google-' || first_user::text, now());

            BEGIN
                INSERT INTO auth_identities (user_id, provider, subject, linked_at)
                VALUES (second_user, 'LOCAL', 'invalid-local-' || second_user::text, now());
                RAISE EXCEPTION 'local identity without password was accepted';
            EXCEPTION WHEN check_violation THEN NULL;
            END;

            INSERT INTO sessions (user_id, token_hash, active_role_id, expires_at)
            VALUES (first_user, 'session-' || first_user::text, role_candidate, now() + interval '1 hour');
            INSERT INTO verification_tokens (user_id, purpose, target_email, token_hash, expires_at)
            VALUES (first_user, 'SIGNUP', 'm1@example.test', 'token-' || first_user::text, now() + interval '1 hour');

            BEGIN
                INSERT INTO sessions (user_id, token_hash, expires_at)
                VALUES (first_user, 'expired-' || first_user::text, now() - interval '1 second');
                RAISE EXCEPTION 'expired session was accepted';
            EXCEPTION WHEN check_violation THEN NULL;
            END;

            BEGIN
                INSERT INTO verification_tokens (user_id, purpose, target_email, token_hash, expires_at)
                VALUES (first_user, 'UNKNOWN', 'm1@example.test', 'bad-purpose-' || first_user::text, now() + interval '1 hour');
                RAISE EXCEPTION 'unknown verification purpose was accepted';
            EXCEPTION WHEN check_violation THEN NULL;
            END;

            BEGIN
                DELETE FROM users WHERE id = first_user;
                RAISE EXCEPTION 'referenced user deletion was accepted';
            EXCEPTION WHEN foreign_key_violation THEN NULL;
            END;
        END $$;
        ROLLBACK;
        """
    )
    fresh_database = f"hiremind_m1_01_{uuid4().hex}"
    psql(f'CREATE DATABASE "{fresh_database}"', "postgres", quiet=False)
    try:
        sql = "\n".join(path.read_text(encoding="utf-8") for path in MIGRATIONS)
        psql(sql, fresh_database, quiet=False)

        fresh_tables = set(
            psql(
                """
                SELECT table_name
                FROM information_schema.tables
                WHERE table_schema = 'public'
                  AND table_name IN ('users','roles','user_roles','auth_identities','sessions','verification_tokens');
                """,
                fresh_database,
            ).splitlines()
        )
        assert fresh_tables == expected_tables, fresh_tables
        fresh_columns = set(
            psql(
                """
                SELECT table_name || '.' || column_name
                FROM information_schema.columns
                WHERE table_schema = 'public'
                  AND table_name IN ('users','roles','user_roles','auth_identities','sessions','verification_tokens');
                """,
                fresh_database,
            ).splitlines()
        )
        expected_columns = {table + "." + column for table, names in COLUMNS.items() for column in names}
        assert fresh_columns == expected_columns, (fresh_columns ^ expected_columns)
        psql(
            """
            BEGIN;
            DO $$
            DECLARE
                first_user uuid := gen_random_uuid();
                role_candidate uuid;
            BEGIN
                INSERT INTO users (id, email, display_name)
                VALUES (first_user, 'fresh-' || replace(first_user::text, '-', '') || '@example.test', 'Fresh probe');
                INSERT INTO roles (code, title) VALUES ('CANDIDATE', 'Candidate') RETURNING id INTO role_candidate;
                INSERT INTO user_roles (user_id, role_id) VALUES (first_user, role_candidate);
                BEGIN
                    INSERT INTO user_roles (user_id, role_id) VALUES (first_user, role_candidate);
                    RAISE EXCEPTION 'fresh active role duplicate was accepted';
                EXCEPTION WHEN unique_violation THEN NULL;
                END;
                INSERT INTO auth_identities (user_id, provider, subject, password_hash, linked_at)
                VALUES (first_user, 'LOCAL', 'fresh-local-' || first_user::text, 'hash', now());
                BEGIN
                    INSERT INTO auth_identities (user_id, provider, subject, linked_at)
                    VALUES (first_user, 'LOCAL', 'fresh-invalid-' || first_user::text, now());
                    RAISE EXCEPTION 'fresh local identity without password was accepted';
                EXCEPTION WHEN check_violation THEN NULL;
                END;
                BEGIN
                    INSERT INTO sessions (user_id, token_hash, expires_at)
                    VALUES (first_user, 'fresh-expired-' || first_user::text, now() - interval '1 second');
                    RAISE EXCEPTION 'fresh expired session was accepted';
                EXCEPTION WHEN check_violation THEN NULL;
                END;
                BEGIN
                    DELETE FROM users WHERE id = first_user;
                    RAISE EXCEPTION 'fresh referenced user deletion was accepted';
                EXCEPTION WHEN foreign_key_violation THEN NULL;
                END;
            END $$;
            ROLLBACK;
            """,
            fresh_database,
        )
    finally:
        psql(f'DROP DATABASE IF EXISTS "{fresh_database}"', "postgres", quiet=False)

    print("M1-01 schema, indexes, foreign keys and constraint probes passed on upgraded and clean PostgreSQL databases.")


if __name__ == "__main__":
    main()
