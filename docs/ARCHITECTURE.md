# CivicCipher architecture (DEC mock election)

## Services and data flow

```mermaid
flowchart LR
  V["Voting Districts: voter terminal"] -->|"Synthetic ID and terminal province"| N["Frontend: JavaScript UI + Nginx"]
  A["Grand Parliament: analyst / CivicCipher admin"] -->|"Analyst ID + password / report scope"| N
  N -->|"Same-origin HTTPS JSON / session cookie"| B["Voter's Bridge: Java API"]
  B -->|"HMAC registry lookup, prepared statements"| R[("Central Registry Forest: PostgreSQL registry / sessions")]
  B -->|"Atomic participation update + anonymous ballot insert"| D[("PostgreSQL ballots")]
  D -->|"Aggregate counts only"| B
  R -->|"Aggregate registration / participation counts"| B
  B -->|"Eligibility / rejection / vote confirmation"| N
  B -->|"Combined party and province counts / rankings"| N
```

The frontend and backend have independent source folders and container builds. A reverse proxy provides a same-origin API rather than making the browser store bearer tokens or use a public database port.

## Voting BPMN-style flow

```mermaid
flowchart TD
  S((Start)) --> I["Enter synthetic ID at selected terminal"]
  I --> R{"Registered ID?"}
  R -->|No| X["Reject: unregistered"]
  R -->|Yes| P{"Registered province matches terminal?"}
  P -->|No| Y["Reject: wrong province"]
  P -->|Yes| D{"Already voted?"}
  D -->|Yes| Z["Reject: repeat vote"]
  D -->|No| C["Select one of four parties"]
  C --> TX["One database transaction: conditional participation update; separate ballot insert"]
  TX -->|Success| OK["Confirm mock ballot"]
  TX -->|Concurrent repeat / rollback| Z
  TX -->|Accepted ballot only| T["Combined count"]
  A["Analyst / admin ID and password"] --> AUTH{"Authorised?"}
  AUTH -->|No| DENY["Access denied"]
  AUTH -->|Yes| VIEW["Select province or overall view"]
  VIEW --> T
  T --> OUT["Counts, turnout, party rankings and reconciliation"]
```

## Data separation and limits

- The registry contains keyed HMAC digests, province, and participation state. The API never returns the digest or raw ID.
- Ballots contain a random UUID, province, and party; no direct voter key or timestamp. No endpoint edits or enumerates individual ballots.
- The participation update is conditional and the ballot insert occurs in the same PostgreSQL transaction. Concurrent submissions serialize on the voter row; either both writes commit or neither does.
- Analyst/admin sessions use random opaque cookies stored as digests, with expiration; credentials use salted iterative hashing. POSTs require a same-origin guard header.
- Reports use a consistent read-only PostgreSQL snapshot; party rankings are deterministic and ties share a rank.
- The frontend refreshes every 3 seconds while visible. This is a target freshness mechanism, not a measured SLA.
- The selectable demo terminal region is not tamper-proof terminal authentication. A real device would require trusted terminal credentials and physical/location controls.
- These are useful prototype controls, not end-to-end verifiability or anonymity against privileged DB operators/timing correlation. Live counts may disclose a single mock ballot by differencing. Use fictional records only.

## Growth plan: 10 million synthetic voters

Assume 10 million mock votes over 12 hours: about 232 votes/sec on average; 10x peak is about 2,315/sec. Design target: 2,500 vote submissions/sec and 10,000 frontend/API requests/sec. These are **unverified planning numbers**.

1. Start with the 100-record DEC challenge. Test 100k, 1m, then 10m synthetic identities in a separate test dataset, not via the challenge importer.
2. Add horizontal API instances, a trusted ingress/load balancer, shared distributed rate limits and a managed connection pool. The present single-instance rate limit and 24 concurrent JDBC connections are bounded for the prototype, not designed for that load.
3. Use bulk initialization, indexes and partitioned mock ballots by province; measure writes, locks and replication under load.
4. Add pre-aggregated read models with a separately verified reconciliation process; cache report results and invalidate after commits. Do not weaken transactional integrity to increase throughput.
5. Perform full load, concurrent duplicate, failover, backup/restore, security and accessibility tests. Verify tail latency, errors and RTO/RPO; only increase capacity after evidence.

A real electoral system would require an independently reviewed architecture, certified procedures, identity verification, authorisation and other safeguards. This repository must not be deployed for real elections.
