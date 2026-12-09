export function Brand({ compact = false }: { compact?: boolean }) {
  return (
    <div className={`brand ${compact ? "brand-compact" : ""}`}>
      <img
        src="/brand/alvaro-logo.png"
        alt="Alvaro Rosticería"
        style={{
          width: 64,
          height: 64,
          objectFit: "contain",
          background: "#25231f",
          borderRadius: 12,
          padding: 4,
        }}
      />
      <span>
        Alvaro <strong>Rosticería</strong>
        <small>Hecho para atender bien</small>
      </span>
    </div>
  );
}
