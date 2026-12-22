# DEC requirements and acceptance

Scope: four fictional provinces (Ballotia, Liberia, Votara, Franchisia), four fictional parties (Red, Blue, Gold, Green), 100 supplied mock voters and 10 supplied analysts. Analysts can see any province and the overall view. A separate optional CivicCipher administrator account has aggregate reporting access only.

| ID | Requirement | Acceptance |
|---|---|---|
| FR-01.1 | Enter synthetic ID | Exactly 13 digits, leading zeroes retained |
| FR-01.2 | Match registered voter | Registry lookup required; reject unknown ID |
| FR-01.3 | Luhn verification | Only new self-registrations must pass Luhn. Registered voters are checked by ID, province and voting status. |
| FR-02.1 | Province-specific terminal | Configured demo terminal province must match registry |
| FR-02.2 | Select one party | Four fixed options, one choice |
| FR-02.3 | Prevent repeat vote | Atomic conditional update plus ballot insert; repeat returns conflict |
| FR-03.1 | Analyst ID/password | Eight-digit analyst ID plus hashed password |
| FR-03.2 | Role separation | Server rejects cross-role requests |
| FR-04.1/2 | Provincial analytics | Registered, participation, party totals, rankings |
| FR-05.1/2 | Overall analytics | Same measures across all four provinces |
| FR-06 | Integrity | Reconcile participation and ballot counts; transaction rollback on failure |
| FR-07 | Confidentiality | No voter key or timestamp on ballot records; no individual results API |
| NFR-01 | Browser UI / Java API / PostgreSQL | Separate services, same-origin proxy |
| NFR-02 | Independent terminal settings | Server validates terminal province, not the client alone |
| NFR-03 | Secrets and privacy | No actual or supplied IDs/passwords committed; secure cookies for HTTPS |
| NFR-04 | Resilience | Persistent database, backups, health checks, CI |
| QR-01 | Responsiveness | p95 <= 2 seconds at target synthetic load (not yet proven) |
| QR-02 | Availability | 99.9% over a simulated 30-day period (target) |
| QR-03 | Duplicate/loss | Zero duplicate votes across 10,000 retries; zero acknowledged losses in defined fault tests (target) |
| QR-04 | Access controls | 100% of specified wrong-region and cross-role tests rejected |
| QR-05 | Ease of use | 90% of 20 test users complete within 60 sec; keyboard controls (target) |
| QR-06 | CMS reconciliation | No unexplained difference between accepted ballots and participation |
| QR-07 | CMS freshness | 95% of commits reflected within 5 seconds (target) |
| QR-08 | CMS report coverage | 5 views (four provinces and overall) |
| QR-09 | CMS privacy | No individual ID/party pairs or ballot-edit endpoint |

## Dataset compatibility

The challenge voter sheet contains 100 thirteen-digit synthetic IDs (25 per province). Only eight of the supplied values satisfy Luhn, therefore enforcing it on the supplied registry would reject 92 registered mock voters. For the generated fixture set we generate Luhn-compatible synthetic values. Import mode retains all provided IDs and uses registry matching; a checksum indicates formatting only, never identity or eligibility.

## Boundaries

The supplied DEC dataset must be imported privately. The architecture is a prototype, not a guarantee of anonymity: privileged DB users and transaction timing may still correlate records. During a real election, deployment would require a different independently reviewed design, legally authorised identity and terminal verification, privacy and security assurance, and independent auditability. No real election participation is enabled.
