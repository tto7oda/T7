import { createJson, upsertJson } from "../../lib/blob-store.js";
import { sendJson, handleError, methodOnly, HttpError } from "../../lib/http.js";
import { randomToken, sha256 } from "../../lib/security.js";

export default async function handler(req, res) {
  if (!methodOnly(req, res, "POST")) return;
  try {
    const username = String(process.env.TELEGRAM_BOT_USERNAME || "").replace(/^@/, "");
    if (!username || !process.env.TELEGRAM_BOT_TOKEN) {
      throw new HttpError(503, "Подключение Telegram для T7 Plus ещё не настроено");
    }
    if (!process.env.BLOB_STORE_ID && !process.env.BLOB_READ_WRITE_TOKEN) {
      throw new HttpError(503, "Хранилище T7 Plus ещё не подключено");
    }
    const forwarded = String(req.headers["x-forwarded-for"] || "unknown").split(",")[0].trim();
    const bucket = Math.floor(Date.now() / 3600000);
    const ratePath = "limits/pair_" + sha256(forwarded + ":" + bucket) + ".json";
    await upsertJson(ratePath, { count: 1 }, current => {
      if (Number(current.count || 0) >= 5) throw new HttpError(429, "Слишком много попыток привязки. Повторите позже");
      return { count: Number(current.count || 0) + 1 };
    }, 8, { ttlDays: 2 });

    const token = randomToken();
    const now = Date.now();
    const expiresAt = new Date(now + 10 * 60 * 1000).toISOString();
    await createJson("pairings/" + sha256(token) + ".json", {
      createdAt: new Date(now).toISOString(),
      expiresAt,
      telegramUserId: null,
      pairedAt: null,
      sessionToken: null,
      sessionReady: false,
      sessionTokenDeliveredAt: null
    }, { ttlDays: 2 });
    sendJson(res, 200, {
      ok: true,
      pairingToken: token,
      botLink: "https://t.me/" + username + "?start=pair_" + token,
      expiresAt
    });
  } catch (error) {
    handleError(res, error);
  }
}