import { test, expect } from "@playwright/test";


const ALLOWED_EXTERNAL_HOSTS = new Set([
  "static.cloudflareinsights.com",
]);

function guardExternalRequests(page, baseURL) {
  const originHost = new URL(baseURL).host;
  const unexpected = [];
  const errors = [];

  page.on("pageerror", (err) => errors.push(err.message));
  page.on("console", (msg) => {
    if (msg.type() === "error") errors.push(msg.text());
  });

  page.route("**/*", async (route) => {
    const url = new URL(route.request().url());
    if (url.protocol === "data:" || url.host === originHost) {
      await route.continue();
      return;
    }
    if (ALLOWED_EXTERNAL_HOSTS.has(url.hostname)) {
      const contentType = url.pathname.endsWith(".js")
        ? "text/javascript; charset=utf-8"
        : "text/css; charset=utf-8";
      await route.fulfill({ status: 200, contentType, body: "" });
      return;
    }
    unexpected.push(url.href);
    await route.abort();
  });

  return { unexpected, errors };
}

test("PB-08 / UP-14 / SU-03 / SU-04: home page links Google Play, runs interactive review mock, and makes no unexpected external requests", async ({
  page,
  baseURL,
}) => {
  const { unexpected, errors } = guardExternalRequests(page, baseURL);

  const response = await page.goto("/");
  expect(response?.status()).toBe(200);
  await expect(page).toHaveTitle(/Ahaarly/i);
  await expect(page.locator('a[href*="github.com/piyushdoorwar/ahaarly"]')).toHaveCount(0);
  await expect(page.getByText(/open source/i)).toHaveCount(0);

  // UP-14 6: every home page install button opens the Google Play listing, never an APK.
  await expect(page.locator("[data-download]")).toHaveCount(0);
  const play = page.locator("[data-play-link]");
  await expect(play).toHaveCount(3);
  for (const link of await play.all()) {
    await expect(link).toHaveAttribute("href", "https://play.google.com/store/apps/details?id=com.piyushdoorwar.ahaarly");
  }
  await expect(page.locator('a[href*="/downloads/"]')).toHaveCount(0);

  // WS-17: the site build uses vouchers; examples match the current review rows.
  await expect(page.getByText(/redeem a voucher or add credits/i)).toHaveCount(0);
  await expect(page.getByText(/redeem a voucher in the app for credits/i)).toBeVisible();
  await expect(page.locator("#review .review-head b")).toHaveText("Review and save");
  await expect(page.locator("#review .rt tbody")).not.toContainText("12:40");
  await expect(page.locator("#mockSheet .sheet-body")).not.toContainText("12:40");

  // Interactive hero phone mock-up flow
  await page.locator("#mockReview").click();
  await expect(page.locator("#screen")).toHaveClass(/reviewing/);
  await page.locator("#mockSave").click();
  await expect(page.locator("#proposal")).toHaveClass(/done/);
  await expect(page.locator("#dayTotals")).toContainText("832 kcal");

  // Responsive mobile navigation drawer
  await page.setViewportSize({ width: 390, height: 844 });
  const navToggle = page.locator(".nav-toggle");
  await navToggle.click();
  await expect(navToggle).toHaveAttribute("aria-expanded", "true");
  await page.keyboard.press("Escape");
  await expect(navToggle).toHaveAttribute("aria-expanded", "false");

  expect(unexpected).toEqual([]);
  expect(errors).toEqual([]);
});

test("SU-03 / SU-05a: a GitHub apk_url still links the site's own APK copy", async ({ page, baseURL }) => {
  guardExternalRequests(page, baseURL);
  await page.route("**/latest.json", (route) => route.fulfill({ json: {
    version: "1.2.3",
    apk_url: "https://github.com/piyushdoorwar/ahaarly/releases/download/v1.2.3/ahaarly-1.2.3.apk",
  } }));
  await page.goto("/releases/");
  await expect(page.locator("[data-download]").first()).toHaveAttribute(
    "href",
    "https://ahaarly.com/downloads/ahaarly-1.2.3.apk"
  );
});

