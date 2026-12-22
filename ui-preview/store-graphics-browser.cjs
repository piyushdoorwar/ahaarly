"use strict";
// PL-15/PL-15a: Play store graphics from the UI preview. Seeded demo data only (RL-11), no service calls.
const { chromium } = require("../backend/tests/e2e/node_modules/playwright");
const { spawn } = require("node:child_process");
const fs = require("node:fs");
const path = require("node:path");
const zlib = require("node:zlib");
const output = process.env.AHAARLY_STORE_GRAPHICS_DIR || path.join(__dirname, "store-graphics");
const url = "http://127.0.0.1:8765/";
const server = spawn("python3", ["-u", "ui-preview/serve.py"], { cwd: path.join(__dirname, ".."), stdio: ["ignore", "pipe", "inherit"] });
const failures = [];

async function ready() {
  for (let i = 0; i < 100; i++) {
    try { if ((await fetch(url)).ok) return; } catch {}
    await new Promise(r => setTimeout(r, 100));
  }
  throw Error("Preview did not start");
}

// Play wants the icon as a 32-bit PNG, and screenshots and the feature graphic without
// alpha (24-bit PNG or JPEG). Width, height and colour type come from the file header.
function pngInfo(buffer) {
  return { width: buffer.readUInt32BE(16), height: buffer.readUInt32BE(20), alpha: buffer[25] === 6 };
}
function jpegSize(buffer) {
  for (let i = 2; i < buffer.length;) {
    const marker = buffer[i + 1];
    if (marker >= 0xc0 && marker <= 0xc3) return { width: buffer.readUInt16BE(i + 7), height: buffer.readUInt16BE(i + 5) };
    i += 2 + buffer.readUInt16BE(i + 2);
  }
  throw Error("JPEG has no size header");
}

// Chromium drops the alpha channel of an opaque page, so the icon is re-encoded from 8-bit
// RGB to RGBA (fully opaque), as Play asks for a 32-bit PNG.
function crc32(bytes) {
  let crc = ~0;
  for (const byte of bytes) {
    crc ^= byte;
    for (let k = 0; k < 8; k++) crc = (crc >>> 1) ^ (0xedb88320 & -(crc & 1));
  }
  return ~crc >>> 0;
}
function chunk(type, data) {
  const head = Buffer.alloc(8);
  head.writeUInt32BE(data.length, 0);
  head.write(type, 4, "ascii");
  const crc = Buffer.alloc(4);
  crc.writeUInt32BE(crc32(Buffer.concat([head.subarray(4), data])));
  return Buffer.concat([head, data, crc]);
}
function withAlpha(png) {
  const { width, height } = pngInfo(png);
  if (png[24] !== 8 || png[25] !== 2 || png[28] !== 0) throw Error("expected a non-interlaced 8-bit RGB PNG");
  const idat = [];
  for (let i = 8; i < png.length;) {
    const length = png.readUInt32BE(i), type = png.toString("ascii", i + 4, i + 8);
    if (type === "IDAT") idat.push(png.subarray(i + 8, i + 8 + length));
    i += 12 + length;
  }
  const raw = zlib.inflateSync(Buffer.concat(idat));
  const stride = width * 3, out = Buffer.alloc((width * 4 + 1) * height);
  let prev = Buffer.alloc(stride);
  for (let y = 0; y < height; y++) {
    const filter = raw[y * (stride + 1)], line = Buffer.from(raw.subarray(y * (stride + 1) + 1, (y + 1) * (stride + 1)));
    for (let x = 0; x < stride; x++) {
      const a = x >= 3 ? line[x - 3] : 0, b = prev[x], c = x >= 3 ? prev[x - 3] : 0;
      const p = a + b - c, pa = Math.abs(p - a), pb = Math.abs(p - b), pc = Math.abs(p - c);
      const predictor = [0, a, b, (a + b) >> 1, pa <= pb && pa <= pc ? a : pb <= pc ? b : c][filter];
      if (predictor === undefined) throw Error("unknown PNG filter " + filter);
      line[x] = (line[x] + predictor) & 255;
    }
    const row = y * (width * 4 + 1);
    for (let x = 0; x < width; x++) {
      line.copy(out, row + 1 + x * 4, x * 3, x * 3 + 3);
      out[row + 1 + x * 4 + 3] = 255;
    }
    prev = line;
  }
  const ihdr = Buffer.from(png.subarray(16, 29));
  ihdr[9] = 6;
  return Buffer.concat([png.subarray(0, 8), chunk("IHDR", ihdr), chunk("IDAT", zlib.deflateSync(out)), chunk("IEND", Buffer.alloc(0))]);
}

