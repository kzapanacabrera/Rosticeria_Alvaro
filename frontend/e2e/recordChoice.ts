import { expect, type Locator } from "@playwright/test";

export async function selectRecord(
  field: Locator,
  choice: string | { label: string } | { index: number },
) {
  await field.click();
  const listId = await field.getAttribute("aria-controls");
  const list = field.page().locator(`[id=${JSON.stringify(listId)}]`);
  const option =
    typeof choice === "string"
      ? list.locator(`[role="option"][data-value=${JSON.stringify(choice)}]`)
      : "label" in choice
        ? list.getByRole("option", { name: choice.label, exact: true })
        : list.getByRole("option").nth(choice.index);
  await option.click();
  await expect(field).toHaveAttribute("aria-expanded", "false");
}
