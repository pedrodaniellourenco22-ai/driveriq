# DriverIQ — Finance Definitions (stub)

These definitions are approved but **not yet implemented** (Phase 2).

| Term | Definition |
|---|---|
| **Receita bruta** | Sum of fares and tips actually recorded. |
| **Custos conhecidos** | Costs with source `manual` or `imported`. |
| **Custos estimados** | Costs derived from assumptions (e.g. consumption × energy price). Always shown separately and labelled. |
| **Resultado após custos conhecidos** | Revenue − known costs. |
| **Resultado estimado** | Revenue − known costs − estimated costs. Labelled “estimado”. |
| **Lucro líquido** | Shown only when the completeness checklist is satisfied. Otherwise the UI shows “Resultado após custos conhecidos” and lists what is missing. |

## Net-profit gate

Requires: platform fees + energy/fuel recorded, and fixed vehicle costs (insurance, rental or depreciation, IUC, maintenance) configured. If any required category is missing, no net profit is displayed.

## Open decisions (before Phase 2)

- **Fare definition.** `trips.gross_fare_cents` must state whether it is the fare *before* or *after*
  platform commission. Platforms may report this differently, so the meaning must be stored per source,
  not assumed.
- **"Lucro líquido" label.** Not shown anywhere until the accounting definition and completeness
  requirements are confirmed by the product owner.
- **Field-level provenance.** Row-level `source` exists today. Decide between a `field_provenance` table
  and per-field source columns for key values (fare, fee, distance, times).
- **Fixed-cost allocation.** Document how fixed costs are spread across days, shifts and kilometres so
  they are never counted twice.

## Rules

- Money is stored as integer cents, never floats.
- NULL = unknown, never €0.
- Estimates are always labelled and visually distinct (dashed amber).
- Idle time and empty km are derived, never stored as facts.
- No invented data. DEMO data is flagged and labelled.