// take(type) returns a screenshot buffer; alpha says whether the file must keep its alpha channel.
async function save(name, take, width, height, alpha = false) {
  let buffer = await take("png");
  let file = name + ".png";
  let size = pngInfo(buffer);
  if (alpha && !size.alpha) {
    buffer = withAlpha(buffer);
    size = pngInfo(buffer);
  }
  if (!alpha && size.alpha) {
    buffer = await take("jpeg");
    file = name + ".jpg";
    size = jpegSize(buffer);
  }
  if (size.width !== width || size.height !== height)
    throw Error(`${name} is ${size.width} x ${size.height}, expected ${width} x ${height}`);
  fs.writeFileSync(path.join(output, file), buffer);
  console.log(`${file} ${width} x ${height}`);
}

async function step(name, work) {
  try { await work(); } catch (error) {
    failures.push(`${name}: ${error.message.split("\n")[0]}`);
    console.error(`FAILED ${name}: ${error.stack}`);
  }
}

async function svg(browser, file, name, width, height, alpha) {
  const page = await browser.newPage({ viewport: { width, height }, deviceScaleFactor: 1 });
  try {
    await page.goto(url + "store/" + file);
    await page.evaluate(() => document.fonts.ready);
    await save(name, type => page.screenshot({ type, omitBackground: alpha, ...(type === "jpeg" ? { quality: 95 } : {}) }), width, height, alpha);
  } finally { await page.close(); }
}

