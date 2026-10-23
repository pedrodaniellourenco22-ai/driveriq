# DriverIQ — Finance Definitions

Decisions confirmed by the product owner on 23/10/2026. Implemented in Phase 2.

## Trip value: "Recebido" is the primary value

| Field | Meaning | Required |
|---|---|---|
| **Recebido** (`net_received_cents`, new) | What the driver actually receives for the trip, after platform commission. **Primary value** for all earnings metrics. | No (NULL = unknown) |
| Pago pelo cliente (`gross_fare_cents`) | What the passenger paid, before commission. Optional detail. | No |
| Comissão (`platform_fee_cents`) | Platform commission. Optional detail. | No |
| Gorjeta (`tips_cents`) | Tip, if recorded separately from "Recebido". | No |

- When two of {Recebido, Pago pelo cliente, Comissão} are known and the third is not, the third is derived
  and marked **Calculado**. A typed value is never overwritten by a derived one.
- Earnings metrics (€/hora, €/km, resultado, conselheiro) use **Recebido only. Tips (gorjetas/gratificações)
  never count** (decided 23/10/2026): they are stored separately for reference but are not predictable.
  Trips without "Recebido" (typed or derived) are counted as missing, never as €0.

## Results and naming

| Term (UI) | Definition |
|---|---|
| **Recebido** | Sum of Recebido for the period (tips excluded). |
| **Custos conhecidos** | Costs with source `manual` or `imported` (shift costs + fixed-cost share + per-km costs with known km). |
| **Custos estimados** | Costs derived from assumptions (e.g. consumption × energy price). Always shown separately and labelled. |
| **Resultado antes de impostos** | Recebido − custos conhecidos − custos estimados, shown with the estimated part labelled. |

- The label **"Lucro líquido" is not used**. The app does not calculate IRS, Segurança Social or IVA, so the
  final figure is always "Resultado antes de impostos".
- When required inputs are missing (no Recebido, no fixed costs configured, no energy cost), the result is
  shown as incomplete with the list of what is missing.

## Field-level provenance

- Trips and shifts get a `field_sources` JSON column, e.g. `{ "netReceived": "imported", "distance": "manual" }`,
  for the key values (Recebido, Pago pelo cliente, Comissão, Gorjeta, distância, horas, conta-km).
- Row-level `source` stays as the summary; `original_values` keeps the imported values before corrections.
- No separate `field_provenance` table (not needed for the MVP).

## Fixed-cost allocation (no double counting)

- **Fixed costs** (seguro, aluguer/prestação, IUC, licença…) are spread by **calendar days**:
  monthly value ÷ days in that month × days in the period (weekly ÷ 7, yearly ÷ days in the year).
  This is a **known** cost at period level.
- On a single shift, the fixed-cost share is shown only as **estimado** (the day's share split across that
  day's shifts by worked hours).
- **Per-km costs** (pneus, manutenção) × km driven. Km come from GPS when available, else the odometer;
  without either, the cost is **desconhecido**.
- **Energy/fuel**: only what is recorded as a shift cost counts as known. The estimate
  (consumption × price × km) is used **only** for shifts without a recorded fuel/charging cost, and is
  labelled **estimado**. A shift never has both.

## Working time

- The open shift shows a **live work-time counter**.
- Drivers can **pause** (meal, rest). Pauses are stored as intervals and **excluded** from worked hours.
- Worked hours = shift duration − pauses. €/hora uses worked hours.

## Distance: GPS, with and without passenger

- **Goal**: km per shift/day, split into **com passageiro** and **sem passageiro**, from GPS.
- **Constraint**: while working, the Uber/Bolt driver app is in the foreground. A web page in the background
  is suspended by the phone and stops receiving GPS. Reliable tracking needs an **installed app with
  background location** (planned: wrap this Next.js app with Capacitor, Android first, using a foreground
  service with a visible notification while a shift is open).
- **Split**: GPS points inside a trip's start/end time → com passageiro; the rest of the shift → sem
  passageiro. No guessing: without trip times, all km are "não atribuídos".
- **Privacy (RGPD)**: tracking only while a shift is open, visible indicator, raw points kept only for
  the period needed to compute distances (retention to be set), delete with the user's data.
- Until GPS exists, the odometer stays as the source of total km and empty km remain an **estimate**
  (odometer − trip km).

## Rules

- Money is stored as integer cents, never floats.
- NULL = unknown, never €0.
- Estimates are always labelled and visually distinct (dashed amber).
- No invented data. DEMO data is flagged and labelled.
