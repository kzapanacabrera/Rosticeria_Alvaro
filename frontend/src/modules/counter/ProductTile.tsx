import { Image, Plus } from "lucide-react";
import { useState } from "react";
import { bolivianos } from "../../shared/exact";
import { MenuProduct } from "./types";

export function ProductTile({
  product,
  add,
  disabled,
}: {
  product: MenuProduct;
  add: () => void;
  disabled: boolean;
}) {
  const [failed, setFailed] = useState(false);
  const compactMoney = (value: string) => bolivianos(value).replace(/,00$/, "");
  const priceLabel = product.pricing?.variable
    ? `${compactMoney(product.pricing.minimum!)}–${compactMoney(product.pricing.maximum!).replace("Bs ", "")}`
    : bolivianos(product.price);
  return (
    <button
      className="counter-product"
      disabled={disabled || !product.available}
      onClick={add}
      aria-label={`Agregar ${product.name}, ${priceLabel}`}
    >
      <span className="counter-product-photo">
        {product.imageUrl && !failed ? (
          <img
            src={product.imageUrl}
            alt=""
            loading="lazy"
            onError={() => setFailed(true)}
          />
        ) : (
          <span className="counter-no-photo">
            <Image aria-hidden="true" />
            <span>Foto pendiente</span>
          </span>
        )}
      </span>
      <span className="counter-product-info">
        <span className="counter-product-category">{product.category}</span>
        <strong>{product.name}</strong>
        <span className="counter-product-price">
          {priceLabel} <Plus aria-hidden="true" />
        </span>
        {!product.available && (
          <span className="counter-unavailable">
            {product.unavailableReason ?? "No disponible"}
          </span>
        )}
      </span>
    </button>
  );
}