async function screens(browser) {
  // 360 x 640 at 3x is 1080 x 1920, the 9:16 size Play recommends for phone screenshots.
  // Indian locale and time zone, as for the app's first market (PL-21).
  const page = await browser.newPage({ viewport: { width: 1280, height: 1200 }, deviceScaleFactor: 3, reducedMotion: "reduce",
    colorScheme: "dark", locale: "en-IN", timezoneId: "Asia/Kolkata" });
  const pageErrors = [];
  page.on("pageerror", error => pageErrors.push(error.message));
  await page.goto(url);
  await page.evaluate(() => {
    const data = Ahaarly.seed();
    data.signed = true;
    data.settings.key = true;
    // A store listing shows no other company's brand: keep unbranded foods and the invented one.
    data.foods = data.foods.filter(food => !food.brand || food.brand === "Harvest Mill");
    localStorage.setItem("ahaarly-figma-preview-v1", JSON.stringify(data));
  });
  await page.reload();
  await page.locator("#preview-theme").selectOption("dark");
  await page.locator("#preview-size").selectOption("360");
  // PL-15c: capture-time polish only. The listing must look right without changing the app, so
  // small layout flaws of the preview (misaligned chip ticks, a table wider than the sheet) are
  // corrected here and tracked as app work separately.
  await page.addStyleTag({ content: `
    .chip { display: inline-flex; align-items: center; gap: 6px; }
    .chip .icon { flex: none; }
    .row { gap: 8px; }
    .card-title { flex-wrap: nowrap; }
    .dashboard-source-slot { display: none; }
    #app .chat-body .chat-message.is-replied { margin-top: -10px; }
    [role=dialog] table { width: 100%; }
    [role=dialog] th, [role=dialog] td { padding-left: 6px; padding-right: 6px; }
    [role=dialog] th { white-space: normal; vertical-align: bottom; }
    [role=dialog] th:nth-child(n+5), [role=dialog] td:nth-child(n+5) { display: none; }
  ` });
  // Hide the first element whose text starts with one of these, and its field wrapper.
  const hideText = (starts) => page.evaluate(list => {
    for (const start of list) {
      const hit = [...document.querySelectorAll("#app label, #app p, #app span, #app small, #app div")]
        .find(e => e.children.length < 4 && (e.textContent || "").trim().startsWith(start));
      if (!hit) continue;
      const box = hit.closest("label, .field, .col") || hit;
      box.style.display = "none";
    }
  }, starts);
  // Chat thread tidy-up: no date label, step summary, timestamps or jump button, scrolled to the top.
  const tidyChat = (offset = 0) => page.evaluate(offset => {
    document.querySelectorAll("#app .chat-body .turn-time, #app .chat-body .finished-steps, #app .chat-body .assistant-message, #app .chat-body .chat-message > p.label:first-child, #app .jump-to-latest").forEach(e => { e.style.display = "none"; });
    document.querySelectorAll("#app .proposal-card button").forEach(b => { if ((b.textContent || "").trim() === "Save to My Foods") b.style.display = "none"; });
    const body = document.querySelector("#app .chat-body");
    if (body) body.scrollTop = offset;
  }, offset);
  // Dashboard framing: no Today / Last 7 days strip, and a clear gap between the sticky "Dashboard"
  // line and the first card, with both cards fully visible below it.
  const layoutDashboard = () => page.evaluate(() => {
    const strip = [...document.querySelectorAll("#app button")].find(b => /Last 7 days/.test(b.textContent));
    if (strip && strip.parentElement) strip.parentElement.style.display = "none";
    const title = [...document.querySelectorAll("#app h2")].find(e => /^Nutrition$/.test(e.textContent.trim()));
    const card = title && title.closest(".card, section, article");
    if (!card) return;
    let scroller = card.parentElement;
    while (scroller && scroller.scrollHeight <= scroller.clientHeight) scroller = scroller.parentElement;
    const note = [...document.querySelectorAll("#app p, #app small, #app span")].find(e => e.children.length === 0 && /^of [\d,]+ mL/.test(e.textContent.trim()));
    if (note) note.style.display = "none";
    if (scroller) scroller.scrollTop = 4;
  });
  const device = page.locator(".preview-device");
  const app = page.locator("#app");
  // NV-02: top-level destinations are bottom tabs, not entries in the chat drawer.
  const tab = async (destination) => {
    await page.keyboard.press("Escape");
    await app.getByRole("navigation", { name: "Main" }).getByRole("button", { name: destination, exact: true }).click();
  };
  const shot = async (name) => {
    await page.mouse.move(0, 0);
    await page.waitForTimeout(600);
    if (pageErrors.length) throw Error("page error: " + pageErrors.join("; "));
    // The device's inner box, without any frame drawn around it.
    const clip = await device.evaluate(e => {
      const r = e.getBoundingClientRect();
      return { x: r.left + e.clientLeft, y: r.top + e.clientTop, width: e.clientWidth, height: e.clientHeight };
    });
    // PL-15b: the capture is framed with a headline afterwards, so keep it as a data URL.
    const raw = await page.screenshot({ type: "png", clip, animations: "disabled", caret: "hide" });
    if (pngInfo(raw).width !== 1080 || pngInfo(raw).height !== 1920) throw Error(`${name} capture is not 1080 x 1920`);
    captures.push({ name, image: "data:image/png;base64," + raw.toString("base64") });
  };
  let review;
  const captures = [];
  await step("1 chat with a meal estimate", async () => {
    await app.getByRole("textbox", { name: "Message Ahaarly" }).fill("I had two rotis and a bowl of dal for lunch");
    await app.getByRole("button", { name: "Send", exact: true }).click();
    review = app.getByRole("button", { name: /review/i }).last();
    await review.waitFor({ timeout: 15000 });
    // The whole estimate card fits at 640 high; scrolling up to the typed message cuts it off.
    await tidyChat(12);
    await shot("phone-1-chat-estimate");
  });
  await step("2 review before Health Connect", async () => {
    await review.click();
    await app.getByRole("dialog").last().waitFor();
    await tidyChat();
    await shot("phone-2-review");
  });
  await step("4 dashboard", async () => {
    await tab("Dashboard");
    await app.getByRole("heading", { name: "Nutrition", exact: true }).waitFor();
    await layoutDashboard();
    await shot("phone-4-dashboard");
  });
  await step("6 drink sheet", async () => {
    await layoutDashboard();
    await app.getByRole("button", { name: "Add drink", exact: true }).first().click();
    await app.getByRole("dialog", { name: "Add drink" }).waitFor();
    await layoutDashboard();
    await hideText(["Food day (", "Time (HH:mm)"]);
    await shot("phone-6-drink");
  });
  await step("5 My Foods", async () => {
    await page.keyboard.press("Escape");
    // My Foods opens from the day chat's header; go straight there with the preview's router.
    await page.evaluate(() => { go("foods"); draw(); });
    await app.getByRole("heading", { name: "My Foods", exact: true }).first().waitFor();
    await shot("phone-5-my-foods");
  });
  await step("3 barcode result", async () => {
    await app.getByRole("button", { name: "Barcode", exact: true }).first().click();
    const lookUp = app.getByRole("button", { name: "Look up barcode", exact: true }).or(app.getByRole("link", { name: "Look up barcode", exact: true }));
    if (await lookUp.count()) await lookUp.first().click();
    await app.getByRole("button", { name: "Scan sample barcode", exact: true }).click();
    await app.getByText("Rolled oats").first().waitFor({ timeout: 15000 });
    await hideText(["This barcode is already in My Foods"]);
    await page.evaluate(() => document.querySelectorAll("#app .icon-button").forEach(b => { if (/refresh|reload|sync|update/i.test((b.getAttribute("aria-label") || "") + (b.querySelector("use")?.getAttribute("href") || ""))) b.style.display = "none"; }));
    await shot("phone-3-barcode");
  });
  await page.close();
  await frames(browser, captures);
}

