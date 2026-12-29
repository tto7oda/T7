import { readJson, updateJson } from "../../lib/blob-store.js";
import { sendJson, handleError, methodOnly, queryOf, HttpError } from "../../lib/http.js";
import { sha256 } from "../../lib/security.js";

export default async function handler(req, res) {
  if (!methodOnly(req, res, "GET")) return;
  try {
    const token = String(queryOf(req, "token") || "");
    if (!token) throw new HttpError(400, "Не передан токен привязки");
    const path = "pairings/" + sha256(token) + ".json";
    const record = await readJson(path);
    if (!record) throw new HttpError(404, "Ссылка привязки не найдена");
    const expires = Date.parse(record.value.expiresAt || "");
    if (!Number.isFinite(expires) || expires <= Date.now()) {
      throw new HttpError(410, "Ссылка привязки истекла. Создайте новую");
    }
    if (!record.value.telegramUserId || !record.value.sessionReady) {
      sendJson(res, 200, { ok: true, paired: false, telegramUserId: null, sessionToken: null, expiresAt: record.value.expiresAt });
      return;
    }

    // Deliver the long-lived app session exactly once. The short pairing token
    // remains only in the Telegram bot chat and cannot be reused as a session.
    let deliveredToken = null;
    const updated = await updateJson(path, current => {
      deliveredToken = null;
      if (!current.telegramUserId || !current.sessionReady || !current.sessionToken || current.sessionTokenDeliveredAt) return undefined;
      deliveredToken = current.sessionToken;
      return { ...current, sessionToken: null, sessionTokenDeliveredAt: new Date().toISOString() };
    });
    sendJson(res, 200, {
      ok: true,
      paired: true,
      telegramUserId: String(updated?.telegramUserId || record.value.telegramUserId),
      sessionToken: deliveredToken,
      expiresAt: updated?.expiresAt || record.value.expiresAt
    });
  } catch (error) {
    handleError(res, error);
  }
}