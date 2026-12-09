import {
  useEffect,
  useLayoutEffect,
  useId,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from "react";
import { Check, ChevronDown, X } from "lucide-react";
import "./combobox.css";

export interface ComboboxOption {
  value: string;
  label: string;
  searchText?: string;
  disabled?: boolean;
}
export interface ComboboxProps {
  id: string;
  value: string;
  onChange: (value: string) => void;
  options: readonly ComboboxOption[];
  placeholder?: string;
  selectedLabel?: string;
  required?: boolean;
  disabled?: boolean;
  loading?: boolean;
  error?: string;
  onRetry?: () => void;
  footer?: ReactNode;
  "aria-describedby"?: string;
}

export function searchText(value: string) {
  return value
    .normalize("NFD")
    .replace(/\p{M}/gu, "")
    .toLocaleLowerCase("es")
    .trim();
}

/** El texto permite buscar; solo elegir una opción establece el identificador. */
export function Combobox({
  id,
  value,
  onChange,
  options,
  placeholder,
  selectedLabel,
  required,
  disabled,
  loading,
  error,
  onRetry,
  footer,
  "aria-describedby": describedBy,
}: ComboboxProps) {
  const uid = useId();
  const listId = `${uid}-list`;
  const statusId = `${uid}-status`;
  const input = useRef<HTMLInputElement>(null);
  const popup = useRef<HTMLDivElement>(null);
  const [open, setOpen] = useState(false);
  const [query, setQuery] = useState<string | null>(null);
  const [highlight, setHighlight] = useState<string | null>(null);
  const selected = options.find((option) => option.value === value);
  const text = query ?? (value ? (selected?.label ?? selectedLabel ?? "") : "");
  const filtered = useMemo(() => {
    const needle = searchText(query ?? "");
    return options.filter((option) =>
      searchText(`${option.label} ${option.searchText ?? ""}`).includes(needle),
    );
  }, [options, query]);
  const enabled = filtered.filter((option) => !option.disabled);
  const active =
    enabled.find((option) => option.value === highlight) ?? enabled[0];
  const activeIndex = active ? filtered.indexOf(active) : -1;
  const activeId = activeIndex < 0 ? undefined : `${uid}-option-${activeIndex}`;

  useLayoutEffect(() => {
    if (!open) return;
    function position() {
      const control = input.current?.parentElement;
      const panel = popup.current;
      if (!control || !panel) return;
      const rect = control.getBoundingClientRect();
      const viewport = window.visualViewport;
      const top = viewport?.offsetTop ?? 0;
      const bottom = top + (viewport?.height ?? window.innerHeight);
      const below = bottom - rect.bottom - 12;
      const above = rect.top - top - 12;
      const up = below < 180 && above > below;
      panel.style.top = up ? "auto" : "calc(100% + 6px)";
      panel.style.bottom = up ? "calc(100% + 6px)" : "auto";
      panel.style.maxHeight = `${Math.max(64, Math.min(360, up ? above : below))}px`;
    }
    position();
    window.addEventListener("resize", position);
    window.addEventListener("scroll", position, true);
    window.visualViewport?.addEventListener("resize", position);
    return () => {
      window.removeEventListener("resize", position);
      window.removeEventListener("scroll", position, true);
      window.visualViewport?.removeEventListener("resize", position);
    };
  }, [open]);

  useEffect(() => {
    input.current?.setCustomValidity(
      required && !value ? "Elige una opción de la lista." : "",
    );
  }, [required, value, text]);
  useEffect(() => {
    if (open && activeId)
      document.getElementById(activeId)?.scrollIntoView?.({ block: "nearest" });
  }, [open, activeId]);

  function choose(option: ComboboxOption) {
    if (option.disabled || input.current?.matches(":disabled")) return;
    onChange(option.value);
    setQuery(null);
    setOpen(false);
    setHighlight(option.value);
  }
  return (
    <div
      className="combobox"
      onBlur={(event) => {
        if (!event.currentTarget.contains(event.relatedTarget)) {
          setOpen(false);
          setQuery(null);
        }
      }}
    >
      <div className="combobox-control">
        <input
          ref={input}
          id={id}
          className="combobox-input"
          type="text"
          role="combobox"
          value={text}
          placeholder={placeholder}
          required={required}
          disabled={disabled}
          autoComplete="off"
          aria-autocomplete="list"
          aria-haspopup="listbox"
          aria-expanded={open}
          aria-controls={listId}
          aria-activedescendant={
            open && !loading && !error ? activeId : undefined
          }
          aria-describedby={
            [
              describedBy,
              open && (loading || error || filtered.length === 0)
                ? statusId
                : "",
            ]
              .filter(Boolean)
              .join(" ") || undefined
          }
          onFocus={() => {
            setOpen(true);
            setQuery(null);
            setHighlight(value || null);
          }}
          onClick={() => setOpen(true)}
          onInvalid={() => setOpen(true)}
          onChange={(event) => {
            setQuery(event.target.value);
            setHighlight(null);
            setOpen(true);
            onChange("");
          }}
          onKeyDown={(event) => {
            if (event.nativeEvent.isComposing) return;
            if (event.key === "ArrowDown" || event.key === "ArrowUp") {
              event.preventDefault();
              const index = enabled.findIndex(
                (option) => option.value === active?.value,
              );
              const next = !open
                ? event.key === "ArrowDown"
                  ? 0
                  : enabled.length - 1
                : (index +
                    (event.key === "ArrowDown" ? 1 : -1) +
                    enabled.length) %
                  enabled.length;
              setOpen(true);
              setHighlight(enabled[next]?.value ?? null);
            } else if (event.key === "Enter") {
              event.preventDefault();
              if (open && !loading && !error && active) choose(active);
              else setOpen(true);
            } else if (event.key === "Escape") {
              if (open) {
                event.preventDefault();
                event.stopPropagation();
              }
              setOpen(false);
              setQuery(null);
            } else if (event.key === "Tab") {
              setOpen(false);
              setQuery(null);
            }
          }}
        />
        {(value || query) && (
          <button
            type="button"
            className="combobox-icon"
            aria-label="Limpiar selección"
            disabled={disabled}
            onMouseDown={(event) => event.preventDefault()}
            onClick={() => {
              onChange("");
              setQuery("");
              setHighlight(null);
              input.current?.focus();
              setOpen(true);
            }}
          >
            <X aria-hidden="true" />
          </button>
        )}
        <button
          type="button"
          className="combobox-icon"
          aria-label="Mostrar opciones"
          disabled={disabled}
          onMouseDown={(event) => event.preventDefault()}
          onClick={() => {
            input.current?.focus();
            setQuery(null);
            setHighlight(value || null);
            setOpen(true);
          }}
        >
          <ChevronDown aria-hidden="true" />
        </button>
        {open && (
          <div className="combobox-popup" ref={popup}>
            <ul
              id={listId}
              role="listbox"
              aria-label="Opciones disponibles"
              aria-busy={loading}
            >
              {!loading &&
                !error &&
                filtered.map((option, index) => (
                  <li
                    key={option.value}
                    id={`${uid}-option-${index}`}
                    role="option"
                    data-value={option.value}
                    aria-selected={option.value === value}
                    aria-disabled={option.disabled || undefined}
                    className={`combobox-option${active?.value === option.value ? " is-active" : ""}`}
                    onMouseDown={(event) => event.preventDefault()}
                    onMouseMove={() => {
                      if (!option.disabled) setHighlight(option.value);
                    }}
                    onClick={() => choose(option)}
                  >
                    <span>{option.label}</span>
                    {option.value === value && <Check aria-hidden="true" />}
                  </li>
                ))}
            </ul>
            {(loading || error || filtered.length === 0) && (
              <div id={statusId} className="combobox-status" role="status">
                {loading
                  ? "Cargando opciones…"
                  : error || "No se encontraron coincidencias"}
                {!loading && error && onRetry && (
                  <button
                    className="button button-outline"
                    type="button"
                    onClick={onRetry}
                  >
                    Reintentar
                  </button>
                )}
              </div>
            )}
          </div>
        )}
      </div>
      {footer && <div className="combobox-footer">{footer}</div>}
    </div>
  );
}