for (const [scenario, manifest] of [
  ["missing version", {}],
]) {
  test(`SU-03: ${scenario} leaves the Releases page link on its list`, async ({ page, baseURL }) => {
    guardExternalRequests(page, baseURL);
    await page.route("**/latest.json", (route) => route.fulfill({ json: manifest }));
    await page.goto("/releases/");
    const download = page.locator("[data-download]").first();
    await expect(download).toHaveAttribute("href", "#rel-list");
  });
}

test("WS-09/10: APK activation acknowledges request without claiming completion or changing geometry", async ({ page, baseURL }) => {
  guardExternalRequests(page, baseURL);
  // Native browser download event from a synthetic attachment; never fetch the real APK.
  await page.route("https://ahaarly.com/downloads/ahaarly-1.2.3.apk", route => route.fulfill({
    contentType: "application/vnd.android.package-archive",
    headers: { "Content-Disposition": 'attachment; filename="fixture.apk"' },
    body: "fixture",
  }));
  await page.goto("/releases/");
  const link = page.locator("[data-download]").first();
  await expect(link).toHaveAttribute("href", /ahaarly-1\.2\.3\.apk$/);
  await expect(page.locator("[data-download-meta]").first()).toContainText("Version 1.2.3");
  // Focus may scroll the viewport (smooth scrolling is enabled on the site).
  // Measure document coordinates, not viewport coordinates, after fonts and focus.
  await page.evaluate(() => document.fonts.ready);
  await link.focus();
  await expect(link).toBeFocused();
  const geometry = () => link.evaluate(el => {
    const rect = el.getBoundingClientRect();
    return { x: rect.left + window.scrollX, y: rect.top + window.scrollY,
      width: rect.width, height: rect.height };
  });
  const before = await geometry();
  const [download] = await Promise.all([page.waitForEvent("download"), page.keyboard.press("Enter")]);
  expect(download.suggestedFilename()).toBe("fixture.apk");
  await expect(link.locator("[data-download-feedback]")).toHaveText("Download requested");
  await expect(page.locator(".download-live-status")).toHaveText("Download requested. Check your browser downloads.");
  const after = await geometry();
  for (const key of ["x", "y", "width", "height"]) {
    // Permit subpixel rounding only; still catch any real layout shift.
    expect(Math.abs(after[key] - before[key]), "download geometry: " + key).toBeLessThanOrEqual(0.5);
  }
  await expect(link.locator("[data-download-feedback]")).toHaveText("");
  await expect(page.locator(".download-live-status")).toHaveText("");
  await expect(link).toHaveAttribute("href", /ahaarly-1\.2\.3\.apk$/);
});

test("WS-09/10: native no-JS download fallback remains a release link", async ({ browser, baseURL }) => {
  const context = await browser.newContext({ javaScriptEnabled: false });
  try {
    const page = await context.newPage();
    await page.goto(new URL("/releases/", baseURL).href);
    const link = page.locator("[data-download]").first();
    await expect(link).toHaveAttribute("href", "#rel-list");
  } finally { await context.close(); }
});

test("PB-08 / PB-09 / SU-02: releases page renders release notes, SHA-256 checksum, and a first-party APK", async ({
  page,
  baseURL,
}) => {
  const { unexpected, errors } = guardExternalRequests(page, baseURL);

  const response = await page.goto("/releases/");
  expect(response?.status()).toBe(200);

  const latestCard = page.locator("article.release.latest");
  await expect(latestCard).toBeVisible();
  await expect(latestCard.locator("h3")).toHaveText("Ahaarly 1.2.3");
  await expect(latestCard.locator(".badge-latest")).toHaveText("Latest");
  await expect(latestCard.locator(".changelog .md")).toContainText("Packaged food catalog");
  await expect(latestCard.locator('.release-links a[href*="ahaarly-1.2.3.apk"]')).toBeVisible();
  await expect(page.locator('a[href*="github.com/piyushdoorwar/ahaarly"]')).toHaveCount(0);

  const checksum = page.locator("[data-checksum]");
  await expect(checksum).toBeVisible();
  await expect(page.locator("[data-checksum-value]")).toHaveText(/^[0-9a-f]{64}$/);

  expect(unexpected).toEqual([]);
  expect(errors).toEqual([]);
});

