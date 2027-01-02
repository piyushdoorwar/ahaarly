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

  // Interactive meal review walkthrough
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

test("SU-03 / UP-14: the website offers no APK, with or without JavaScript", async ({ browser, baseURL }) => {
  for (const javaScriptEnabled of [true, false]) {
    const context = await browser.newContext({ javaScriptEnabled });
    try {
      const page = await context.newPage();
      for (const path of ["/", "/releases/"]) {
        await page.goto(new URL(path, baseURL).href);
        await expect(page.locator('a[href*="/downloads/"], a[href$=".apk"], [data-download], [data-apk-link], [data-checksum]')).toHaveCount(0);
        await expect(page.locator("[data-play-link]").first()).toHaveAttribute(
          "href", "https://play.google.com/store/apps/details?id=com.piyushdoorwar.ahaarly");
      }
    } finally { await context.close(); }
  }
});

test("PB-08 / SU-02 / UP-14: releases page renders release notes and no APK", async ({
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
  await expect(latestCard.locator(".release-links")).toHaveCount(0);
  await expect(page.locator('a[href*="github.com/piyushdoorwar/ahaarly"]')).toHaveCount(0);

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
  await expect(page.getByRole("link", { name: "Releases", exact: true })).toHaveAttribute("href", "/releases/");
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

test("GA-L4a the deletion page shows a plain Google button, then names the signed-in account", async ({ page }) => {
  await page.route("https://accounts.google.com/gsi/client", route => route.fulfill({
    contentType: "text/javascript",
    body: `window.google = { accounts: { id: {
      initialize(settings) { window.signIn = settings.callback; },
      renderButton(target, options) { window.buttonOptions = options; target.append("Google button"); }
    } } };`,
  }));
  await page.goto("/delete-account/");
  // Google shows a name and email only on a large button of 200 px or more.
  await expect.poll(() => page.evaluate(() => window.buttonOptions?.width)).toBeLessThan(200);
  const status = page.getByRole("status");
  const submit = page.getByRole("button", { name: "Request deletion" });
  await expect(status).toHaveText("");
  await expect(submit).toBeHidden();
  const signIn = claims => page.evaluate(credential => window.signIn({ credential }),
    `e30.${Buffer.from(JSON.stringify(claims)).toString("base64url")}.x`);
  await signIn({ email: "first.person@example.com" });
  await expect(status).toHaveText("Signed in as first.person@example.com");
  await expect(submit).toBeVisible();
  expect((await status.boundingBox()).y).toBeLessThan((await submit.boundingBox()).y);
  await signIn({ email: "sécond+1@example.com" });
  await expect(status).toHaveText("Signed in as sécond+1@example.com");
  await signIn({});
  await expect(status).toHaveText("Google account verified.");
  await page.getByRole("button", { name: "Cancel" }).click();
  await expect(submit).toBeHidden();
  await expect(status).not.toContainText("Signed in as");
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
 await page.locator(".feature-group summary").nth(1).press("Enter");
 await expect(page.getByRole("heading",{name:"Dashboard and activity"})).toBeVisible();
 await expect(page.getByRole("navigation",{name:"Footer"}).getByRole("link",{name:"Account deletion"})).toBeVisible();
 expect(await page.locator("html").evaluate(e=>e.scrollWidth)).toBeLessThanOrEqual(360);
 await expect(page.locator("#mockReview")).toBeHidden();
 // WS-20: a complete estimate and native Play links without script.
 await expect(page.locator("#labels > g")).toHaveText([/2 rotis/, /Dal tadka/, /Curd/]);
 await expect(page.locator("#labels > g[opacity]")).toHaveCount(0);
 await expect(page.locator("#mealEnergy")).toHaveText("522");
 await expect(page.locator("#replayMeal")).toBeHidden();
 await expect(page.locator(".hero [data-play-link]")).toBeVisible();
 }finally{await ctx.close();}
});

// Locator clicks may scroll before dispatching the pointer. During scroll
// assertions hit-test the visible target and click it at its actual position.
async function clickInPlace(page, target) {
  const { x, y } = await target.evaluate(el => {
    const rect = el.getBoundingClientRect();
    const x = rect.left + rect.width / 2, y = rect.top + rect.height / 2;
    if (!el.contains(document.elementFromPoint(x, y))) throw Error("Obscured target: " + el.id);
    return { x, y };
  });
  await page.mouse.click(x, y);
}

// Measure document coordinates, so scrolling a button into view for a click
// does not hide a shift or count as one. Include the open state of each layer.
function demoGeometry(page) {
  return page.evaluate(() => {
    const selectors = [".hero-copy", "#mealStory", "#review", "#phone", ".composer", ".mock-bottom-nav",
      ".demo-caption", ".demo-controls", "#how"];
    return Object.fromEntries(selectors.map(selector => {
      const box = document.querySelector(selector).getBoundingClientRect();
      return [selector, [box.x + scrollX, box.y + scrollY, box.width, box.height]];
    }));
  });
}

for (const width of [320, 390, 1366]) {
  for (const colorScheme of ["light", "dark"]) {
    test(`WS-18 / WS-19 stable lunch demo and keyboard disclosures at ${width} in ${colorScheme}`, async ({ page, baseURL }) => {
      const { unexpected, errors } = guardExternalRequests(page, baseURL);
      await page.setViewportSize({ width, height: 844 });
      await page.emulateMedia({ colorScheme, reducedMotion: "no-preference" });
      await page.goto("/");
      await page.evaluate(() => document.fonts.ready);
      const initial = await demoGeometry(page);
      const attach = page.locator("#mockAttach");
      const panel = page.locator("#mockAttachmentOptions");
      await attach.evaluate(el => el.scrollIntoView({ block: "center", behavior: "instant" }));
      const scroll = await page.evaluate(() => scrollY);
      for (const close of ["toggle", "button", "escape", "outside", "tab"]) {
        await clickInPlace(page, attach);
        await expect(panel).toBeVisible();
        await expect(attach).toHaveAttribute("aria-expanded", "true");
        await expect(page.locator("#mockCloseAttach")).toBeFocused();
        expect(await demoGeometry(page)).toEqual(initial);
        expect(await page.evaluate(() => scrollY), "open before " + close).toBe(scroll);
        const inside = await panel.evaluate(el => {
          const panel = el.getBoundingClientRect();
          const screen = el.closest(".screen").getBoundingClientRect();
          const composer = el.closest(".composer").getBoundingClientRect();
          return panel.left >= screen.left && panel.right <= screen.right &&
            panel.top >= screen.top && panel.bottom <= composer.top;
        });
        expect(inside).toBe(true);
        if (close === "toggle") await clickInPlace(page, attach);
        if (close === "button") await clickInPlace(page, page.locator("#mockCloseAttach"));
        if (close === "escape") await page.keyboard.press("Escape");
        if (close === "outside") await clickInPlace(page, page.locator(".demo-caption"));
        if (close === "tab") await page.keyboard.press("Tab");
        await expect(panel).toBeHidden();
        if (close !== "tab") expect(await page.evaluate(() => scrollY), "dismiss via " + close).toBe(scroll);
        await expect(attach).toHaveAttribute("aria-expanded", "false");
        if (close === "tab") await expect(page.locator("#mockReset")).toBeFocused();
        else if (close !== "outside") await expect(attach).toBeFocused();
        expect(await demoGeometry(page)).toEqual(initial);
      }
      // Force the plus up to the sticky header. The popover must flip
      // without scrolling or pushing the navigation out of the phone.
      await attach.evaluate(el => el.scrollIntoView({ block: "start", behavior: "instant" }));
      const nearTop = await page.evaluate(() => scrollY);
      await clickInPlace(page, attach);
      await expect(panel).toHaveClass(/beside/);
      expect(await panel.evaluate(el => {
        const r = el.getBoundingClientRect();
        return r.top >= document.querySelector(".topbar").getBoundingClientRect().bottom &&
          r.bottom <= el.closest(".screen").getBoundingClientRect().bottom;
      })).toBe(true);
      expect(await page.evaluate(() => scrollY)).toBe(nearTop);
      expect(await demoGeometry(page)).toEqual(initial);
      await clickInPlace(page, attach);
      await page.locator("#mockReview").evaluate(el =>
        el.scrollIntoView({ block: "center", behavior: "instant" })
      );
      const totals = page.locator("#dayTotals");
      const original = await totals.innerText();
      const check = page.locator(".p-done .ic");
      await page.locator("#mockReview").click();
      await expect(page.locator("#mockBack")).toBeFocused();
      expect(await demoGeometry(page)).toEqual(initial);
      await page.keyboard.press("Escape");
      expect(await demoGeometry(page)).toEqual(initial);
      await expect(page.locator("#mockReview")).toBeFocused();
      await page.locator("#mockReview").click();
      await page.locator("#mockSave").click();
      await expect(check).toBeVisible();
      await expect(totals).toContainText("832 kcal");
      expect(await demoGeometry(page)).toEqual(initial);
      await page.locator("#mockReset").click();
      await page.locator("#mockDiscard").click();
      await expect(check).toBeHidden();
      await expect(page.locator("#mockSync")).toHaveText("No entry saved");
      await expect(totals).toHaveText(original);
      expect(await demoGeometry(page)).toEqual(initial);
      await page.locator("#mockReset").click();
      expect(await demoGeometry(page)).toEqual(initial);

      await page.emulateMedia({ reducedMotion: "reduce" });
      await expect(page.locator(".macro-track")).toHaveCSS("animation-name", "none");
      await expect(page.locator("#mockSheet")).toHaveCSS("transition-duration", "0s");
      await expect(page.locator("html")).toHaveCSS("scroll-behavior", "auto");
      await attach.click();
      expect(await panel.evaluate(el => el.getAnimations().length)).toBe(0);
      expect(await demoGeometry(page)).toEqual(initial);
      await page.keyboard.press("Escape");
      await expect(page.locator(".feature-group[open]")).toHaveCount(1);
      await expect(page.locator(".features article")).toHaveCount(14);
      const summaries = page.locator(".feature-group summary");
      for (const summary of [summaries.nth(1), summaries.nth(2)]) {
        await summary.focus();
        await page.keyboard.press("Enter");
      }
      await expect(page.locator(".features article:visible")).toHaveCount(14);
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
      expect(unexpected).toEqual([]);
      expect(errors).toEqual([]);
    });
  }
}

test("WS-19 short mobile navigation stays within the viewport and releases focus", async ({ page, baseURL }) => {
  guardExternalRequests(page, baseURL);
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.setViewportSize({ width: 640, height: 320 });
  await page.goto("/");
  const toggle = page.locator(".nav-toggle");
  const nav = page.locator("#site-nav");
  await toggle.click();
  await expect(nav).toBeVisible();
  expect(await nav.evaluate(el => el.getBoundingClientRect().bottom <= innerHeight)).toBe(true);
  await page.locator(".hero [data-play-link]").focus();
  await expect(nav).toBeHidden();
  await toggle.click();
  await nav.getByText("Features").click();
  await expect(nav).toBeHidden();
  expect(await page.locator("#features").evaluate(el =>
    el.getBoundingClientRect().top >= document.querySelector(".topbar").getBoundingClientRect().bottom
  )).toBe(true);
});

test("WS-20 meal illustration, replay, motion preference and Google Play badges", async ({ page, baseURL }) => {
  const { unexpected, errors } = guardExternalRequests(page, baseURL);
  await page.setViewportSize({ width: 1366, height: 900 });
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.goto("/");
  await page.evaluate(() => document.fonts.ready);
  const initial = await demoGeometry(page);
  const total = page.locator("#mealEnergy");
  const replay = page.locator("#replayMeal");
  await expect(page.locator("#mealDescription")).toContainText("240 kcal. Dal tadka, 190 kcal. Curd, 92 kcal");
  await expect(page.locator("#mealStory")).toHaveAccessibleName(/522 kcal/);
  await expect(total).toHaveText("522");
  await expect(replay).toBeHidden();
  const badges = page.locator("[data-play-link] img");
  await expect(badges).toHaveCount(3);
  for (const badge of await badges.all()) {
    await expect(badge).toHaveAttribute("alt", "Get it on Google Play");
    await expect(badge).toHaveAttribute("width", "180");
    await expect(badge).toHaveAttribute("height", "54");
    expect(await badge.evaluate(img => img.complete && img.naturalWidth > 0)).toBe(true);
  }

  await page.emulateMedia({ reducedMotion: "no-preference" });
  await replay.click();
  await expect(page.locator("#pour")).toHaveAttribute("visibility", "visible");
  expect(await demoGeometry(page)).toEqual(initial);
  await expect(total).toHaveText("522", { timeout: 6500 });
  await expect(page.locator("#pour")).toHaveAttribute("visibility", "hidden");
  await replay.press("Enter");
  await expect(total).not.toHaveText("522");
  await page.emulateMedia({ reducedMotion: "reduce" });
  await expect(total).toHaveText("522");
  await expect(replay).toBeHidden();
  await expect(page.locator('#labels > g[opacity="1"]')).toHaveCount(3);
  await expect(page.locator("#lunchPhoto[transform]")).toHaveCount(0);
  expect(await demoGeometry(page)).toEqual(initial);
  expect(unexpected).toEqual([]);
  expect(errors).toEqual([]);
});

test("WS-20 V4 introduces each dish with its pour and restores all labels on exit", async ({ page, baseURL }) => {
  guardExternalRequests(page, baseURL);
  await page.setViewportSize({ width: 1366, height: 900 });
  await page.emulateMedia({ reducedMotion: "no-preference" });
  // Advance the animation deterministically, even on slow CI runners.
  await page.clock.install({ time: new Date("2026-12-19T12:00:00Z") });
  await page.clock.pauseAt(new Date("2026-12-19T12:01:00Z"));
  await page.goto("/");
  await page.evaluate(() => document.fonts.ready);
  const labels = page.locator("#labels > g");
  const total = page.locator("#mealEnergy");
  const initial = await demoGeometry(page);
  const replay = () => page.locator("#replayMeal").evaluate(el => el.click());
  const opacity = () => labels.evaluateAll(nodes => nodes.map(el => getComputedStyle(el).opacity));
  await replay();
  for (const [shown, subtotal] of [[1, "…"], [2, "240"], [3, "430"]]) {
    await page.clock.runFor(shown === 1 ? 600 : 1120);
    expect(await opacity()).toEqual(["1", shown >= 2 ? "1" : "0", shown === 3 ? "1" : "0"]);
    await expect(total).toHaveText(subtotal);
    expect(await demoGeometry(page)).toEqual(initial);
  }
  await page.clock.runFor(1400);
  await expect(total).toHaveText("522");
  await expect(page.locator("#lunchPhoto[transform]")).toHaveCount(0);
  await replay();
  await page.clock.runFor(600);
  expect(await opacity()).toEqual(["1", "0", "0"]);
  await page.evaluate(() => window.scrollTo({ top: document.body.scrollHeight, behavior: "instant" }));
  await expect(total).toHaveText("522");
  expect(await opacity()).toEqual(["1", "1", "1"]);
  await expect(page.locator("#lunchPhoto[transform]")).toHaveCount(0);
  expect(await demoGeometry(page)).toEqual(initial);
});
