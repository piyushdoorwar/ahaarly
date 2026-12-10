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

  await page.getByRole("link", { name: "Catalog", exact: true }).click();
  await page.getByRole("searchbox").fill("kafi");
  await page.getByRole("button", { name: "Search" }).click();
  await page.getByRole("link", { name: "Masala Chana" }).waitFor();
  await page.screenshot({ path: join(output, "admin-catalog.png"), fullPage: true });
  await page.setViewportSize({ width: 393, height: 852 });
  await page.getByRole("link", { name: "Add product" }).click();
  await page.getByRole("heading", { name: "Add product" }).waitFor();
  const documentWidth = await page.locator("html").evaluate(node => node.scrollWidth);
  assert.equal(documentWidth, 393);
  await page.screenshot({ path: join(output, "admin-phone.png"), fullPage: true });
} finally {
  await browser.close();
}