test("PB-08 / SU-02 / SU-04: privacy page, SEO/static assets, and beacon-free custom 404 fallback", async ({
  page,
  request,
  baseURL,
}) => {
  const beaconRequests = [];
  page.on("request", (req) => {
    if (req.url().includes("cloudflareinsights.com")) beaconRequests.push(req.url());
  });
  const { unexpected, errors } = guardExternalRequests(page, baseURL);

  const privacyRes = await page.goto("/privacy/");
  expect(privacyRes?.status()).toBe(200);
  await expect(page.locator("h1")).toContainText("Where your data goes");
  await expect(page.getByRole("heading", { name: "Google sign-in and your Ahaarly account" })).toBeVisible();
  await expect(page.getByRole("heading", { name: "Camera and barcode lookups", exact: true })).toBeVisible();
  await expect(page.locator('a[href*="github.com/piyushdoorwar/ahaarly"]')).toHaveCount(0);
  await expect(page.getByRole("heading", { name: "Google Drive backup" })).toBeVisible();
  await expect(page.getByRole("heading", { name: "Diagnostics and usage" })).toBeVisible();
  expect(errors).toEqual([]);

  beaconRequests.length = 0;
  const notFoundRes = await page.goto("/definitely-not-a-page");
  expect(notFoundRes?.status()).toBe(404);
  await expect(page.locator(".code")).toHaveText("404");
  await expect(page.getByRole("link", { name: "Android downloads" })).toHaveAttribute("href", "/releases/");
  expect(beaconRequests).toEqual([]);
  expect(
    errors.filter((msg) => !msg.includes("status of 404"))
  ).toEqual([]);

  for (const asset of ["/assets/social-card.png", "/robots.txt", "/sitemap.xml", "/llms.txt"]) {
    const res = await request.get(asset);
    expect(res.status(), `Asset ${asset} must return 200`).toBe(200);
  }

  expect(unexpected).toEqual([]);
});

test("PB-01..PB-04 / PB-09 / GA-01..GA-04: live container API contract for Google sign-in, returning profile, logout, and authenticated GTIN lookup", async ({
  request,
}) => {
  const health = await request.get("/api/health");
  expect(health.status()).toBe(200);
  expect(health.headers()["cache-control"]).toContain("no-store");
  expect(await health.json()).toEqual({ status: "ready" });

  const apk = await request.get("/downloads/ahaarly-1.2.3.apk");
  expect(apk.status()).toBe(200);
  expect(apk.headers()["content-type"]).toBe("application/vnd.android.package-archive");
  expect(apk.headers()["cache-control"]).toContain("immutable");

  // Anonymous app endpoints must return 401
  expect((await request.get("/api/v1/catalog/products/1234567890128")).status()).toBe(401);
  expect((await request.get("/api/v1/me")).status()).toBe(401);

  const idToken = process.env.AHAARLY_TEST_ID_TOKEN;
  expect(idToken, "AHAARLY_TEST_ID_TOKEN must be supplied by smoke.sh").toBeTruthy();

  // Returning Google sign-in recovers saved profile and seenNotices
  const signIn = await request.post("/api/v1/auth/google", {
    data: { idToken },
  });
  expect(signIn.status()).toBe(200);
  const auth = await signIn.json();
  expect(auth.isNewUser).toBe(false);
  expect(auth.user.displayName).toBe("Asha");
  expect(auth.user.profile.calorieTarget).toBe(2100);
  expect(auth.user.seenNotices).toContain("welcome_v1");

  const headers = { Authorization: `Bearer ${auth.sessionToken}` };

  const me = await request.get("/api/v1/me", { headers });
  expect(me.status()).toBe(200);

  const invalid = await request.get("/api/v1/catalog/products/00000000", { headers });
  expect(invalid.status()).toBe(400);
  expect(await invalid.json()).toEqual({ error: "invalid_barcode" });

  const miss = await request.get("/api/v1/catalog/products/96385074", { headers });
  expect(miss.status()).toBe(404);
  expect(await miss.json()).toEqual({ error: "product_not_found" });

  const hit = await request.get("/api/v1/catalog/products/1234567890128", { headers });
  expect(hit.status()).toBe(200);
  const body = await hit.json();
  expect(body.barcode).toBe("01234567890128");
  expect(body.source).toBe("label_photo");
  expect(body.product.name).toBe("Test rice crackers");

  const logout = await request.post("/api/v1/auth/logout", { headers });
  expect(logout.status()).toBe(204);
  expect((await request.get("/api/v1/me", { headers })).status()).toBe(401);
});

