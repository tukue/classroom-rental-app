# Improvement plan

Based on the requirements assessment dated 2026-11-30. All 11 functional requirements have source implementations, which gives the project a solid foundation. For this course submission, the plan focuses on four High and Medium improvements that help demonstrate and explain the work already completed.

| Priority | Improvement | Why it helps | Completion check |
| --- | --- | --- | --- |
| High — complete | Run the full PostgreSQL integration suite and check coverage | All 13 database tests now run successfully, providing evidence for persistence, constraints, and schedule queries. Full-suite coverage is 90.17%, above the 90% target. | Met by `bash scripts/verify-db.sh`: 54 tests passed, zero skipped, and the unchanged 90% coverage gate passed. |
| Medium — complete | Use streams/lambdas for upcoming-booking filtering and sorting | The schedule service now demonstrates stream predicates and chronological sorting while SQL excludes past bookings. | Production schedule processing demonstrates the required streams/lambdas; tests confirm classroom/customer scope, chronological order, and exclusion of past bookings. Preserve efficient SQL retrieval. |
| Medium — complete | Align the detailed UML with the code | Bringing the diagram up to date will help the examiner follow the implemented customer types, equipment model, time handling, and responsibilities. | Met: domain/service diagrams and architecture reflect the current types, signatures, and schedule components; obsolete design decisions were removed. |
| Medium — complete | Consolidate duplicate schedule repository queries | Keeping one implementation will make the schedule code easier to explain, test, and maintain. No current functional failure was found. | Met: one shared query helper and row mapping in `JdbcBookingRepository`; scoped methods bind classroom/customer IDs in SQL. Streams retain cutoff validation and ordering. |

## Database verification — completed

Review follow-up complete: classroom/customer requests filter in PostgreSQL through one shared query helper, so unrelated rows stay in the database. Streams recheck the inclusive cutoff and sort the matching results. A start-time index supports the full-system query, and the existing composite indexes support scoped queries. Verification confirms that scoped reads stay scoped and the full schedule includes bookings more than a year away; no new date-window policy was introduced.

Run the repeatable full verification with Java 25, Maven, Docker, and Docker Compose installed:

```bash
bash scripts/verify-db.sh
```

The runner starts a PostgreSQL 17 test container, generates its password, selects an available localhost port, waits for readiness, and runs `mvn -Ddb.integration=true clean verify`. It removes the container and its data afterward. It does not require `.env` or use the development database.

Initial database baseline on 2026-11-30: **54 tests passed, zero failures/errors/skips, 90.17% overall coverage**. The high-priority improvement is complete. The original 13 skipped integration tests all ran successfully; no extra tests or coverage-threshold changes were needed. The three Medium improvements are now implemented: schedule streams, one schedule query path, and current UML/architecture diagrams. See [requirement gaps](REQUIREMENT_GAPS.md) for evidence and the latest verification result.

Latest verification after the Europe/Stockholm local-time refactor: **63 tests passed, zero failures/errors/skips, 90.59% overall coverage**. The 90% threshold is unchanged, and all four planned improvements are complete.

## Course scope

The time-format usability follow-up aligns valid test fixtures and documented examples with minute precision. Console input and schedule display use `YYYY-MM-DD HH:MM` in `Europe/Stockholm`; timezone-aware storage and second/sub-second boundary coverage remain intact. This is a presentation improvement, not a new assignment requirement.

Demonstration room data is suitable for this course project when clearly labeled. Replacing it with real facility data and a broader class-comment review are outside this active improvement plan. This prioritization does not change the original assignment requirements.

Cancellation, rescheduling, recurring bookings, authentication, console customer editing/deletion, and equipment-catalog editing are optional scope extensions. Their absence does not leave a supplied functional requirement unimplemented. Confirm a new requirement before prioritizing them over the work above.

See [requirements](PROJECT_REQUIREMENTS.md), [scenario](PROJECT_SCENARIO.md), and the [README assessment](README.md#implementation-assessment) for supporting context.

## Console customer experience improvements

The existing menu remains familiar while the booking flow reduces manual identifier entry and preserves progress. These changes apply to the console presentation; shared booking services, repository contracts, and PostgreSQL constraints continue to enforce the same rules.

| Improvement | Current behavior | Benefit and scope |
| --- | --- | --- |
| Customer lookup | Create booking (11) searches by name or exact email, ignoring case. Partial names and numbered matches are supported. | Customers do not copy UUIDs to create a booking. Upcoming bookings by customer (9) still uses a customer UUID. |
| Numbered classroom selection | Create booking (11) selects from available rooms; classroom bookings (8) and Update classroom (5) select from the displayed inventory. | The displayed number maps to the actual classroom UUID internally. Out-of-range choices retry; numbers are positions in the current list, not permanent room IDs. |
| Input recovery | Booking creation repeats the invalid prompt and retains earlier answers. | A typo does not restart the booking. This behavior is specific to the guided booking flow; other administration forms do not yet retain individual fields after validation errors. |
| Back and Cancel | Booking prompts accept `back` and `cancel`. Numbered selections also accept `0` to cancel. Enter keeps a previous answer when revisiting a field. | Customers can revise an unsaved booking. Back from the first booking step returns to the menu. Administration forms have not all adopted this navigation. |
| Booking confirmation | A successful save displays the booking reference, customer, classroom, times, timezone, and optional comments. Enter returns to the menu. | The customer can read the saved result before the menu reappears. Failed or cancelled bookings do not show a success reference. |
| No availability | Booking creation offers Change date or time, Change room requirements, or Cancel when no room matches. | Customer details are retained. Changing times keeps requirements; changing requirements keeps times. Availability is checked again before room selection. |

Booking dates are selected explicitly as `today` (Europe/Stockholm) or `YYYY-MM-DD`. Start and end times accept `9:00` or `09:00`; both share the selected date, and the end must be later that day.

### Database integration and verification

Production startup wires the console controllers to application services and JDBC repositories. Classroom updates use the selected room's UUID to update PostgreSQL, and bookings are confirmed only after the repository completes its save transaction. The numbered selection is a console convenience; it does not change primary keys or require a database migration.

Console tests verify selection, invalid answers, navigation, confirmation, and recovery without a database. Database integration tests exercise the real JDBC path and persistence across reloads. `bash scripts/verify-db.sh` runs these checks against an isolated Docker PostgreSQL database; ordinary `mvn test` skips database integration tests. Test results are reported per run rather than inferred from the historical verification counts above.

## Further enhancements

See [Further enhancements](FURTHER_ENHANCEMENTS.md) for the team approach to a web version of the classroom rental application, including reuse of the console design, architecture direction, and managed database hosting.
