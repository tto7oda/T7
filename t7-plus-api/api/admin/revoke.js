import { readJson, updateJson } from "../../lib/blob-store.js";
import { sendJson, handleError, methodOnly, bodyOf, HttpError } from "../../lib/http.js";
import { requireAdmin, normalizeCode, sha256 } from "../../lib/security.js";

export default async function handler(req, res) {
  if (!methodOnly(req, res, "POST")) return;
  try {
    requireAdmin(req);
    const body = bodyOf(req);
    if (body.code) {
      const code = normalizeCode(body.code);
      const path = "codes/" + sha256(code) + ".json";
      const updated = await updateJson(path, current => ({ ...current, revokedAt: current.revokedAt || new Date().toISOString() }));
      if (!updated) throw new HttpError(404, "Промокод не найден");
      sendJson(res, 200, { ok: true, revoked: true, redeemedBy: updated.redeemedBy || null });
      return;
    }
    if (body.telegramUserId) {
      const userId = String(body.telegramUserId).trim();
      if (!/^\d{5,16}$/.test(userId)) throw new HttpError(400, "Некорректный Telegram ID");
      const path = "entitlements/" + userId + ".json";
      const updated = await updateJson(path, current => ({ ...current, revokedAt: new Date().toISOString(), updatedAt: new Date().toISOString() }));
      if (!updated) throw new HttpError(404, "Подписка для этого аккаунта не найдена");
      sendJson(res, 200, { ok: true, revoked: true, telegramUserId: userId });
      return;
    }
    throw new HttpError(400, "Передайте code или telegramUserId");
  } catch (error) {
    handleError(res, error);
  }
}