test("GA-L2 and GA-L4–GA-L6: web confirmation and a concurrent retry share one deletion receipt", async ({
  page,
  request,
  baseURL,
}) => {
  const { unexpected, errors } = guardExternalRequests(page, baseURL);
  const idToken = process.env.AHAARLY_TEST_DELETION_ID_TOKEN;
  expect(idToken, "Deletion fixture token must be supplied by smoke.sh").toBeTruthy();
  await page.route("https://accounts.google.com/gsi/client", (route) => route.fulfill({
    contentType: "text/javascript",
    body: `window.google = { accounts: { id: {
      initialize(settings) { this.onToken = settings.callback; },
      renderButton(target) {
        const button = document.createElement("button");
        button.textContent = "Sign in with Google";
        button.onclick = () => this.onToken({ credential: ${JSON.stringify(idToken)} });
        target.appendChild(button);
      }
    } } };`,
  }));
  const signIn = await request.post("/api/v1/auth/google", { data: { idToken } });
  expect(signIn.ok()).toBe(true);
  const { sessionToken } = await signIn.json();
  const headers = { Authorization: `Bearer ${sessionToken}` };
  await page.goto("/privacy/");
  await page.getByRole("link", { name: /request account deletion/i }).click();
  await page.getByRole("button", { name: "Sign in with Google" }).click();
  await page.getByRole("button", { name: "Cancel" }).click();
  await expect(page.getByRole("status")).toHaveText("Request cancelled. Nothing was submitted.");
  expect((await request.get("/api/v1/me", { headers })).status()).toBe(200);

  await page.getByRole("button", { name: "Sign in with Google" }).click();
  const [web, app] = await Promise.all([
    page.waitForResponse((res) => res.url().endsWith("/api/v1/account/deletion-request")),
    request.post("/api/v1/me/deletion-request", { headers }),
    page.getByRole("button", { name: "Request deletion" }).click(),
  ]);
  expect(web.status()).toBe(200);
  expect(app.status()).toBe(200);
  const receipt = await web.json();
  expect(await app.json()).toEqual(receipt);
  await expect(page.getByRole("status")).toContainText(receipt.reference);
  expect((await request.get("/api/v1/me", { headers })).status()).toBe(401);
  const pending = await request.post("/api/v1/auth/google", { data: { idToken } });
  expect(pending.status()).toBe(403);
  expect(await pending.json()).toMatchObject({ error: "deletion_pending", reference: receipt.reference });

  const cancel = await request.post("/api/v1/auth/google", {
    data: { idToken, cancelDeletion: true, deletionReference: receipt.reference },
  });
  expect(cancel.ok()).toBe(true);
  expect(unexpected).toEqual([]);
  expect(errors).toEqual([]);
});

