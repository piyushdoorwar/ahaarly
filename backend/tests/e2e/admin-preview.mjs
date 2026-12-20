import assert from "node:assert/strict";
import { mkdir, writeFile } from "node:fs/promises";
import { join } from "node:path";
import { chromium } from "@playwright/test";
import { draftComparison,fieldContrast } from "./design-comparison.mjs";

const baseURL = process.env.CATALOG_PREVIEW_BASE;
const assertion = process.env.CATALOG_PREVIEW_ASSERTION;
const output = process.env.CATALOG_PREVIEW_OUTPUT;
assert(baseURL && assertion && output, "Run through the SC-22 browser fixture.");
assert(["localhost", "127.0.0.1"].includes(new URL(baseURL).hostname));
await mkdir(output, { recursive: true });

const browser = await chromium.launch();
const interactionSamples = [];
const feedbackBudgetMs = 400;

// Hold the real native form navigation until the next rendering opportunity.
// No server success is manufactured: continue forwards the actual POST, and
// lost-after deliberately commits through the same server before aborting delivery.
async function measuredAdminPost(page, button, label, {mode = "ordinary", expectedStatus = 302} = {}) {
  const action = await button.evaluate(el => el.form.action);
  const matches = url => url.href === action;
  const initialUrl = page.url();
  const target = request => request.method() === "POST" && request.url() === action;
  let release, entered, finished, posts = 0, upstreamStatus = null;
  const gate = new Promise(resolve => { release = resolve; });
  const intercepted = new Promise(resolve => { entered = resolve; });
  const handled = new Promise(resolve => { finished = resolve; });
  const lost = mode === "lost-before" || mode === "lost-after";
  let routeError;
  const handler = async route => {
    if (!target(route.request())) return route.continue();
    posts++;
    entered();
    await gate;
    try {
      if (mode === "lost-after") {
        const committed = await route.fetch({maxRedirects: 0, maxRetries: 0});
        upstreamStatus = committed.status();
        await route.abort("failed");
      } else if (mode === "lost-before") await route.abort("failed");
      else await route.continue();
    } catch (error) { routeError = error; }
    finally { finished(); }
  };
  await page.route(matches, handler);
  const terminal = lost
    ? page.waitForEvent("requestfailed", {predicate: target, timeout: 20000})
    : page.waitForResponse(response => target(response.request()), {timeout: 20000});
  terminal.catch(() => {});
  let observed;
  try {
    await button.scrollIntoViewIfNeeded();
    // DOM activation exercises native validation/form submission. Observe on the
    // next animation frame rather than measuring only synchronous handler time.
    observed = await button.evaluate(el => new Promise(resolve => {
      const form = el.form;
      const rect = el.getBoundingClientRect();
      const before = JSON.stringify([...new FormData(form)]);
      const successBefore = document.querySelectorAll(".result-notice.success").length;
      const started = performance.now();
      el.click();
      requestAnimationFrame(() => {
        const status = form.querySelector(".admin-form-status");
        const after = el.getBoundingClientRect();
        const style = getComputedStyle(status);
        const pending = status.textContent.includes("Submitting") &&
          status.getBoundingClientRect().height > 0 && style.visibility === "visible" &&
          style.display !== "none";
        const sample = {
          elapsedMs: performance.now() - started,
          pending, live: status.getAttribute("role") === "status",
          locked: el.getAttribute("aria-disabled") === "true",
          geometryStable: rect.width === after.width && rect.height === after.height,
          inputRetained: before === JSON.stringify([...new FormData(form)]),
          noOptimisticSuccess: document.querySelectorAll(".result-notice.success").length === successBefore,
          historyMarked: history.state?.ahaarlyAdminPostPending === true,
        };
        el.click();
        const duplicate = new SubmitEvent("submit", {bubbles: true, cancelable: true, submitter: el});
        resolve({...sample, duplicateBlocked: !form.dispatchEvent(duplicate)});
      });
    }));
    interactionSamples.push({label, mode, ...observed});
    assert(observed.elapsedMs <= feedbackBudgetMs, label + ": " + observed.elapsedMs + " ms");
    for (const key of ["pending","live","locked","geometryStable","inputRetained","noOptimisticSuccess","historyMarked","duplicateBlocked"])
      assert.equal(observed[key], true, label + ": " + key);
    // Wait for the route rather than a fixed delay to establish that a POST is pending.
    let timer;
    try {
      await Promise.race([intercepted, new Promise((_, reject) => {
        timer = setTimeout(() => reject(new Error(label + ": native POST was not dispatched")), 8000);
      })]);
    } finally { clearTimeout(timer); }
    if (mode !== "ordinary") await new Promise(resolve => setTimeout(resolve, 550));
    assert.equal(posts, 1, label + ": no repeat POST");
  } finally { release(); }
  try {
    const response = await terminal;
    await handled;
    if (routeError) throw routeError;
    assert.equal(posts, 1, label + ": final POST count");
    if (!lost) {
      assert.equal(response.status(), expectedStatus, label + ": server response");
      return;
    }
    assert.equal(upstreamStatus, mode === "lost-after" ? 302 : null);
    // Chromium may commit an error document on a failed navigation. Recover
    // the initiating GET via native Back; never reload a POST/error document.
    // The error document commits asynchronously after the aborted request; going
    // Back before it settles races that commit (stale URL or a detached page).
    await page.waitForURL(url => url.protocol === "chrome-error:", {timeout: 5000}).catch(() => {});
    await page.waitForLoadState("domcontentloaded").catch(() => {});
    const originalForm = await page.evaluate(() => Boolean(document.querySelector("main form[data-admin-pending]"))).catch(() => false);
    if (originalForm && page.url() === initialUrl) {
      // If the failed navigation leaves the source live, explicitly leave it
      // and use Back just as an operator would. This is not a fabricated marker.
      await page.goto("/admin");
    }
    await page.goBack({waitUntil:"domcontentloaded"});
    assert.equal(page.url(), initialUrl, label + ": returned to originating GET");
    const recovery = page.getByRole("region", {name:"Uncertain submission"});
    await recovery.getByRole("status").filter({hasText:"server may have committed"}).waitFor();
    assert.equal(await page.evaluate(() => history.state?.ahaarlyAdminPostPending), true);
    assert.equal(await page.locator(".result-notice.success").count(), 0);
    const check = recovery.getByRole("link", {name:"Check current records (new tab)"});
    const href = await check.getAttribute("href");
    assert.equal(await check.getAttribute("target"), "_blank");
    assert.equal(new URL(href, initialUrl).pathname, "/admin/review");
    const blocked = await page.locator("main form[method=post] button[type=submit], main form[method=post] button:not([type])").first()
      .evaluate(el => !el.form.dispatchEvent(new SubmitEvent("submit", {bubbles:true,cancelable:true,submitter:el})));
    assert.equal(blocked, true, label + ": retry requires explicit reconciliation");
    return {recovery, href};
  } finally { await page.unroute(matches, handler); }
}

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
  assert(await page.locator(".band").evaluate(el => el.getBoundingClientRect().height <= 96 && getComputedStyle(el).backgroundImage === "none"), "WS-14: compact neutral admin header");
  assert.equal(await page.getByRole("heading", {name:"Catalog priorities"}).count(),1);
  assert.equal(await page.locator(".dashboard-priorities .metric-link").count(),3);
  await page.screenshot({ path: join(output, "admin-overview.png") });
  await page.emulateMedia({ colorScheme: "dark", reducedMotion: "reduce" });
  assert.equal(await page.locator(".band").evaluate(el => getComputedStyle(el).backgroundImage), "none");
  await page.screenshot({ path: join(output, "admin-overview-dark.png") });
  await page.emulateMedia({ colorScheme: "light", reducedMotion: "reduce" });
  await page.locator('.dashboard-priorities a[href="/admin/catalog-demand"]').click();
  await page.getByRole("heading",{name:"Catalog demand"}).waitFor();
  const demandFilters = page.getByRole("navigation",{name:"Filter catalog demand by status"});
  assert.equal(await demandFilters.getByRole("link").count(),4);
  await demandFilters.getByRole("link",{name:/Pending review/}).click();
  assert.equal(new URL(page.url()).searchParams.get("status"),"pending");
  assert.equal(await demandFilters.locator('[aria-current="page"]').count(),1);
  await demandFilters.getByRole("link",{name:/All unresolved/}).click();
  await page.screenshot({path:join(output,"admin-catalog-demand-light.png"),fullPage:true});
  await page.emulateMedia({colorScheme:"dark",reducedMotion:"reduce"});
  await page.screenshot({path:join(output,"admin-catalog-demand-dark.png"),fullPage:true});
  await page.setViewportSize({width:393,height:852});
  assert.equal(await page.locator("html").evaluate(el=>el.scrollWidth),393);
  await page.screenshot({path:join(output,"admin-catalog-demand-phone-dark.png"),fullPage:true});
  await page.setViewportSize({width:1320,height:920});
  await page.emulateMedia({colorScheme:"light",reducedMotion:"reduce"});
  await page.goto("/admin");
  await page.getByRole("link", { name: "Add product" }).click();
  await page.getByRole("heading", { name: "Add product" }).waitFor();
  assert.equal(await page.locator(".product-editor .editor-section").count(), 4);
  assert.equal(await page.locator(".editor-actions [type=submit], .editor-actions button:not([type])").count(), 1);
  assert.equal(await page.locator(".editor-actions .admin-form-status").count(), 1);
  assert.equal(await page.locator(".editor-actions").evaluate(el=>getComputedStyle(el).position), "sticky");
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
  await page.locator('[name="nutritionClassification"]').selectOption("food");
  await page.locator('[name="nutritionClassificationEvidence"]').fill("Synthetic snack pack identifies roasted chana");
  await page.locator('[name="name"]').blur();
  const nutritionPreview = page.locator("[data-nutrition-preview-result]");
  const nutritionStatus = page.locator("[data-nutrition-status]");
  await nutritionStatus.filter({ hasText: "Preview recalculated. Nothing saved." }).waitFor();
  await nutritionPreview.locator(".nutrition-pill").filter({ hasText: /^High in protein$/ }).waitFor();
  await page.locator('[name="protein_g"]').fill("5");
  await nutritionStatus.filter({ hasText: "Preview recalculated. Nothing saved." }).waitFor();
  assert.equal(await nutritionPreview.locator(".nutrition-pill").filter({ hasText: /^High in protein$/ }).count(), 0);
  await page.locator('[name="protein_g"]').fill("18");
  await nutritionStatus.filter({ hasText: "Preview recalculated. Nothing saved." }).waitFor();
  await nutritionPreview.locator(".nutrition-pill").filter({ hasText: /^High in protein$/ }).waitFor();
  await page.screenshot({path:join(output,"admin-nutrition-preview-light.png"),fullPage:true});
  await page.emulateMedia({colorScheme:"dark",reducedMotion:"reduce"});
  await page.screenshot({path:join(output,"admin-nutrition-preview-dark.png"),fullPage:true});
  await page.emulateMedia({colorScheme:"light",reducedMotion:"reduce"});
  // LI-26/27b: use rendered colors, actual mobile layout and native keyboard activation.
  const sugarField = page.locator('[name="sugar"]');
  await sugarField.evaluate(el => { const details = el.closest("details"); if (details) details.open = true; });
  await sugarField.fill("30");
  await nutritionStatus.filter({hasText:"Preview recalculated. Nothing saved."}).waitFor();
  await nutritionPreview.locator(".nutrition-pill.concern").first().waitFor();
  await nutritionPreview.locator(".nutrition-pill.strength").first().waitFor();
  await page.setViewportSize({ width: 320, height: 720 });
  for (const colorScheme of ["light", "dark"]) {
    await page.emulateMedia({ colorScheme, reducedMotion: "reduce" });
    assert.equal(await page.locator("html").evaluate(el => el.scrollWidth), 320);
    assert.equal(await page.locator(".editor-actions").evaluate(el=>getComputedStyle(el).position), "static");
    const ratios = await nutritionPreview.locator(".nutrition-pill").evaluateAll(pills => {
      function lum(color) {
        const values = color.match(/[\d.]+/g).slice(0,3).map(Number).map(n=>n/255)
          .map(n=>n<=.04045?n/12.92:((n+.055)/1.055)**2.4);
        return .2126*values[0]+.7152*values[1]+.0722*values[2];
      }
      return pills.map(pill=>{
        const style=getComputedStyle(pill), a=lum(style.color), b=lum(style.backgroundColor);
        return (Math.max(a,b)+.05)/(Math.min(a,b)+.05);
      });
    });
    assert(ratios.length > 0 && ratios.every(r=>r>=4.5), "Nutrition badge contrast: "+ratios.join(","));
    const recalculate = page.getByRole("button", { name: "Recalculate preview" });
    assert(await recalculate.evaluate(el=>el.getBoundingClientRect().height)>=44);
    await recalculate.focus();
    await page.keyboard.press("Enter");
    await nutritionStatus.filter({hasText:"Preview recalculated. Nothing saved."}).waitFor();
    await page.screenshot({path:join(output,"admin-nutrition-mobile-"+colorScheme+".png"),fullPage:true});
  }
  await page.setViewportSize({ width: 1320, height: 920 });
  await page.emulateMedia({ colorScheme: "light", reducedMotion: "reduce" });
  await sugarField.fill("");
  await nutritionStatus.filter({hasText:"Preview recalculated. Nothing saved."}).waitFor();
  await fieldContrast(page,'[name="name"]');
  assert.equal(await page.locator(".panel").first().evaluate(e=>getComputedStyle(e).paddingLeft),"16px");
  await page.screenshot({ path: join(output, "admin-add-product.png"), fullPage: true });
  await page.emulateMedia({colorScheme:"dark",reducedMotion:"reduce"});
  await fieldContrast(page,'[name="name"]');
  await page.screenshot({path:join(output,"admin-add-product-dark.png"),fullPage:true});
  await page.emulateMedia({colorScheme:"light",reducedMotion:"reduce"});

  // WS-08/10: real server validation preserves entered values and allows correction.
  await page.locator('[name="barcode"]').fill("123");
  const [invalid] = await Promise.all([
    page.waitForResponse(response => response.request().method() === "POST" && response.url().endsWith("/admin/catalog/new")),
    page.getByRole("button", { name: "Publish product" }).click(),
  ]);
  assert.equal(invalid.status(), 400);
  await page.getByRole("alert").filter({ hasText: "Check the highlighted fields" }).waitFor();
  assert.equal(await page.locator('[name="name"]').inputValue(), "Masala Chana");
  await page.locator('[name="barcode"]').fill("1234567890128");
  await page.locator("[data-nutrition-status]").filter({ hasText: "Preview recalculated. Nothing saved." }).waitFor();

  // Delay a real fixture POST, not a synthetic success. The browser must acknowledge
  // immediately, keep geometry/input stable and ignore a repeated submit.
  let releasePost;
  const gate = new Promise(resolve => { releasePost = resolve; });
  let posts = 0;
  const routePattern = "**/admin/catalog/new";
  await page.route(routePattern, async route => {
    if (route.request().method() === "POST") {
      posts++;
      await gate;
    }
    await route.continue();
  });
  const publish = page.getByRole("button", { name: "Publish product" });
  const before = await publish.boundingBox();
  const response = page.waitForResponse(r => r.request().method() === "POST" && r.url().endsWith("/admin/catalog/new"), { timeout: 20000 });
  // Attach a rejection handler immediately so a failed intermediate assertion is
  // not masked by an unhandled response timeout during fixture teardown.
  response.catch(() => {});
  try {
    // Inspect DOM synchronously in the activation task; Playwright locators
    // intentionally wait for navigation and would deadlock on the held POST.
    const observed = await publish.evaluate(button => {
      const started = performance.now();
      button.click();
      const status = button.form.querySelector(".admin-form-status");
      const rect = button.getBoundingClientRect();
      const state = {
        elapsed: performance.now() - started,
        text: status.textContent,
        visible: status.getBoundingClientRect().height > 0,
        disabled: button.getAttribute("aria-disabled"),
        width: rect.width, height: rect.height,
        name: button.form.elements.namedItem("name").value,
        success: document.querySelectorAll(".result-notice.success").length,
      };
      button.click();
      const duplicate = new SubmitEvent("submit", { bubbles: true, cancelable: true, submitter: button });
      return { ...state, duplicateBlocked: !button.form.dispatchEvent(duplicate) };
    });
    assert(observed.elapsed <= 400 && observed.visible && observed.text.includes("Submitting"));
    assert.equal(observed.disabled, "true");
    assert.equal(observed.width, before.width);
    assert.equal(observed.height, before.height);
    assert.equal(observed.name, "Masala Chana");
    assert.equal(observed.success, 0);
    assert.equal(observed.duplicateBlocked, true);
    await new Promise(resolve => setTimeout(resolve, 500));
    assert.equal(posts, 1);
  } finally {
    releasePost();
  }
  const published = await response;
  await page.unroute(routePattern);
  assert.equal(published.status(), 302, await page.locator("body").innerText());
  await page.getByRole("heading", { name: "Edit product" }).waitFor();
  assert.equal(await page.locator('[name="name"]').inputValue(), "Masala Chana");
  await page.getByRole("status").filter({ hasText: "Product published." }).waitFor();

  // WS-10 / LK-26: copy a persisted public product identifier only on explicit activation.
  await context.grantPermissions(["clipboard-read", "clipboard-write"], { origin: new URL(baseURL).origin });
  const copy = page.getByRole("button", { name: "Copy barcode", exact: true });
  const copyBounds = await copy.boundingBox();
  await copy.click();
  await page.getByRole("status").filter({ hasText: "Barcode copied." }).waitFor();
  assert.equal(await page.evaluate(() => navigator.clipboard.readText()), "01234567890128");
  assert.equal(await copy.innerText(), "Copied");
  assert.deepEqual(await copy.boundingBox(), copyBounds);
  await page.waitForFunction(() => document.querySelector(".admin-copy-button").textContent === "Copy barcode");

  // Denied clipboard access must not claim success; the rendered GTIN remains selectable.
  await page.evaluate(() => Object.defineProperty(navigator, "clipboard", {
    configurable: true, value: { writeText: async () => { throw new DOMException("Denied", "NotAllowedError"); } },
  }));
  await copy.focus();
  await page.keyboard.press("Enter");
  await page.getByRole("status").filter({ hasText: "Copy failed. Select the barcode to copy manually." }).waitFor();
  assert.equal(await copy.innerText(), "Copy barcode");
  assert.equal(await page.locator(".admin-copy-value").innerText(), "01234567890128");
  await page.evaluate(() => Object.defineProperty(navigator, "clipboard", { configurable: true, value: undefined }));
  await copy.click();
  await page.getByRole("status").filter({ hasText: "Clipboard unavailable. Select the barcode to copy manually." }).waitFor();
  assert.deepEqual(await copy.boundingBox(), copyBounds);
  assert.equal(await page.locator(".admin-copy-value").evaluate(node => getComputedStyle(node).userSelect), "text");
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
  await page.goto("/admin");
  await page.getByRole("link", { name: /MCP.*View/ }).click();
  assert.equal(new URL(page.url()).searchParams.get("source"), "via_mcp");
  await page.getByRole("link", { name: "01234567890128" }).waitFor();
  const reviewRow = page.locator('tr[data-review-row="01234567890128"]');
  assert.equal(await reviewRow.locator(".review-brand").evaluate(el => getComputedStyle(el).display), "block");
  assert.equal(await reviewRow.locator(".review-product").evaluate(el => getComputedStyle(el).whiteSpace), "normal");
  assert.equal(await page.locator("form[data-review-bulk] .scroll").evaluate(el => getComputedStyle(el).paddingTop), "0px");
  assert.match(await page.locator(".review-queue-summary").innerText(), /product group\(s\) on this page/);
  await page.screenshot({path:join(output,"admin-review-queue-light.png"),fullPage:true});
  await page.emulateMedia({colorScheme:"dark",reducedMotion:"reduce"});
  await page.screenshot({path:join(output,"admin-review-queue-dark.png"),fullPage:true});
  await page.setViewportSize({width:393,height:852});
  assert.equal(await page.locator("html").evaluate(el=>el.scrollWidth),393);
  assert(await reviewRow.locator(".review-product > a").evaluate(el=>el.getBoundingClientRect().height)>=44);
  await page.screenshot({path:join(output,"admin-review-queue-phone-dark.png"),fullPage:true});
  await page.setViewportSize({width:1320,height:920});
  await page.emulateMedia({colorScheme:"light",reducedMotion:"reduce"});
  await page.getByRole("searchbox").fill("01234567890128");
  await page.locator('select[name="action"]').selectOption("update");
  await page.getByRole("button", { name: "Search", exact: true }).click();
  await page.getByRole("link", { name: "01234567890128" }).waitFor();
  await page.locator('select[name="source"]').selectOption("android");
  await page.getByRole("button", { name: "Search", exact: true }).click();
  await page.getByText("No drafts match these filters.").waitFor();
  await page.locator('select[name="source"]').selectOption("via_mcp");
  await page.getByRole("button", { name: "Search", exact: true }).click();
  await page.getByRole("link", { name: "01234567890128" }).click();
  assert.equal(new URL(page.url()).searchParams.get("q"), "01234567890128");
  await page.getByRole("link", { name: "Back to review queue" }).click();
  assert.equal(await page.getByRole("searchbox").inputValue(), "01234567890128");
  assert.equal(await page.locator('select[name="source"]').inputValue(), "via_mcp");
  assert.equal(await page.locator('select[name="action"]').inputValue(), "update");
  await page.waitForFunction(() => document.activeElement.matches(".review-product [data-review-open]"));
  await page.getByRole("link", { name: "01234567890128" }).click();
  await page.getByText("MCP proposal", { exact: true }).waitFor();
  await page.getByRole("heading", { name: "Draft preview · LI-2026-2" }).waitFor();
  // WS-14f: a workbench with the decision in the strip and the current version as a column.
  assert.equal(await page.locator("[data-review-proposal]").count(), 1);
  assert.equal(await page.locator("[data-review-current]").count(), 1);
  const nutrientRows = page.locator("[data-review-nutrients] tbody tr");
  assert.equal(await nutrientRows.first().evaluate(el=>el.classList.contains("changed")), true);
  assert.match(await nutrientRows.first().innerText(), /Changed/);
  assert.match(await nutrientRows.first().innerText(), /Previously/);
  assert.match(await page.locator("[data-change-summary]").innerText(), /changed field/);
  const strip = page.locator("[data-review-strip]");
  const decision = strip.locator("[data-admin-action-bar]");
  assert.equal(await page.locator("[data-admin-action-bar]").count(), 1);
  assert.equal(await decision.locator(".admin-form-status").count(), 1);
  assert.equal(await strip.locator("details.review-overflow summary").count(), 1);
  assert.equal(await strip.locator("[data-review-keys]").isVisible(), true);
  assert.equal(await page.locator(".admin-copy-value").innerText(), "01234567890128");
  await page.setViewportSize({ width: 1440, height: 900 });
  const dataBox = await page.locator("[data-review-data]").boundingBox();
  const assessmentBox = await page.locator("[data-review-assessment]").boundingBox();
  assert(dataBox.x < assessmentBox.x && Math.abs(dataBox.y-assessmentBox.y)<4, "Two panes side by side at 1440");
  assert(await page.locator("main").evaluate(el=>el.scrollHeight - el.clientHeight) <= 1, "The page itself does not scroll");
  for (const pane of ["[data-review-data]", "[data-review-assessment]"]) {
    for (const position of ["end", "start"]) {
      await page.locator(pane).evaluate((el, at) => { el.scrollTop = at === "end" ? el.scrollHeight : 0; }, position);
      const approve = await decision.getByRole("button", {name:"Approve",exact:true}).boundingBox();
      assert(approve.y >= 0 && approve.y + approve.height <= 900, "Approve stays in view while " + pane + " scrolls");
    }
  }
  await page.screenshot({path:join(output,"admin-review-workbench-1440.png")});
  await page.setViewportSize({ width: 390, height: 844 });
  assert.equal(await page.locator("html").evaluate(el=>el.scrollWidth),390);
  const narrowData = await page.locator("[data-review-data]").boundingBox();
  const narrowAssessment = await page.locator("[data-review-assessment]").boundingBox();
  assert(narrowAssessment.y < narrowData.y, "Below 1200px the assessment comes before the data");
  assert(await page.getByRole("button", { name: "Copy barcode", exact: true }).evaluate(node => node.getBoundingClientRect().height) >= 44);
  assert.match(await decision.getAttribute("aria-label"), /Decision for MCP proposal, draft/);
  assert.match(await decision.locator(".review-decision-context").innerText(), /MCP proposal/);
  assert(await decision.getByRole("button", {name:"Approve",exact:true}).evaluate(el=>el.getBoundingClientRect().height)>=44);
  await page.emulateMedia({colorScheme:"dark",reducedMotion:"reduce"});
  await page.screenshot({path:join(output,"admin-review-detail-mobile-dark.png"),fullPage:true});
  await page.setViewportSize({ width: 1320, height: 920 });
  await page.screenshot({path:join(output,"admin-review-detail-dark.png"),fullPage:true});
  await page.emulateMedia({colorScheme:"light",reducedMotion:"reduce"});
  await page.screenshot({ path: join(output, "admin-review.png"), fullPage: true });
  await measuredAdminPost(page, page.getByRole("button", { name: "Approve", exact: true }), "approve-update", {mode:"ordinary"});
  await page.getByText("No drafts match these filters.").waitFor();
  await page.getByRole("status").filter({ hasText: "Draft approved." }).waitFor();
  await page.waitForFunction(() => document.activeElement.matches('input[type="search"]'));
  assert.equal(new URL(page.url()).searchParams.has("receipt"), false);
  assert.equal(await page.getByRole("searchbox").inputValue(), "01234567890128");
  await page.reload();
  assert.equal(await page.getByRole("status").filter({ hasText: "Draft approved." }).count(), 0);
  await page.goto("/admin/review?q=01234567890128&source=via_mcp&action=update&notice=draft-approved");
  assert.equal(await page.getByRole("status").filter({ hasText: "Draft approved." }).count(), 0);
  assert.equal(await page.locator('select[name="source"]').inputValue(), "via_mcp");
  assert.equal(await page.locator('select[name="action"]').inputValue(), "update");
  await page.getByRole("link", { name: "Clear filters" }).click();

  await page.getByRole("link", { name: "Add draft", exact: true }).click();
  for (const [name, value] of Object.entries({
    barcode: "96385074", name: "Rice crackers", kcal: "350", protein_g: "4", carbs_g: "61", fat_g: "10",
  })) await page.locator(`[name="${name}"]`).fill(value);
  await page.getByLabel("Source", { exact: true }).selectOption("label_photo");
  await page.screenshot({ path: join(output, "admin-add-draft.png"), fullPage: true });
  await page.getByRole("button", { name: "Save draft", exact: true }).click();
  await page.getByText("Admin draft", { exact: true }).waitFor();
  await page.getByRole("status").filter({ hasText: "Draft saved to the review queue." }).waitFor();
  await page.getByRole("link", { name: "Edit before approving" }).click();
  await page.locator('[name="name"]').fill("Rice and sesame crackers");
  await page.locator('[name="reason"]').fill("Corrected the product name");
  await measuredAdminPost(page, page.getByRole("button", { name: "Save draft", exact: true }), "edit-draft", {mode:"throttled"});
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
  assert.equal(await page.locator(".catalog-product .review-brand").first().evaluate(el=>getComputedStyle(el).display), "block");
  assert.match(await page.locator(".review-queue-summary").innerText(), /product\(s\) on this page/);
  await page.screenshot({ path: join(output, "admin-catalog.png"), fullPage: true });
  await page.emulateMedia({colorScheme:"dark",reducedMotion:"reduce"});
  await page.screenshot({path:join(output,"admin-catalog-dark.png"),fullPage:true});
  await page.emulateMedia({colorScheme:"light",reducedMotion:"reduce"});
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

  // WS-08/10: exercise the restored history marker on a fresh GET document.
  // It represents a lost POST response, not proof of a commit or failure.
  const recoveryPage = await context.newPage();
  await recoveryPage.goto("/admin/catalog/new");
  await recoveryPage.evaluate(() => history.replaceState({ahaarlyAdminPostPending: true}, ""));
  await recoveryPage.reload();
  const recovery = recoveryPage.getByRole("region", {name: "Uncertain submission"});
  await recovery.getByRole("status").filter({hasText: "server may have committed"}).waitFor();
  const check = recovery.getByRole("link", {name: "Check current records (new tab)"});
  assert.equal(await check.getAttribute("href"), "/admin/catalog");
  assert.equal(await check.getAttribute("target"), "_blank");
  await recoveryPage.locator('[name="name"]').fill("Retained operator draft");
  const blocked = await recoveryPage.getByRole("button", {name: "Publish product"}).evaluate(button => {
    const event = new SubmitEvent("submit", {bubbles: true, cancelable: true, submitter: button});
    return !button.form.dispatchEvent(event);
  });
  assert.equal(blocked, true);
  assert.equal(await recoveryPage.locator('[name="name"]').inputValue(), "Retained operator draft");
  assert.equal(await recoveryPage.evaluate(() => history.state.ahaarlyAdminPostPending), true);
  await recovery.getByRole("button", {name: "I checked the record — allow manual retry"}).click();
  await recovery.getByRole("status").filter({hasText: "Manual submission is available"}).waitFor();
  assert.equal(await recoveryPage.evaluate(() => history.state.ahaarlyAdminPostPending), undefined);
  assert.equal(await recoveryPage.locator('[name="name"]').inputValue(), "Retained operator draft");
  await recoveryPage.goto("/admin/review/new?q=rice&source=admin&action=add&page=3");
  await recoveryPage.evaluate(() => history.replaceState({ahaarlyAdminPostPending: true}, ""));
  await recoveryPage.reload();
  await recovery.getByRole("status").filter({hasText: "server may have committed"}).waitFor();
  assert.equal(await check.getAttribute("href"), "/admin/review?q=rice&source=admin&action=add");
  await recoveryPage.close();

  // WS-11/12: compare real console HTML in a separate fixture context, not production.
  const draftContext=await browser.newContext({baseURL,viewport:{width:1320,height:920},reducedMotion:"reduce",colorScheme:"light",extraHTTPHeaders:{"Cf-Access-Jwt-Assertion":assertion}});
  try {
    await draftComparison(draftContext,baseURL,"admin");const draft=await draftContext.newPage();
    await draft.goto("/admin/catalog/new");await draft.getByRole("heading",{name:"Add product"}).waitFor();
    await draft.locator("html").evaluate(el=>{el.dataset.reviewSurface="admin";});
    const name=draft.locator('[name="name"]');await name.fill("Synthetic design comparison");await name.blur();
    await fieldContrast(draft,'[name="name"]');
    assert.equal(await draft.locator(".panel").first().evaluate(e=>getComputedStyle(e).paddingLeft),"16px");
    await draft.screenshot({path:join(output,"admin-draft-add-desktop-light.png"),fullPage:true});
    await draft.emulateMedia({colorScheme:"dark",reducedMotion:"reduce"});await fieldContrast(draft,'[name="name"]');
    await draft.setViewportSize({width:393,height:852});assert.equal(await draft.locator("html").evaluate(e=>e.scrollWidth),393);
    assert.equal(await name.inputValue(),"Synthetic design comparison");
    assert(await draft.getByRole("button",{name:"Publish product"}).evaluate(e=>e.getBoundingClientRect().height)>=44);
    await draft.screenshot({path:join(output,"admin-draft-add-phone-dark.png"),fullPage:true});
    await draft.goto("/admin/catalog");await draft.getByRole("searchbox").waitFor();
    await draft.locator("html").evaluate(el=>{el.dataset.reviewSurface="admin";});
    await draft.screenshot({path:join(output,"admin-draft-catalog-phone-dark.png"),fullPage:true});
  } finally {await draftContext.close();}

  // WS-08: populated queue, desktop scroll container, surviving next-row focus.
  // All rows are disposable synthetic drafts created through the native endpoint.
  for (let i = 0; i < 14; i++) {
    const prefix = "890900000" + String(i).padStart(3, "0");
    const checkDigit = (10 - [...prefix].reduce((sum, digit, j) => sum + Number(digit) * (j % 2 ? 3 : 1), 0) % 10) % 10;
    const added = await context.request.post("/admin/review/new", {
      headers: { Origin: new URL(baseURL).origin }, maxRedirects: 0,
      form: { barcode: prefix + checkDigit, name: "Continuity fixture " + i, basis: "g",
        kcal: "350", protein_g: "4", carbs_g: "61", fat_g: "10", source: "label_photo" },
    });
    assert.equal(added.status(), 302, await added.text());
  }
  await page.setViewportSize({ width: 1320, height: 640 });
  await page.goto("/admin/review?q=Continuity%20fixture&source=admin&action=add");
  const rows = page.locator("tr[data-review-row]");
  assert.equal(await rows.count(), 14);
  const row = rows.nth(10);
  const selectedId = await row.getAttribute("data-review-row");
  const nextId = await rows.nth(11).getAttribute("data-review-row");
  const rowLink = row.locator(".review-product a");
  await rowLink.scrollIntoViewIfNeeded();
  assert(await page.locator("main").evaluate(el => el.scrollTop) > 0);
  await rowLink.click();
  await page.getByRole("link", { name: "Back to review queue" }).click();
  await page.waitForFunction(id => document.activeElement.closest("tr")?.dataset.reviewRow === id, selectedId);
  assert(await page.locator("main").evaluate(el => el.scrollTop) > 0);
  await page.locator('tr[data-review-row="' + selectedId + '"] .review-product a').click();
  // WS-14f-7: j and k move along the filtered queue; keys typed in a field are ignored.
  await page.locator("body").press("j");
  await page.waitForURL(url => url.pathname === "/admin/review/" + nextId);
  await page.locator("body").press("k");
  await page.waitForURL(url => url.pathname === "/admin/review/" + selectedId);
  await measuredAdminPost(page, page.getByRole("button", { name: "Approve", exact: true }), "approve-add", {mode:"throttled"});
  // WS-14f-6: the next product in the filtered queue opens with the receipt.
  await page.getByRole("status").filter({ hasText: "Draft approved." }).waitFor();
  assert.equal(new URL(page.url()).pathname, "/admin/review/" + nextId);
  assert.equal(new URL(page.url()).searchParams.get("q"), "Continuity fixture");
  await page.getByRole("link", { name: "Back to review queue" }).click();
  await page.waitForFunction(id => document.activeElement.closest("tr")?.dataset.reviewRow === id, nextId);
  assert.equal(await rows.count(), 13);
  assert(await page.locator("main").evaluate(el => el.scrollTop) > 0);
  await page.reload();
  assert.equal(await page.getByRole("status").filter({ hasText: "Draft approved." }).count(), 0);

  // Real rejection and bulk approval under held transport, with filter/selection continuity.
  const assertFilters = async () => {
    assert.equal(await page.getByRole("searchbox").inputValue(), "Continuity fixture");
    assert.equal(await page.locator('select[name="source"]').inputValue(), "admin");
    assert.equal(await page.locator('select[name="action"]').inputValue(), "add");
  };
  const openReject = async () => {
    await rows.first().locator(".review-product a").click();
    await page.locator("[data-review-strip] details.review-overflow summary").click();
    await page.getByRole("link", {name:"Reject all drafts for this barcode…", exact:true}).click();
    await page.locator('[name="reason"]').fill("Synthetic review rejected after checking evidence");
    await page.getByRole("checkbox", {name:"Confirm rejection of all pending drafts"}).check();
  };
  await openReject();
  // Native server validation: whitespace is present to HTML but not a valid reason.
  await page.locator('[name="reason"]').fill("   ");
  await measuredAdminPost(page, page.getByRole("button", {name:"Reject all drafts for this barcode", exact:true}),
    "reject-invalid", {expectedStatus:400});
  await page.getByRole("alert").filter({hasText:"Confirm rejection and enter a reason."}).waitFor();
  assert.equal(await page.locator('[name="reason"]').inputValue(), "   ");
  await page.locator('[name="reason"]').fill("Synthetic rejection after verification");
  await page.getByRole("checkbox", {name:"Confirm rejection of all pending drafts"}).check();
  await measuredAdminPost(page, page.getByRole("button", {name:"Reject all drafts for this barcode", exact:true}),
    "reject-group", {mode:"throttled"});
  await page.getByRole("status").filter({hasText:"Group rejected."}).waitFor();
  assert.match(new URL(page.url()).pathname, /^\/admin\/review\/\d{14}$/);
  await page.getByRole("link", { name: "Back to review queue" }).click();
  await rows.first().waitFor();
  assert.equal(await rows.count(), 12);
  await assertFilters();

  const bulkToolbar = page.locator("[data-bulk-toolbar]");
  const approveSelected = bulkToolbar.getByRole("button", {name:"Approve selected drafts",exact:true});
  assert(await approveSelected.isDisabled());
  assert.match(await bulkToolbar.locator("[data-bulk-count]").innerText(), /^0 selected/);
  await rows.first().locator("input[name=draft]").check();
  assert(await approveSelected.isEnabled());
  assert.match(await bulkToolbar.locator("[data-bulk-count]").innerText(), /^1 selected/);
  await bulkToolbar.getByRole("button",{name:"Clear selection"}).click();
  assert(await approveSelected.isDisabled());
  assert.equal(await rows.first().locator("input[name=draft]").isChecked(),false);
  const firstBulk = await rows.nth(0).getAttribute("data-review-row");
  const secondBulk = await rows.nth(1).getAttribute("data-review-row");
  for (const id of [firstBulk,secondBulk])
    await page.locator('tr[data-review-row="' + id + '"] input[name=draft]').check();
  assert.match(await bulkToolbar.locator("[data-bulk-count]").innerText(), /^2 selected/);
  // Confirm the selected action bar remains reachable after scrolling the queue.
  await page.locator("main").evaluate(el=>{el.scrollTop=el.scrollHeight;});
  const toolbarBounds = await bulkToolbar.boundingBox();
  const mainBounds = await page.locator("main").boundingBox();
  assert(toolbarBounds.y>=mainBounds.y-1 && toolbarBounds.y+toolbarBounds.height<=mainBounds.y+mainBounds.height+1,"Selected action toolbar remains visible while scrolling");
  await page.screenshot({path:join(output,"admin-review-bulk-selected.png"),fullPage:true});
  await measuredAdminPost(page, page.getByRole("button", {name:"Approve selected drafts",exact:true}),
    "bulk-approve", {mode:"throttled"});
  await page.getByRole("status").filter({hasText:"Selected drafts approved."}).waitFor();
  assert.equal(await rows.count(), 10);
  await assertFilters();
  assert.equal(await page.locator('tr[data-review-row="' + firstBulk + '"]').count(), 0);
  assert.equal(await page.locator('tr[data-review-row="' + secondBulk + '"]').count(), 0);

  // Actual interrupted POSTs: one never forwarded, one committed but lost to the browser.
  // Keep the other pending rows available so the restored queue still has a POST form.
  const verifyQueue = async (href, expectedPresent, id) => {
    const url = new URL(href, baseURL);
    assert.equal(url.searchParams.get("q"), "Continuity fixture");
    assert.equal(url.searchParams.get("source"), "admin");
    assert.equal(url.searchParams.get("action"), "add");
    const current = await context.request.get(url.href);
    assert.equal(current.status(), 200);
    assert.equal((await current.text()).includes('data-review-row="' + id + '"'), expectedPresent);
  };
  for (const mode of ["lost-before","lost-after"]) {
    // Re-enter the exact filtered queue on a clean GET, with no prior receipt notice.
    await page.goto("/admin/review?q=Continuity%20fixture&source=admin&action=add");
    const id = await rows.first().getAttribute("data-review-row");
    await rows.first().locator("input[name=draft]").check();
    const {recovery,href} = await measuredAdminPost(page,
      page.getByRole("button", {name:"Approve selected drafts",exact:true}), "bulk-"+mode, {mode});
    await assertFilters();
    await verifyQueue(href, mode === "lost-before", id);
    await recovery.getByRole("button", {name:"I checked the record — allow manual retry"}).click();
    await recovery.getByRole("status").filter({hasText:"Manual submission is available"}).waitFor();
    assert.equal(await page.evaluate(() => history.state?.ahaarlyAdminPostPending), undefined);
    // No automatic replay after acknowledgement. A committed approval must stay absent.
    await verifyQueue(href, mode === "lost-before", id);
  }

  // WS-14e: cross-page shared-shell acceptance on real authenticated GETs.
  for (const [route, name] of [["/admin","overview"],["/admin/catalog","catalog"],["/admin/review","queue"],["/admin/catalog-demand","demand"],["/admin/learning","learning"],["/admin/reports","reports"],["/admin/account-deletions","deletions"]]) {
    await page.goto(route);
    assert.equal(await page.locator('nav[aria-label="Admin"] [aria-current="page"]').count(),1);
    assert.equal(await page.locator("main#content").count(),1);
    for (const colorScheme of ["light","dark"]) {
      await page.emulateMedia({colorScheme,reducedMotion:"reduce"});
      for (const width of [1320,393,320]) {
        await page.setViewportSize({width,height:852});
        assert.equal(await page.locator("html").evaluate(el=>el.scrollWidth),width,route+" "+colorScheme+" "+width);
        assert.equal(await page.locator(".band").evaluate(el=>getComputedStyle(el).backgroundImage),"none");
        if (width<=393) {
          assert(await page.locator('nav[aria-label="Admin"] a').first().evaluate(el=>el.getBoundingClientRect().height)>=44);
          await page.waitForFunction(()=>{
            const nav=document.querySelector('nav[aria-label="Admin"]'), link=nav.querySelector('[aria-current="page"]');
            const a=nav.getBoundingClientRect(), b=link.getBoundingClientRect();
            return b.left>=a.left-2 && b.right<=a.right+2;
          });
          assert.equal(await page.locator(".status-bar").evaluate(el=>getComputedStyle(el).whiteSpace),"nowrap");
        }
        if (["learning","reports","deletions"].includes(name) && width!==320)
          await page.screenshot({path:join(output,"admin-operations-"+name+"-"+colorScheme+"-"+width+".png"),fullPage:true});
      }
    }
  }
  await page.setViewportSize({width:1320,height:920});
  await page.emulateMedia({colorScheme:"light",reducedMotion:"reduce"});

  // Native search is fully functional without JavaScript.
  const native = await browser.newContext({ baseURL, javaScriptEnabled: false,
    extraHTTPHeaders: { "Cf-Access-Jwt-Assertion": assertion } });
  try {
    const nativePage = await native.newPage();
    await nativePage.goto("/admin/catalog");
    await nativePage.getByRole("searchbox").fill("kafi");
    await nativePage.getByRole("button", { name: "Search" }).click();
    await nativePage.getByRole("link", { name: "Masala Chana" }).waitFor();
    assert.equal(await nativePage.locator(".admin-form-status").count(), 0);
    await nativePage.getByRole("link", { name: "Masala Chana" }).click();
    assert.equal(await nativePage.locator(".admin-copy-value").innerText(), "01234567890128");
    assert.equal(await nativePage.getByRole("button", { name: "Copy barcode", exact: true }).count(), 0);
    await nativePage.goto("/admin/review?q=rice&source=admin&action=add");
    await nativePage.getByRole("link", { name: "Add draft", exact: true }).click();
    await nativePage.getByRole("link", { name: "Cancel", exact: true }).click();
    assert.equal(await nativePage.getByRole("searchbox").inputValue(), "rice");
    assert.equal(await nativePage.locator('select[name="source"]').inputValue(), "admin");
    assert.equal(await nativePage.locator('select[name="action"]').inputValue(), "add");
  } finally {
    await native.close();
  }
} finally {
  await writeFile(join(output, "admin-interaction-feedback-timing.json"), JSON.stringify({
    scope:"authenticated loopback fixture; next animation-frame opportunity after native DOM activation, not physical paint",
    budgetMs:feedbackBudgetMs, expectedSamples:8, samples:interactionSamples,
  }, null, 2));
  await browser.close();
}
assert.equal(interactionSamples.length, 8, "all scoped admin timing samples measured");
