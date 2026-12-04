# J-M02-T02-B-FIX01 — Review Findings and Dual-Path Verification

Status: implements the four accepted Review Findings only; no T02-C takeover.
Baseline: the delivered J-M02-T02-B-review-bundle.zip, HEAD fde8644d7e41992e19b2fa445eba7b868d1f4b74.
V1/V2, application business code, MigrationGuard, Flyway strategy and dependencies remain unchanged.

## P1-01 — Shared migration history contract

The shared structure test requires exactly version 1 (SQL or BASELINE), then version 2 (SQL), both successful,
and no extra rows. The isolated runner independently requires exact SQL/SQL for fresh and BASELINE/SQL for legacy,
for both schemas before and after tests/runtime. Legacy original id/name fixtures are compared throughout;
test-generated auto-increment growth is expected and never reset.
Read current auto-increment from SHOW CREATE TABLE rather than potentially cached information_schema statistics.
Compare actual fixture id/HEX(name) byte snapshots, without rewriting pre-existing names to fit source literals.

## P1-02 — Final-source evidence

After all edits, seal the complete tracked/untracked source hashes plus tracked HEAD-diff SHA-256 to
target/verification/J-M02-T02-B-FIX01/source-freeze.json. dual-regression checks the seal before/after commands,
runs complete Maven test/package on both isolated paths, copies both rounds' Surefire reports, records commands,
exit codes and verified JAR hashes, and tests POST/GET/default input rejection/restart persistence using the final
with-env.sh --env-file entry. Runtime history must remain unchanged. Results belong in evidence, not retroactively
added to this sealed source document. A later source edit invalidates the seal and requires new acceptance evidence.

## P2-01 — Specific SQL failures

Calibrate against actual isolated MySQL 8.4.11 before final verification. Assertions inspect underlying SQLException,
vendor error code, SQLState and the intended CHECK/column or denied command. Illegal status fixtures include complete
legal rule fields so the status CHECK, rather than the completeness CHECK, is the failure under test.
The runner/test reports preserve SQL_REJECTION lines. Positive same-schema SELECT and connection checks accompany
permission-denial tests; connection, syntax or unrelated permission failures cannot satisfy constraint assertions.

## P2-02 — Verification target protection

Python owned(), fixture schema selection, infrastructure command and server identity checks use explicit raises,
not removable assert. scripts/test_verify_isolated.py verifies refusal before fixture SQL under normal and -O Python.
The Java test-only IsolatedDatabaseTestGuard confirms a running, labeled Docker container, exact ID, loopback port,
owned data volume and actual JDBC endpoint/server UUID/version/schema before active probes. Original port 13306 is refused.
Docker inspect is metadata-only and does not print container environment/credentials. A negative test proves the
original container name is rejected before any probe SQL. No additional framework is introduced.

Active CREATE forbidden_probe / history UPDATE denial probes are destructive-capable fixtures if grants are wrong,
so they are allowed only inside these confirmed isolated containers. They are NOT a T02-C permission audit procedure.
T02-C checks must use administrator read-only SHOW GRANTS/information_schema/identity inspection; any controlled
write validation requires a separately reviewed scope and recovery plan. Do not run this active-probe suite against
the formal targets or bypass its isolation guard.

## Execution boundary and remaining risks

Use existing ownership-confirmed fresh/legacy isolated contexts; do not operate on the original actual server except
read-only protection snapshots. Keep secrets and backups local/ignored. No repair, clean, history editing, sequence
reset, core upgrades, business API work, commit/push or T02-C. Existing MySQL/Flyway compatibility warnings and
multi-statement DDL recovery limits remain accepted. Final execution results and prior-snapshot diff are delivered
in J-M02-T02-B-FIX01-review-bundle.zip, with exact source/JAR digests and evidence provenance.
