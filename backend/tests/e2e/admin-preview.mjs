import assert from "node:assert/strict";
import { mkdir } from "node:fs/promises";
import { join } from "node:path";
import { chromium } from "@playwright/test";

const baseURL = process.env.CATALOG_PREVIEW_BASE;
const assertion = process.env.CATALOG_PREVIEW_ASSERTION;
const output = process.env.CATALOG_PREVIEW_OUTPUT;
assert(baseURL && assertion && output, "Run through the SC-22 browser fixture.");
assert(["localhost", "127.0.0.1"].includes(new URL(baseURL).hostname));
await mkdir(output, { recursive: true });

const browser = await chromium.launch();
try {
  const context = await browser.newContext({
    baseURL,
    viewport: { width: 1320, height: 920 },
    extraHTTPHeaders: { "Cf-Access-Jwt-Assertion": assertion },
  });
  const page = await context.newPage();
  page.setDefaultTimeout(8000);
  await page.goto("/admin");
  await page.getByRole("heading", { name: "Overview" }).waitFor();
  assert.equal(await page.locator('nav[aria-label="Admin"] [aria-current="page"]').count(), 1);
  assert.equal(await page.locator("html").evaluate(node => node.scrollWidth), 1320);
  await page.screenshot({ path: join(output, "admin-overview.png") });
  await page.emulateMedia({ colorScheme: "dark", reducedMotion: "reduce" });
  await page.screenshot({ path: join(output, "admin-overview-dark.png") });
  await page.emulateMedia({ colorScheme: "light", reducedMotion: "reduce" });
  await page.getByRole("link", { name: "Add product" }).click();
  await page.getByRole("heading", { name: "Add product" }).waitFor();
  for (const [name, value] of Object.entries({
    barcode: "1234567890128",
    name: "Masala Chana",
    brand: "Kāfi Kitchen",
    quantity: "180 g",
    servingSize: "30 g",
    ingredients: "Chickpeas, oil, chilli, salt",
    kcal: "350",
    protein_g: "18",
    carbs_g: "56",
    fat_g: "6",
    fiber_g: "9",
  })) await page.locator(`[name="${name}"]`).fill(value);
  await page.getByLabel("Source", { exact: true }).selectOption("label_photo");
  await page.screenshot({ path: join(output, "admin-add-product.png"), fullPage: true });

  const [published] = await Promise.all([
    page.waitForResponse(response => response.request().method() === "POST" && response.url().endsWith("/admin/catalog/new")),
    page.getByRole("button", { name: "Publish product" }).click(),
  ]);
  assert.equal(published.status(), 302, await page.locator("body").innerText());
  await page.getByRole("heading", { name: "Edit product" }).waitFor();
  assert.equal(await page.locator('[name="name"]').inputValue(), "Masala Chana");
  await page.getByRole("status").filter({ hasText: "Product published." }).waitFor();
  assert.equal(await page.locator(".result-notice.success").evaluate(node => getComputedStyle(node).animationName), "none");
  await page.emulateMedia({ reducedMotion: "no-preference" });
  assert.equal(await page.locator(".result-notice.success").evaluate(node => getComputedStyle(node).animationName), "notice-pulse");
  await page.emulateMedia({ reducedMotion: "reduce" });
  const queued = await context.request.post("/admin/mcp", {
    data: {
      jsonrpc: "2.0", id: 1, method: "tools/call",
      params: { name: "update_product", arguments: {
        barcode: "1234567890128", changes: { nutrients: { sodium: 140 } }, reason: "Sodium printed on the updated label",
      } },
    },
  });
  assert.equal(queued.status(), 200);
  assert.equal((await queued.json()).result.structuredContent.status, "queued_for_review");
  await page.getByRole("link", { name: "Review queue" }).click();
  await page.getByRole("link", { name: "01234567890128" }).click();
  await page.getByText("MCP proposal", { exact: false }).waitFor();
  await page.screenshot({ path: join(output, "admin-review.png"), fullPage: true });
  await page.getByRole("button", { name: "Approve", exact: true }).click();
  await page.getByText("No drafts waiting for review.").waitFor();
  await page.getByRole("status").filter({ hasText: "Draft approved." }).waitFor();

  await page.getByRole("link", { name: "Add draft", exact: true }).click();
  for (const [name, value] of Object.entries({
    barcode: "96385074", name: "Rice crackers", kcal: "350", protein_g: "4", carbs_g: "61", fat_g: "10",
  })) await page.locator(`[name="${name}"]`).fill(value);
  await page.getByLabel("Source", { exact: true }).selectOption("label_photo");
  await page.screenshot({ path: join(output, "admin-add-draft.png"), fullPage: true });
  await page.getByRole("button", { name: "Save draft", exact: true }).click();
  await page.getByText("Admin draft", { exact: false }).waitFor();
  await page.getByRole("status").filter({ hasText: "Draft saved to the review queue." }).waitFor();
  await page.getByRole("link", { name: "Edit before approving" }).click();
  await page.locator('[name="name"]').fill("Rice and sesame crackers");
  await page.locator('[name="reason"]').fill("Corrected the product name");
  await page.getByRole("button", { name: "Save draft", exact: true }).click();
  await page.getByRole("heading", { name: "Rice and sesame crackers" }).waitFor();
  await page.getByRole("status").filter({ hasText: "Revised draft saved." }).waitFor();
  await page.getByRole("link", { name: "Delete draft", exact: true }).click();
  await page.getByRole("heading", { name: "Delete draft", exact: true }).waitFor();
  // WS-08 / LK-22: the entire native confirmation label is a touch target,
  // not just the tiny checkbox. Check narrow layout before the real fixture submit.
  await page.setViewportSize({ width: 393, height: 852 });
  const confirmationLabel = page.locator('form[action*="/delete/"] label.check');
  assert(await confirmationLabel.evaluate(node => node.getBoundingClientRect().height) >= 44);
  await page.setViewportSize({ width: 1320, height: 920 });
  const deleteForm = page.locator('form[action*="/delete/"]');
  await deleteForm.locator('[name="reason"]').fill("Pending draft fixture complete");
  await deleteForm.getByRole("checkbox", { name: "Confirm deletion" }).check();
  await deleteForm.getByRole("button", { name: "Delete this draft" }).click();
  await page.getByText("No drafts waiting for review.").waitFor();
  await page.getByRole("status").filter({ hasText: "Draft deleted." }).waitFor();

  await page.getByRole("link", { name: "Product catalog", exact: true }).click();
  await page.getByRole("searchbox").fill("kafi");
  await page.getByRole("button", { name: "Search" }).click();
  await page.getByRole("link", { name: "Masala Chana" }).waitFor();
  await page.getByText("Approved", { exact: true }).waitFor();
  await page.screenshot({ path: join(output, "admin-catalog.png"), fullPage: true });
  const catalogLink = page.getByRole("link", { name: "Masala Chana" });
  assert(await catalogLink.evaluate(node => node.getBoundingClientRect().height) < 44,
    "Desktop catalog keeps its compact row link");
  await page.setViewportSize({ width: 393, height: 852 });
  assert(await catalogLink.evaluate(node => node.getBoundingClientRect().height) >= 44);
  await page.getByRole("link", { name: "Add product" }).click();
  await page.getByRole("heading", { name: "Add product" }).waitFor();
  const documentWidth = await page.locator("html").evaluate(node => node.scrollWidth);
  assert.equal(documentWidth, 393);
  assert(await page.getByRole("button", { name: "Publish product" }).evaluate(node => node.getBoundingClientRect().height) >= 44);
  assert(await page.locator('nav[aria-label="Admin"] a').first().evaluate(node => node.getBoundingClientRect().height) >= 44);
  const moreNutrients = page.locator("summary").filter({ hasText: "More nutrients" });
  assert(await moreNutrients.evaluate(node => node.getBoundingClientRect().height) >= 44);
  const backLink = page.locator("a.back");
  assert(await backLink.evaluate(node => node.getBoundingClientRect().height) >= 44);
  await moreNutrients.focus();
  await page.keyboard.press("Enter");
  assert(await moreNutrients.evaluate(node => node.parentElement.open),
    "Native disclosure remains keyboard operable");
  await page.screenshot({ path: join(output, "admin-phone.png"), fullPage: true });
} finally {
  await browser.close();
}