// WS-10: intercept the destructive endpoint; no real account is changed by this test.
test("WS-10 deletion request visibly acknowledges pending state and permits retry after failure", async ({ page }) => {
  await page.route("https://accounts.google.com/gsi/client", route => route.fulfill({
    contentType: "text/javascript",
    body: `window.google = { accounts: { id: {
      initialize(settings) { this.onToken = settings.callback; },
      renderButton(target) {
        const b = document.createElement("button"); b.textContent = "Sign in with Google";
        b.onclick = () => this.onToken({credential:"fixture-token"}); target.append(b);
      }
    } } };`,
  }));
  let release;
  const responseGate = new Promise(resolve => { release = resolve; });
  let attempts = 0;
  await page.route("**/api/v1/account/deletion-request", async route => {
    attempts++;
    await responseGate;
    await route.fulfill({ status: 400, contentType: "application/json", body: "{}" });
  });
  await page.goto("/delete-account/");
  await page.getByRole("button", { name: "Sign in with Google" }).click();
  await page.getByRole("button", { name: "Request deletion" }).click();
  try {
    await expect(page.getByRole("status")).toContainText("Submitting your request");
    await expect(page.getByRole("button", { name: "Submitting…" })).toBeDisabled();
    await expect(page.getByRole("button", { name: "Cancel" })).toBeDisabled();
  } finally { release(); }
  await expect(page.getByRole("status")).toContainText("Sign in again to retry");
  expect(attempts).toBe(1);
  await page.getByRole("button", { name: "Sign in with Google" }).click();
  await expect(page.getByRole("button", { name: "Request deletion" })).toBeEnabled();
});

test("PL-28 / SU-02 / LI-22: Terms and every public page footer expose legal notice", async ({ page, baseURL }) => {
  const { unexpected } = guardExternalRequests(page, baseURL);
  await page.route("https://accounts.google.com/gsi/client", route => route.fulfill({
    contentType: "text/javascript", body: "window.google={accounts:{id:{initialize(){},renderButton(){}}}};"
  }));
  for (const path of ["/", "/releases/", "/privacy/", "/delete-account/", "/terms/", "/missing-terms-test"]) {
    const response = await page.goto(path);
    expect(response?.status()).toBe(path === "/missing-terms-test" ? 404 : 200);
    const link = page.locator("footer").getByRole("link", { name: "Terms of Service", exact: true });
    await expect(link).toBeVisible();
    expect(await link.evaluate(a => new URL(a.href).pathname)).toBe("/terms/");
  }
  await page.locator("footer").getByRole("link", { name: "Terms of Service" }).click();
  await expect(page).toHaveURL(new URL("/terms/", baseURL).href);
  await expect(page.getByRole("heading", { name: "Terms of Service", exact: true })).toBeVisible();
  const insights = page.locator("section").filter({ has: page.getByRole("heading", { name: /^8\. Label insights$/ }) });
  for (const phrase of ["Experimental", "Not FSSAI labels", "They can be wrong", "Missing data means missing labels",
    "Not every food is checked", "Not a rating or advice", "No reliance", "Turning it off"]) {
    await expect(insights).toContainText(phrase);
  }
  await expect(page.getByRole("link", { name: "account deletion page" })).toHaveAttribute("href", "../delete-account/");
  expect(unexpected).toEqual([]);
});

