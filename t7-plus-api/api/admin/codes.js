import { createJson, listBlobs, readJson } from "../../lib/blob-store.js";
import { sendJson, handleError, methodOnly, bodyOf, HttpError } from "../../lib/http.js";
import { requireAdmin, newPromoCode, sha256 } from "../../lib/security.js";

export default async function handler(req, res) {
  if (!methodOnly(req, res, "POST")) return;
  try {
    requireAdmin(req);
    const body = bodyOf(req);
    const durationDays = Number(body.durationDays);
    const count = Number(body.count || 1);
    const telegramUserId = String(body.telegramUserId || "").trim();
    if (!/^\d{5,16}$/.test(telegramUserId)) {
      throw new HttpError(400, "Укажите Telegram ID пользователя из списка привязанных аккаунтов");
    }
    const sessionResult = await listBlobs("sessions/", 150);
    let hasActiveSession = false;
    for (const blob of sessionResult.blobs || []) {
      const session = await readJson(blob.pathname);
      const value = session?.value;
      if (String(value?.telegramUserId || "") === telegramUserId &&
          Date.parse(value?.expiresAt || "") > Date.now()) {
        hasActiveSession = true;
        break;
      }
    }
    if (!hasActiveSession) {
      throw new HttpError(404, "Сначала попросите пользователя привязать Telegram-аккаунт в T7");
    }
    if (!Number.isInteger(durationDays) || durationDays < 1 || durationDays > 3650) {
      throw new HttpError(400, "Срок должен быть от 1 до 3650 дней");
    }
    if (!Number.isInteger(count) || count < 1 || count > 50) {
      throw new HttpError(400, "За один раз можно создать от 1 до 50 кодов");
    }
    const expiry = body.expiresAt ? new Date(body.expiresAt) : new Date(Date.now() + 90 * 86400000);
    if (!Number.isFinite(expiry.getTime()) || expiry.getTime() <= Date.now()) {
      throw new HttpError(400, "Дата окончания промокода должна быть в будущем");
    }
    const created = [];
    for (let i = 0; i < count; i++) {
      let saved = false;
      for (let attempt = 0; attempt < 4 && !saved; attempt++) {
        const code = newPromoCode();
        try {
          await createJson("codes/" + sha256(code) + ".json", {
            durationDays,
            boundTelegramUserId: telegramUserId,
            createdAt: new Date().toISOString(),
            expiresAt: expiry.toISOString(),
            redeemedAt: null,
            redeemedBy: null,
            revokedAt: null,
            grantStatus: null
          });
          created.push(code);
          saved = true;
        } catch (error) {
          if (!/already exists|conflict|precondition/i.test(String(error?.message || ""))) throw error;
        }
      }
      if (!saved) throw new Error("Не удалось создать уникальный промокод");
    }
    sendJson(res, 200, { ok: true, durationDays, boundTelegramUserId: telegramUserId, expiresAt: expiry.toISOString(), codes: created });
  } catch (error) {
    handleError(res, error);
  }
}