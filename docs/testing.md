# DriverIQ — Testing

## Stack

- Vitest for unit and integration tests
- Tests in `tests/` directory

## What is tested

### Phase 0
- Cross-user data isolation (user A cannot access user B's data)
- pt-PT formatting helpers (money, date, distance)
- Domain money helpers

### Future phases
- Financial engine calculations
- CSV importer validation and parsing
- Duplicate detection
- Provenance tracking

## Running tests

```bash
cd nextjs_space
yarn test          # run all tests
yarn test:watch    # watch mode
```
