import { sendJson, handleError, methodOnly, HttpError } from "../../lib/http.js";
import { requireAdmin } from "../../lib/security.js";

export default async function handler(req, res) {
  if (!methodOnly(req, res, "POST")) return;
  try {
    requireAdmin(req);
    const token = process.env.TELEGRAM_BOT_TOKEN;
    const secret = process.env.TELEGRAM_WEBHOOK_SECRET;
    // Use the deployment that served this admin request. A stale T7PLUS_API_URL\n    // can silently register Telegram against an old or deleted Vercel deployment.\n    const requestHost = String(req.headers["x-forwarded-host"] || req.headers.host || "").split(",")[0].trim();\n    const base = String(requestHost ? "https://" + requestHost : process.env.T7PLUS_API_URL || "").replace(/\/$/, "");\n    if (!base) throw new HttpError(503, "Не удалось определить адрес API для Telegram webhook");
    if (!token || !secret) throw new HttpError(503, "Не заданы TELEGRAM_BOT_TOKEN и TELEGRAM_WEBHOOK_SECRET");
    const response = await fetch("https://api.telegram.org/bot" + token + "/setWebhook", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        url: base + "/api/telegram/webhook",
        secret_token: secret,
        allowed_updates: ["message"],
        drop_pending_updates: false
      })
    });
    const result = await response.json();
    if (!response.ok || !result.ok) throw new Error(result.description || "Telegram не принял webhook");
    sendJson(res, 200, { ok: true, webhookUrl: base + "/api/telegram/webhook" });
  } catch (error) {
    handleError(res, error);
  }
}