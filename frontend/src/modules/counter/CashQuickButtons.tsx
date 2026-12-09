import { bolivianos } from "../../shared/exact";

export function CashQuickButtons({
  exact,
  select,
  disabled = false,
}: {
  exact: string;
  select: (amount: string) => void;
  disabled?: boolean;
}) {
  return (
    <div
      className="cash-quick-buttons"
      role="group"
      aria-label="Efectivo rápido"
    >
      {["20.00", "50.00", "100.00", "200.00"].map((value) => (
        <button
          key={value}
          type="button"
          className="button button-outline"
          disabled={disabled}
          onClick={() => select(value)}
        >
          {bolivianos(value).replace(",00", "")}
        </button>
      ))}
      <button
        type="button"
        className="button button-outline cash-exact"
        disabled={disabled}
        onClick={() => select(exact)}
      >
        Monto exacto
      </button>
    </div>
  );
}