// PL-15b: headline, large cropped phone and a flowing shape that continues across the set.
const headlines = {
  "phone-1-chat-estimate": "Type or snap\nyour meal",
  "phone-2-review": "You check\nevery figure",
  "phone-3-barcode": "Scan any\npackaged food",
  "phone-4-dashboard": "Your day\nat a glance",
  "phone-5-my-foods": "Favourites\nin one tap",
  "phone-6-drink": "Log water\nand drinks"
};
const order = Object.keys(headlines);
async function frames(browser, captures) {
  for (const capture of captures) {
    await step("frame " + capture.name, async () => {
      const page = await browser.newPage({ viewport: { width: 1080, height: 1920 }, deviceScaleFactor: 1 });
      try {
        await page.goto(url + "store/screenshot-frame.html");
        await page.evaluate(args => window.frame(args), { image: capture.image, headline: headlines[capture.name], index: order.indexOf(capture.name) });
        await save(capture.name, type => page.screenshot({ type, ...(type === "jpeg" ? { quality: 95 } : {}) }), 1080, 1920);
      } finally { await page.close(); }
    });
  }
}

async function run() {
  await ready();
  fs.mkdirSync(output, { recursive: true });
  // --lang sets the format of native date fields, which the page's locale does not.
  const browser = await chromium.launch({ headless: true, args: ["--lang=en-IN"], env: { ...process.env, LANGUAGE: "en_IN", LANG: "en_IN.UTF-8" } });
  try {
    await step("icon", () => svg(browser, "play-icon.svg", "icon-512", 512, 512, true));
    await step("feature graphic", () => svg(browser, "feature-graphic.svg", "feature-graphic-1024x500", 1024, 500, false));
    await screens(browser);
  } finally { await browser.close(); }
  if (failures.length) throw Error("Store graphics incomplete:\n" + failures.join("\n"));
}

run().then(() => { server.kill(); }, error => { console.error(error.message); server.kill(); process.exitCode = 1; });