// WS-13: capture the real refreshed site without the previous draft CSS overlay.
test("WS-13 public site spacing and responsive visual acceptance",async({browser,baseURL},testInfo)=>{
  const context=await browser.newContext({baseURL,viewport:{width:1280,height:900},reducedMotion:"reduce",colorScheme:"light"});
  try{
    const page=await context.newPage();
    await page.route("https://static.cloudflareinsights.com/**",route=>route.fulfill({status:200,contentType:"application/javascript",body:""}));
    await page.route("https://accounts.google.com/gsi/**",route=>route.fulfill({status:200,contentType:"application/javascript",body:""}));
    for(const [path,name] of [["/","home"],["/privacy/","privacy"],["/terms/","terms"],["/releases/","releases"],["/delete-account/","delete-account"]]){
      for(const [theme,width] of [["light",1280],["dark",390]]){
        await page.emulateMedia({colorScheme:theme,reducedMotion:"reduce"});await page.setViewportSize({width,height:900});
        const response=await page.goto(path);expect(response.status()).toBe(200);
        expect(await page.locator("html").getAttribute("data-review-surface")).toBeNull();
        await expect(page.locator("h1").first()).toBeVisible();
        if(path==="/"){await expect(page.locator(".screen-example")).toHaveCount(2);await expect(page.locator("#mockReview")).toBeVisible();}
        expect(await page.locator("html").evaluate(e=>e.scrollWidth)).toBeLessThanOrEqual(width);
        expect(await page.locator("html").evaluate(e=>getComputedStyle(e).getPropertyValue("--space-l").trim())).toBe("16px");
        const file=testInfo.outputPath("site-"+name+"-"+theme+"-"+width+".png");
        await page.screenshot({path:file,fullPage:true,animations:"disabled"});
        await testInfo.attach(name+"-"+theme+"-"+width,{path:file,contentType:"image/png"});
      }
    }
  }finally{await context.close();}
});

// WS-13: current Day Chat demo and truthful sample-only outcomes.
test("WS-13 refreshed demo supports keyboard, attachment disclosure, cancel, local receipt and reset",async({page,baseURL})=>{
 const {errors,unexpected}=guardExternalRequests(page,baseURL);await page.goto("/");
 const phone=page.locator("#phone");
 await expect(phone.locator(".app-date b")).toHaveText("Ahaarly");
 await expect(phone.getByRole("img",{name:"Food log"})).toBeVisible();
 await expect(phone.locator('.composer use[href$="#i-camera"]')).toHaveCount(0);
 const attach=phone.getByRole("button",{name:"Attachment options"});await attach.focus();await page.keyboard.press("Enter");
 await expect(phone.locator("#mockAttachmentOptions")).toContainText("Scan barcode");
 await page.keyboard.press("Escape");await expect(attach).toBeFocused();
 const review=phone.getByRole("button",{name:"Review and save"});await review.focus();await page.keyboard.press("Enter");
 const dialog=phone.getByRole("dialog",{name:"Review and save"});await expect(dialog).toBeVisible();
 await expect(dialog.getByRole("button",{name:"Back"})).toBeFocused();
 await page.keyboard.press("Escape");await expect(review).toBeFocused();
 await review.click();await dialog.getByRole("button",{name:"Save"}).click();
 await expect(phone.locator("#mockSync")).toHaveText("Saved locally · demo");
 await expect(page.locator("#mockStatus")).toContainText("Nothing was written");
 await page.locator("#mockReset").click();await expect(review).toBeFocused();
 await expect(phone.locator("#dayTotals")).toContainText("310 kcal");
 await expect(page.getByRole("heading",{name:"Scan packaged food"})).toBeVisible();
 await expect(page.getByRole("heading",{name:"Sign in with Google"})).toBeVisible();
 expect(errors).toEqual([]);expect(unexpected).toEqual([]);
});
test("WS-13 no-JS mobile still exposes features, install and legal routes",async({browser,baseURL})=>{
 const ctx=await browser.newContext({baseURL,javaScriptEnabled:false,viewport:{width:360,height:800},colorScheme:"dark"});
 try{const page=await ctx.newPage();await page.goto("/");
 await expect(page.getByRole("navigation",{name:"Primary"}).getByRole("link",{name:"Install"})).toBeVisible();
 await expect(page.getByRole("heading",{name:"Dashboard and activity"})).toBeVisible();
 await expect(page.getByRole("navigation",{name:"Footer"}).getByRole("link",{name:"Account deletion"})).toBeVisible();
 expect(await page.locator("html").evaluate(e=>e.scrollWidth)).toBeLessThanOrEqual(360);
 await expect(page.locator("#mockReview")).toBeHidden();
 }finally{await ctx.close();}
});
